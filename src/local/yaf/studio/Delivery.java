package local.yaf.studio;

import org.json.*;
import java.util.*;

/** Only paired dispatch records count. A model reply, document or UI launch never closes a goal. */
final class Delivery {
    static final String KINDS="download|text|image|pdf|archive|extract|program|test|tool|video|soundtrack|playback|folder";
    static Set<String> parse(String value){
        Set<String> kinds=new LinkedHashSet<>();
        for(String kind:value.split("[|]",-1)){
            if(!kind.matches(KINDS)||!kinds.add(kind))throw new IllegalArgumentException();
        }
        return kinds;
    }
    final Set<String> expected=new LinkedHashSet<>(),done=new LinkedHashSet<>();
    boolean source,reviewed,blocked;
    static final String REVIEW="Проверка результата YafOS. ";
    Delivery(JSONArray history)throws JSONException{
        Map<String,JSONObject> pending=new HashMap<>();
        for(int i=0;i<history.length();i++){
            JSONObject row=history.getJSONObject(i);
            if("user".equals(row.optString("role"))){
                pending.clear();expected.clear();done.clear();source=false;reviewed=false;blocked=false;
            }
            if("developer".equals(row.optString("role"))&&row.optString("content").startsWith(REVIEW))reviewed=true;
            String id=row.optString("call_id"),type=row.optString("type");
            if(id.isEmpty())continue;
            if(type.equals("function_call"))pending.put(id,row);
            if(!type.equals("function_call_output"))continue;
            JSONObject call=pending.remove(id);
            if(call==null)continue;
            JSONObject out=new JSONObject(row.getString("output"));
            String name=call.getString("name"),value=out.optString("result");
            if(!out.optBoolean("ok")){
                String err=out.optString("error").toLowerCase(Locale.ROOT);
                if(err.contains("withheld")||err.contains("отклон")||err.contains("отмен"))blocked=true;
                continue;
            }
            if(name.equals("outcomes")){
                expected.addAll(parse(new JSONObject(call.getString("arguments")).getString("kinds")));
            }else if(name.matches("download|web_download|web_get")){
                if(value.startsWith("Скачано и проверено • inbox/")){done.add("download");source=true;}
            }else if(name.matches("import_file|fs_stage|import_text|web_save"))source=true;
            else if(name.equals("fs_send")&&value.startsWith("Проверено чтением • /shared/"))done.add("folder");
            else if(name.equals("playback")&&new JSONObject(value).optBoolean("verified"))done.add("playback");
            else if(name.equals("unpack"))done.add("extract");
            else if(name.equals("pack")||name.equals("zip"))done.add("archive");
            else if(name.equals("pdf"))done.add("pdf");
            else if(name.matches("avatar|jpg"))done.add("image");
            else if(name.equals("register_tool"))done.add("tool");
            else if(name.matches("movie|join|mute|slideshow")){
                done.add("video");
                if(name.equals("slideshow")&&new JSONObject(call.getString("arguments")).optString("audio").length()>0)
                    done.add("soundtrack");
            }else if(name.matches("write|patch|undo|restore_version|apply_program|transform|fs_run")){
                done.add("text");
                done.remove("test");
                if(name.matches("write|patch")&&new JSONObject(call.getString("arguments")).optString("path").matches(".+[.](js|py)"))
                    done.add("program");
            }else if(name.matches("run|py|js|analyze")&&value.startsWith("exit 0 "))done.add("test");
        }
    }
    Set<String> missing(){
        Set<String> missing=new LinkedHashSet<>(expected);missing.removeAll(done);return missing;
    }
    String missingLabels(){
        List<String> labels=new ArrayList<>();
        List<String> kinds=Arrays.asList(KINDS.split("[|]"));
        String[] names={"загрузка","текст","изображение","PDF","архив","распаковка","программа","запуск","регистрация утилиты","видео","аудиодорожка","управление плеером","проверенная копия в папке"};
        for(String kind:missing())labels.add(names[kinds.indexOf(kind)]);
        return String.join(", ",labels);
    }
    boolean review(String last){
        return !blocked&&!reviewed&&(!missing().isEmpty()||source&&expected.isEmpty()&&last.matches(
            "download|web_download|web_get|import_file|import_text|web_save|fs_stage|tree|file_info|routes|handlers|inspect|apps|app_support|app_routes|environment|read|fs_list"));
    }
    static int duration(String seconds,int count){
        if(!seconds.matches("[1-9][0-9]?")||count<1||count>12)throw new IllegalArgumentException();
        int n=Integer.parseInt(seconds);
        if(n<Math.max(2,count)||n>60)throw new IllegalArgumentException();
        return n*1000;
    }
    static String[] options(String mime){
        if(mime.matches("image/(jpeg|png|webp)"))return new String[]{"slideshow","export_file","pack"};
        if(mime.startsWith("audio/"))return new String[]{"slideshow","export_file","pack"};
        if(mime.startsWith("video/"))return new String[]{"movie","export_file","pack"};
        if(mime.equals("application/zip")||mime.equals("application/vnd.android.package-archive"))
            return new String[]{"archive_info","unpack","export_file"};
        if(mime.startsWith("text/")||mime.matches("application/(json|xml|javascript)"))
            return new String[]{"read","apply_program","transform","pdf","pack","export_file"};
        return new String[]{"file_info","pack","export_file"};
    }
}
