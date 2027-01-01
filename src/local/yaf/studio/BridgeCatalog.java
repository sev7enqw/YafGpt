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
}
