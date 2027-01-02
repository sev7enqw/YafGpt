package local.yaf.studio;

import org.json.*;
import java.util.*;
import java.io.*;
import java.nio.file.Path;

// Each package is a single UTF-8 data file with a script and self-tests.
// Registration is a local receipt bound to exact bytes, never a permission grant.
final class YafTools {
    interface Runner {LocalProgram.Result run(String code)throws Exception;}
    final String name,hash,description,version,source,runtime;
    boolean python(){return runtime.equals("MicroPython");}
    final JSONArray tests,fields;
    final Path receipt;
    YafTools(Workspace w,String name)throws Exception{
        if(!name.matches("tools/[\\p{L}0-9_-]{1,60}[.]yaf[.]json"))throw new IOException("name");
        this.name=name;
        String raw=w.read(name);hash=Versions.digest(raw);
        if(raw.length()>32000)throw new IOException("size");
        receipt=w.history.getParent().resolveSibling("receipts").resolve(w.root.getFileName()).resolve(Versions.digest(name));
        JSONObject obj=new JSONObject(raw);
        runtime=obj.getString("runtime");
        if(!runtime.matches("QuickJS|MicroPython")||obj.getJSONArray("dependencies").length()!=0||obj.getJSONArray("permissions").length()!=0)
            throw new IOException("unsupported requirements");
        description=obj.getString("description");version=obj.getString("version");source=obj.getString("code");
        if(description.trim().isEmpty()||description.length()>180||!version.matches("[0-9]+[.][0-9]+[.][0-9]+")||source.trim().isEmpty())throw new IOException("manifest");
        fields=obj.getJSONArray("fields");tests=obj.getJSONArray("tests");
        if(fields.length()==0||fields.length()>8||tests.length()==0||tests.length()>5)throw new IOException("counts");
        Set<String> keys=new HashSet<>();
        for(int i=0;i<fields.length();i++){
            JSONObject field=fields.getJSONObject(i);
            String key=field.getString("key");
            if(!key.matches("[a-z][a-z0-9_]{0,30}")||!keys.add(key)||!field.getString("type").matches("text|slider"))
                throw new IOException("field");
        }
    }
    String bind(JSONObject input)throws Exception{
        StringBuilder values=new StringBuilder("input={}\n");
        if(input.length()!=fields.length())throw new IOException("fields");
        for(int i=0;i<fields.length();i++){
            JSONObject field=fields.getJSONObject(i);
            Object v=input.get(field.getString("key"));
            if(field.getString("type").equals("text")){
                if(!(v instanceof String)||((String)v).length()>4000)throw new IOException("text");
            }else if(!(v instanceof Integer)||(Integer)v<0||(Integer)v>100)throw new IOException("slider");
            if(python())values.append("input[").append(LocalProgram.literal(field.getString("key"))).append("]=")
                .append(v instanceof String?LocalProgram.literal((String)v):v.toString()).append("\n");
        }
        String program=python()?values.toString()+source:"\"use strict\";const input=Object.freeze(JSON.parse("+LocalProgram.literal(input.toString())+"));\n"+source;
        if(program.getBytes("UTF-8").length>Workspace.TEXT)throw new IOException("size");
        return program;
    }
    JSONObject status()throws Exception{
        if(receipt.toFile().isFile()){
            JSONObject old=new JSONObject(Workspace.text(receipt));
            if(hash.equals(old.optString("hash")))return old;
        }
        return new JSONObject().put("registered",false).put("hash",hash).put("runs",0);
    }
    String register(Runner runner)throws Exception{
        // A failed or interrupted re-test must never leave the old receipt usable.
        JSONObject state=status().put("registered",false).put("testsPassed",0);
        Workspace.atomic(receipt,state.toString());
        for(int i=0;i<tests.length();i++){
            Workspace.check();
            JSONObject t=tests.getJSONObject(i);
            LocalProgram.Result result=runner.run(bind(t.getJSONObject("input")));
            if(result.code!=0||!result.text.trim().equals(t.getString("expected")))throw new IOException(
                "Test "+(i+1)+" failed, exit "+result.code+" • "+result.text.substring(0,Math.min(240,result.text.length())));
        }
        state.put("registered",true).put("testsPassed",tests.length()).put("version",version)
            .put("testedAt",System.currentTimeMillis());
        Workspace.atomic(receipt,state.toString());
        return state.toString();
    }
    LocalProgram.Result execute(JSONObject input,Runner runner)throws Exception{
        JSONObject state=status();
        if(!state.optBoolean("registered"))throw new IOException("test required");
        LocalProgram.Result result=runner.run(bind(input));
        if(result.code==0){
            state.put("runs",state.getInt("runs")+1).put("lastSuccess",System.currentTimeMillis()).put("lastDurationMs",result.millis);
            Workspace.atomic(receipt,state.toString());
        }
        return result;
    }
    static String catalog(Workspace w)throws Exception{
        JSONArray rows=new JSONArray();
        for(String name:w.files()){
            if(!name.startsWith("tools/")||!name.endsWith(".yaf.json"))continue;
            if(rows.length()==32)break;
            try{
                YafTools t=new YafTools(w,name);
                rows.put(t.status().put("path",name).put("description",t.description).put("version",t.version).put("runtime",t.runtime).put("fields",t.fields));
            }catch(Exception invalid){Workspace.check();rows.put(new JSONObject().put("path",name).put("invalid",true));}
        }
        return rows.toString();
    }
}
