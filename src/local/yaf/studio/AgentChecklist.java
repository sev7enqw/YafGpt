package local.yaf.studio;

import java.io.*;
import java.util.*;
import org.json.*;

/** Durable, additive project targets reconstructed solely from paired tool calls. */
final class AgentChecklist {
    static final String REVIEW="Проверка файлов агента. ";
    static final int MAX=12, REPAIRS=2;
    final Set<String> targets=new LinkedHashSet<>();
    final Map<String,String> evidence=new HashMap<>();
    int repairs;
    static String target(String name,JSONObject args){
        if(name.equals("run"))return "run "+args.optString("path");
        if(name.matches("upgrade_tool|write|patch|undo|restore_version"))return "file "+args.optString("path");
        if(name.matches("transform|apply_program|compute|filter"))return "file "+args.optString("destination");
        return null;
    }
    static String path(String target){return target.substring(target.indexOf(' ')+1);}
    static String fingerprint(Workspace w,String target)throws IOException{
        java.nio.file.Path file=Workspace.safe(w.root,path(target));
        if(!file.toFile().isFile())throw new IOException("Missing file");
        try{
            java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
            try(InputStream s=java.nio.file.Files.newInputStream(file)){
                byte[] buf=new byte[8192];
                int n,total=0;
                while((n=s.read(buf))!=-1){
                    Workspace.check();
                    if((total+=n)>Workspace.TEXT)throw new IOException("File limit");
                    digest.update(buf,0,n);
                }
            }
            return java.util.Base64.getEncoder().encodeToString(digest.digest());
        }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    String declare(String steps)throws AgentOrchestrator.Failure{
        Set<String> all=new LinkedHashSet<>(targets);
        if(steps.length()>6200)throw new AgentOrchestrator.Failure("Слишком длинный план.");
        for(String row:steps.split("\n",-1)){
            if(!row.matches("(file|run) [^\\p{Cntrl}:|\\\\]{1,500}")||!row.equals(row.trim())||!path(row).equals(path(row).trim()))
                throw new AgentOrchestrator.Failure("Одна цель на строку: file путь или run путь");
            for(String part:path(row).split("/",-1))if(part.isEmpty()||part.equals(".")||part.equals(".."))
                throw new AgentOrchestrator.Failure("Нужен относительный путь проекта");
            all.add(row);
            if(all.size()>MAX)throw new AgentOrchestrator.Failure("До 12 целей за задачу");
        }
        targets.addAll(all);
        return "План проверки\n"+String.join("\n",targets);
    }
    AgentChecklist(JSONArray history)throws Exception{
        int start=history.length()-1;
        while(start>=0&&!"user".equals(history.getJSONObject(start).optString("role")))start--;
        Map<String,JSONObject> pending=new HashMap<>();
        for(int i=start+1;i<history.length();i++){
            JSONObject row=history.getJSONObject(i);
            String type=row.optString("type"),id=row.optString("call_id");
            if(row.optString("role").equals("developer")&&row.optString("content").startsWith(REVIEW))repairs++;
            if(id.isEmpty())continue;
            if(type.equals("function_call"))pending.put(id,row);
            if(!type.equals("function_call_output"))continue;
            JSONObject call=pending.remove(id);
            if(call==null)continue;
            String name=call.getString("name");
            JSONObject out=new JSONObject(row.getString("output"));
            JSONObject args;
            try{args=new JSONObject(call.getString("arguments"));}catch(JSONException bad){continue;}
            if(name.equals("milestones")&&out.optBoolean("ok"))declare(args.getString("steps"));
            String target=target(name,args);
            if(target==null||out.optBoolean("notDispatched"))continue;
            String hash=out.optString("projectDigest");
            if(out.optBoolean("ok")&&!hash.isEmpty()&&(!name.equals("run")||out.optString("result").startsWith("exit 0 ")))
                evidence.put(target,hash);
            else evidence.remove(target);
        }
    }
    interface Current {String digest(String target)throws InterruptedException;}
    List<String> missing(Current current)throws InterruptedException{
        List<String> failed=new ArrayList<>();
        for(String target:targets){
            String expected=evidence.get(target);
            if(expected==null||!expected.equals(current.digest(target)))failed.add(target);
        }
        return failed;
    }
}
