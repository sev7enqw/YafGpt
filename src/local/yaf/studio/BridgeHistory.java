package local.yaf.studio;

import org.json.*;
import java.util.*;

/** Reconstruct only paired executor observations. The model never supplies a source receipt. */
final class BridgeHistory {
    static final String OUTPUTS="theme_copy|avatar|photo_filter|jpg|cut_movie|movie|join|mute|slideshow|pack|zip|pdf";
    static final String COPIES="fs_send|provider_export|app_export";
    final Set<String> copied=new HashSet<>(),refused=new HashSet<>();
    String latest="",producer="";
    boolean blockedCopy,blockedPlayer,blockedCalendar,unconfirmed;
    static String source(String name,JSONObject args){
        String path=args.optString("path");
        if(name.equals("provider_export"))return path.equals("@last")?"/result":"/work/"+path;
        return path;
    }
    String key(String name,JSONObject args){
        String path=source(name,args);
        String target=name.equals("app_export")?"app:"+args.optString("folder")+":":"";
        return target+(path.equals("/result")?path+"@"+latest:path);
    }
    BridgeHistory(JSONArray history)throws JSONException{
        Map<String,JSONObject> pending=new HashMap<>();
        for(int i=0;i<history.length();i++){
            JSONObject row=history.getJSONObject(i);
            if("user".equals(row.optString("role"))){
                pending.clear();
                latest=producer="";
                unconfirmed=false;
                continue;
            }
            String type=row.optString("type"),id=row.optString("call_id");
            if(id.isEmpty())continue;
            if(type.equals("function_call"))pending.put(id,row);
            if(!type.equals("function_call_output"))continue;
            JSONObject call=pending.remove(id);
            if(call==null)continue;
            JSONObject out=new JSONObject(row.getString("output"));
            if(out.optBoolean("notDispatched"))continue;
            String name=call.optString("name");
            boolean ok=out.optBoolean("ok");
            if(name.matches("theme_copy|pin_shortcut")&&!ok){
                String error=out.optString("error").toLowerCase(Locale.ROOT);
                if(error.contains("отклон")||error.contains("отмен")||error.contains("withheld")){
                    refused.add(name);unconfirmed=true;
                }
            }
            if(name.matches(OUTPUTS)){
                latest=ok?out.optString("receipt"):"";
                producer=latest.isEmpty()?"":name;
            }
            if(name.matches(COPIES)){
                try{copied.add(key(name,new JSONObject(call.getString("arguments"))));}
                catch(JSONException invalid){blockedCopy=true;}
                if(!ok)blockedCopy=unconfirmed=true;
            }
            if(name.matches("calendar_busy|calendar_add")&&!ok){
                String error=out.optString("error").toLowerCase(Locale.ROOT);
                if(error.contains("отклон")||error.contains("отмен")||error.contains("withheld")){
                    refused.add("calendar_busy");
                    blockedCalendar=unconfirmed=true;
                }
            }
            if(name.equals("calendar_add")&&!ok)blockedCalendar=unconfirmed=true;
            if(name.matches("app_import|process_text|app_files")&&!ok){
                String error=out.optString("error");
                if(name.equals("process_text")||error.matches("(?is).*(отмен|отклон|withheld).*")){
                    refused.add(name);unconfirmed=true;
                    if(!name.equals("process_text")){refused.add("app_files");refused.add("app_import");}
                }
            }
            if(name.equals("playback")&&!ok)blockedPlayer=unconfirmed=true;
            if(ok&&AgentOrchestrator.handoff(name))unconfirmed=true;
        }
    }
}
