package local.yaf.studio;

import java.util.*;
import org.json.*;

/** Only typed observations survive a task. No conversation or tool output is replayed. */
final class Experience {
    static final long TTL=30L*86400000;
    static final int LIMIT=8;
    static final String FORMATS="txt|csv|tsv|json|jsonl|xml|md|html|log|srt|vtt|yaml|yml|ini|css|svg";
    interface Probe { String current(String target)throws Exception; }
    final LinkedHashMap<String,JSONObject> entries=new LinkedHashMap<>();
    final long now;

    Experience(String saved,long now){
        this.now=now;
        try{
            JSONArray rows=new JSONArray(saved);
            for(int i=Math.max(0,rows.length()-LIMIT);i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                if(row!=null)put(row.optString("kind"),row.optString("target"),row.optString("stamp"),
                    row.optString("detail"),row.optLong("time",-1));
            }
        }catch(Exception ignored){}
    }
    void put(String kind,String target,String stamp,String detail,long time)throws JSONException{
        if(time<0||time>now||now-time>=TTL)return;
        if(kind.equals("package")){
            if(!target.matches("tools/[\\p{L}0-9_-]{1,60}[.]yaf[.]json")||!stamp.matches("[a-zA-Z0-9+/]{43}=")
                ||!detail.matches("tests=[1-5]|exit 0"))return;
        }else if(kind.matches("run|check_program")){
            if(!LocalProgram.isProgram(target)||!stamp.matches("[a-zA-Z0-9+/]{43}="))return;
            if(!detail.isEmpty()&&(!kind.equals("check_program")||!detail.matches(FORMATS)))return;
        }else{
            if(target.length()>140||!target.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")||
                !stamp.matches("[0-9]{1,19}-[0-9]{1,19}"))return;
            if(kind.equals("apk_layout")){
                if(!detail.matches("[a-zA-Z0-9_]{1,64}( (id|color|drawable|style)/[a-zA-Z0-9_.]{1,48}){0,3}"))return;
            }else if(!kind.equals("app_routes")||!detail.matches("(import_file|provider_export|fs_send)( (import_file|provider_export|fs_send)){0,2}"))return;
        }
        String key=kind+" "+target+(kind.equals("apk_layout")?" "+detail.split(" ")[0]:"");
        entries.remove(key);
        entries.put(key,new JSONObject().put("kind",kind).put("target",target).put("stamp",stamp)
            .put("detail",detail).put("time",time));
        if(entries.size()>LIMIT)entries.remove(entries.keySet().iterator().next());
    }
    void observe(JSONArray history,String status){
        boolean finished=status.equals("COMPLETED")||status.equals("ANSWER");
        Map<String,JSONObject> pending=new HashMap<>();
        int start=history.length();
        while(start>0){
            JSONObject row=history.optJSONObject(start-1);
            if(row==null||"user".equals(row.optString("role")))break;
            start--;
        }
        for(int i=start;i<history.length();i++)try{
            JSONObject row=history.getJSONObject(i);
            String id=row.getString("call_id"),type=row.getString("type");
            if(id.isEmpty())continue;
            if(type.equals("function_call")){pending.put(id,row);continue;}
            if(!type.equals("function_call_output"))continue;
            JSONObject call=pending.remove(id);
            if(call==null)continue;
            String kind=call.getString("name");
            if(!kind.matches("upgrade_tool|register_tool|use_tool|run|check_program|apk_layout|app_routes"))continue;
            JSONObject out=new JSONObject(row.getString("output"));
            if(out.optBoolean("notDispatched"))continue;
            String value=out.optString("result");
            if(kind.matches("upgrade_tool|register_tool|use_tool")){
                String path=new JSONObject(call.getString("arguments")).getString("path");
                if(!out.optBoolean("ok")){if(!kind.equals("upgrade_tool"))entries.remove("package "+path);continue;}
                if(!finished)continue;
                if(kind.matches("upgrade_tool|register_tool")){
                    JSONObject receipt=new JSONObject(value);
                    if(receipt.optBoolean("registered"))put("package",path,out.getString("projectDigest"),
                        "tests="+receipt.getInt("testsPassed"),now);
                }else if(value.startsWith("exit 0 "))put("package",path,out.getString("projectDigest"),"exit 0",now);
                continue;
            }
            if(kind.matches("run|check_program")){
                boolean test=kind.equals("check_program");
                JSONObject args=new JSONObject(call.getString("arguments"));
                String path=args.getString(test?"program":"path");
                if(!out.optBoolean("ok")||!value.startsWith(test?"PASS • ":"exit 0 ")){
                    entries.remove("check_program "+path);
                    entries.remove("run "+path);
                }else if(finished){
                    String file=test?args.optString("filename"):"";
                    String format=file.contains(".")?file.substring(file.lastIndexOf('.')+1).toLowerCase(Locale.ROOT):"";
                    if(!format.matches(FORMATS))format="";
                    put(kind,path,out.getString("projectDigest"),format,now);
                }
                continue;
            }
            if(!finished||!out.optBoolean("ok")||out.optBoolean("truncated"))continue;
            JSONObject info=new JSONObject(value);
            String pkg=info.getString("package"),stamp=info.getString("versionStamp");
            Set<String> names=new LinkedHashSet<>();
            if(kind.equals("apk_layout")){
                JSONArray nodes=info.getJSONArray("nodes");
                if(nodes.length()==0)continue;
                names.add(info.getString("layout"));
                for(int n=0;n<nodes.length();n++){
                    JSONObject node=nodes.getJSONObject(n);
                    for(String attr:new String[]{"id","background","textColor","tint","style"}){
                        String ref=node.optString(attr);
                        if(names.size()<4&&ref.matches("(id|color|drawable|style)/[a-zA-Z0-9_.]{1,48}"))names.add(ref);
                    }
                }
            }else{
                entries.remove(kind+" "+pkg);
                JSONArray routes=info.getJSONArray("backgroundRoutes");
                for(int n=0;n<routes.length();n++){
                    JSONObject route=routes.getJSONObject(n);
                    String tool=route.optString("tool");
                    if(route.optBoolean("eligible")&&tool.matches("import_file|provider_export|fs_send"))names.add(tool);
                }
            }
            put(kind,pkg,stamp,String.join(" ",names),now);
        }catch(Exception ignored){/* Incomplete or compacted observations carry no evidence. */}
    }
    void validate(Probe probe,boolean apps){
        Iterator<JSONObject> it=entries.values().iterator();
        while(it.hasNext()){
            JSONObject row=it.next();
            String target=row.optString("target");
            if(!apps&&!LocalProgram.isProgram(target)&&!row.optString("kind").equals("package")){it.remove();continue;}
            try{if(!row.optString("stamp").equals(probe.current(target)))it.remove();}
            catch(Exception unavailable){it.remove();}
        }
    }
    String hints(){
        StringBuilder text=new StringBuilder();
        for(JSONObject row:entries.values()){
            String kind=row.optString("kind");
            text.append("\n").append(row.optString("target")).append(" • ")
                .append(kind.equals("run")?"run exit 0":kind.equals("check_program")?"check_program PASS "+row.optString("detail"):kind+" "+row.optString("detail"));
        }
        return text.toString();
    }
    String save(){return new JSONArray(entries.values()).toString();}
}
