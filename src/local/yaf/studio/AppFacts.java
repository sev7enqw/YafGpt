package local.yaf.studio;

import java.util.Locale;
import org.json.*;

/** Only data, never an executable Intent or a caller-provided URI. */
final class AppFacts {
    static String mime(String raw){
        String value=raw.toLowerCase(Locale.ROOT);
        if(!value.matches("[a-z0-9][a-z0-9.+_-]{0,62}/[a-z0-9][a-z0-9.+_-]{0,95}"))
            throw new IllegalArgumentException("MIME");
        return value;
    }
    static String clean(CharSequence input){
        if(input==null)return "";
        String s=input.toString().replaceAll("[\\p{Cntrl}\\p{Cf}]"," ").trim();
        return s.substring(0,Math.min(160,s.length()));
    }
    static boolean viewable(String mime){
        return mime!=null&&mime.matches("application/(pdf|zip)|text/(plain|csv)|image/(jpeg|png|webp)|audio/(mpeg|mp4|ogg)|video/(mp4|webm)");
    }
    static boolean packageId(String s){
        return s.length()<=255&&s.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)*");
    }
    static JSONObject conditions(boolean lowMemory,boolean lowSpace,int thermal,boolean powerSave)throws JSONException{
        JSONArray signals=new JSONArray();
        if(lowMemory)signals.put("system_low_memory");
        if(lowSpace)signals.put("storage_below_512_MiB");
        if(thermal>=3)signals.put("thermal_severe_or_higher");
        if(powerSave)signals.put("power_save_enabled");
        return new JSONObject().put("signals",signals).put("thermalStatus",thermal)
            .put("scope","device snapshot only; no per-app CPU, memory, crash logs or cause measured");
    }
    static void attach(Workspace w,String report)throws Exception{
        JSONObject obj=new JSONObject(report);
        if(!packageId(obj.getString("package"))||obj.getInt("format")!=1)throw new IllegalArgumentException();
        String path="app-report.json";
        if(Workspace.safe(w.root,path).toFile().exists())throw new java.io.IOException("report collision");
        w.write(path,report);
    }
}
