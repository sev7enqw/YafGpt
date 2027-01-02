package local.yaf.studio;

import org.json.*;

/** Discovery describes candidates. Execution rechecks the live session and grants. */
final class BridgeCatalog {
    private static JSONObject route(String tool,String input,String output,String check,String scope,
                                    boolean available,boolean auto)throws JSONException{
        return new JSONObject().put("tool",tool).put("version",1).put("background",true)
            .put("input",input).put("output",output).put("verification",check)
            .put("scope",scope).put("eligible",available).put("auto",auto&&available);
    }
    static JSONArray routes(boolean writable,boolean folderOwned,boolean readable,boolean writeGrant,
                            boolean allowGenerated,boolean playerSelected,boolean autoPlayer)throws JSONException{
        JSONArray list=new JSONArray();
        if(folderOwned){
            list.put(route("import_file","SAF document","workspace copy","copy readback",
                "selected folder",writable&&readable,false));
            list.put(route("provider_export","@last","new document","readback SHA-256, not in-app import",
                "current task output to selected folder",writable&&readable&&writeGrant,allowGenerated));
            list.put(route("fs_send","/work, /exports or /result and new name","new document",
                "readback SHA-256, not in-app import","explicit approval",writable&&readable&&writeGrant,false));
        }
        if(playerSelected){
            list.put(route("player","selected player","state and controls","active session lookup",
                "one local session",true,autoPlayer));
            list.put(route("playback","package and command","observed state","read same session after dispatch",
                "first call player and check controls",writable,autoPlayer));
        }
        return list;
    }
    static void connections(JSONArray actions,JSONArray connected,boolean writable)throws JSONException{
        boolean read=false,write=false;
        for(int i=0;i<connected.length();i++){
            read|=connected.getJSONObject(i).getBoolean("read");
            write|=connected.getJSONObject(i).getBoolean("write");
        }
        for(String tool:new String[]{"app_folders","app_files","app_import","app_export"}){
            boolean send=tool.equals("app_export"),inventory=tool.equals("app_folders"),copy=tool.equals("app_import");
            actions.put(route(tool,inventory?"project":"folder ID from app_folders",send?"new document":copy?"workspace copy":"listing",
                send?"SHA-256 readback":copy?"verified copy":"live grant check","per connected folder",
                inventory||(send?writable&&write:read&&(!copy||writable)),false)
                .put("cost",send||copy?"file size":"metadata").put("access","per-folder SAF, check app_folders for Auto")
                .put("fallback","workspace"));
        }
    }
    // Inventory contains no package, account, song, calendar name or URI.
    static JSONArray device(boolean writable,boolean readTree,boolean writeTree,boolean autoFolder,
                            boolean session,boolean autoSession,boolean calendar,boolean calendarWrite,
                            boolean autoCalendar,boolean gallery)throws JSONException{
        JSONArray list=routes(writable,true,readTree,writeTree,autoFolder,true,autoSession);
        for(int i=0;i<list.length();i++){
            JSONObject row=list.getJSONObject(i);
            boolean media=row.getString("tool").matches("player|playback");
            if(media&&!session)row.put("eligible",false).put("auto",false);
            row.put("access",media?"selected active local MediaSession":"persisted SAF grant")
                .put("cost",media?"session IPC":"file size").put("fallback",media?"connect a local player":"workspace");
        }
        list.put(route("calendar_busy","local start,end","merged intervals","CalendarContract.Instances",
            "one selected calendar",calendar,autoCalendar).put("cost","up to one week")
            .put("access","READ_CALENDAR").put("fallback","connect calendar"));
        list.put(route("calendar_add","local start,end,title","single event","read same row, calendar, title and times",
            "one selected calendar, explicit approval",writable&&calendar&&calendarWrite,false)
            .put("cost","one insert").put("access","READ_CALENDAR + WRITE_CALENDAR").put("fallback","draft only"));
        list.put(route("photos","YYYY-MM","photo matches","MediaStore query","granted subset",gallery,false)
            .put("cost","metadata").put("access","photo permission").put("fallback","attachments"));
        list.put(route("routes","workspace paths separated by |","candidate tools","verify their outputs separately",
            "local project",true,false).put("cost","metadata").put("access","workspace").put("fallback","programs"));
        list.put(route("app_routes","label or package","per-app routes","PackageManager and current grants",
            "visible apps",true,false).put("cost","package lookup").put("access","app info").put("fallback","routes"));
        return list;
    }
}
