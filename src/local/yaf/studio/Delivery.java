package local.yaf.studio;

import org.json.*;
import java.util.*;

/** Only paired dispatch records count. A model reply, document or UI launch never closes a goal. */
final class Delivery {
    static final String KINDS="download|text|image|pdf|archive|extract|program|test|tool|video|soundtrack|playback|folder|apk|inspection|event";
    // Legacy kinds imply one output. Explicit quotas require distinct export receipts.
    static Map<String,Integer> quotas(String value){
        Map<String,Integer> result=new LinkedHashMap<>();
        for(String item:value.split("[|]",-1)){
            String[] parts=item.split(":",-1);
            String kind=parts[0];
            if(!kind.matches(KINDS)||result.containsKey(kind)||parts.length>2)
                throw new IllegalArgumentException();
            int count=1;
            if(parts.length==2){
                if(!kind.matches("image|video|pdf|archive|soundtrack|folder")||
                    !parts[1].matches("[2-9]|[1-9][0-9]"))throw new IllegalArgumentException();
                count=Integer.parseInt(parts[1]);
            }
            result.put(kind,count);
        }
        return result;
    }
    static Set<String> parse(String value){return quotas(value).keySet();}
    final Map<String,Integer> required=new LinkedHashMap<>();
    final Map<String,Set<String>> receipts=new HashMap<>();
    void exported(String kind,String value){
        done.add(kind);
        String suffix=kind.equals("image")?"png|jpg":kind.equals("pdf")?"pdf":
            kind.equals("archive")?"zip":"mp4";
        String[] parts=value.split(" • ",-1);
        String file;
        if(parts.length==2&&parts[0].equals("Создан и открыт для проверки"))file=parts[1];
        else if(parts.length==2&&parts[1].matches("[1-9][0-9]* байт"))file=parts[0];
        else if(parts.length==3&&parts[0].equals("Публикация недоступна. Сохранено внутри Studio")
            &&parts[2].matches("[1-9][0-9]* байт[.].*"))file=parts[1];
        else return;
        file=file.substring(file.lastIndexOf('/')+1);
        if(file.matches(".+[.]("+suffix+")"))
            receipts.computeIfAbsent(kind,k->new LinkedHashSet<>()).add(file);
    }
    private void confirmed(String kind,String key){
        done.add(kind);
        receipts.computeIfAbsent(kind,k->new LinkedHashSet<>()).add(key);
    }
    int earned(String kind){
        if(required.getOrDefault(kind,1)==1)return done.contains(kind)?1:0;
        return receipts.getOrDefault(kind,Collections.emptySet()).size();
    }
    final Set<String> expected=new LinkedHashSet<>(),done=new LinkedHashSet<>();
    boolean source,reviewed,blocked;
    static final String REVIEW="Проверка результата YafOS. ";
    interface Verify { boolean valid(String id,String tool)throws InterruptedException; }
    boolean invalidReceipt,inspectedApk,attemptedBuild;
    final Set<String> failedBuilds=new LinkedHashSet<>();
    final Set<String> programs=new LinkedHashSet<>(),unchecked=new LinkedHashSet<>();
    boolean inspectionOnly(){return inspectedApk&&!attemptedBuild&&expected.equals(Collections.singleton("inspection"));}
    boolean undeclaredInspection(){return inspectedApk&&!attemptedBuild&&expected.isEmpty()&&!done.contains("apk");}
    interface Digest {String current(String path)throws InterruptedException;}
    private void require(String kind){expected.add(kind);required.putIfAbsent(kind,1);}

    Delivery(JSONArray history)throws JSONException,InterruptedException{this(history,(id,tool)->false);}
    Delivery(JSONArray history,Verify verify)throws JSONException,InterruptedException{this(history,verify,null);}
    Delivery(JSONArray history,Verify verify,Digest digest)throws JSONException,InterruptedException{
        Map<String,String> tested=new HashMap<>();
        boolean testAttempted=false;

        int start=history.length()-1;
        while(start>=0&&!"user".equals(history.getJSONObject(start).optString("role")))start--;
        Map<String,JSONObject> pending=new HashMap<>();
        for(int i=start+1;i<history.length();i++){
            JSONObject row=history.getJSONObject(i);
            if("developer".equals(row.optString("role"))&&row.optString("content").startsWith(REVIEW))reviewed=true;
            String id=row.optString("call_id"),type=row.optString("type");
            if(id.isEmpty())continue;
            if(type.equals("function_call"))pending.put(id,row);
            if(!type.equals("function_call_output"))continue;
            JSONObject call=pending.remove(id);
            if(call==null)continue;
            JSONObject out=new JSONObject(row.getString("output"));
            String name=call.getString("name"),value=out.optString("result");
            if(out.optBoolean("notDispatched"))continue;
            JSONObject args;
            try{args=new JSONObject(call.getString("arguments"));}catch(JSONException bad){args=new JSONObject();}
            if(name.equals("calendar_add"))require("event");
            if(name.equals("theme_copy")){
                attemptedBuild=true;
                require("apk");
                String target="file:"+args.optString("path");
                String receipt=out.optString("receipt");
                if(out.optBoolean("ok")&&!receipt.isEmpty()&&verify.valid(receipt,name)){
                    failedBuilds.remove(target);
                    confirmed("apk",receipt);
                }else{
                    failedBuilds.add(target);
                    if(out.optBoolean("ok"))invalidReceipt=true;
                    String err=out.optString("error").toLowerCase(Locale.ROOT);
                    if(err.contains("withheld")||err.contains("отклон")||err.contains("отмен"))blocked=true;
                }
                continue;
            }
            boolean build=name.matches("apk_style|apk_theme|apk_rebuild");
            String app=args.optString("app").trim().toLowerCase(Locale.ROOT);
            if(build){
                attemptedBuild=true;
                require("apk");
                failedBuilds.add(app);
            }
            if(name.matches("check_program|run")){
                String path=args.optString(name.equals("run")?"path":"program");
                testAttempted=true;
                tested.remove(path);
                if(out.optBoolean("ok")&&!path.isEmpty()&&value.startsWith(name.equals("run")?"exit 0 ":"PASS • "))
                    tested.put(path,out.optString("projectDigest"));
            }
            if(!out.optBoolean("ok")){
                String err=out.optString("error").toLowerCase(Locale.ROOT);
                if(err.contains("withheld")||err.contains("отклон")||err.contains("отмен"))blocked=true;
                continue;
            }
            if(name.matches("provider_export|fs_send|app_export")){
                String key=out.optString("receipt");
                if(key.isEmpty()||!verify.valid(key,name))invalidReceipt=true;
                else confirmed("folder",key);
                continue;
            }
            if(name.equals("calendar_add")){
                String token=out.optString("receipt");
                if(token.isEmpty()||!verify.valid(token,name))invalidReceipt=true;
                else confirmed("event",token);
                continue;
            }
            if(name.equals("playback")){
                try{
                    JSONObject reported=new JSONObject(value);
                    String pkg=args.getString("package");
                    Playback.Command command=new Playback.Command(args.getString("command"));
                    boolean matched=command.queue()?reported.getBoolean("sent")&&args.getString("command").equals(reported.optString("verifiedCommand")):
                        command.matches(new Playback.State(reported.getString("state"),reported.getLong("reportedPositionMs"),0));
                    if(!pkg.isEmpty()&&pkg.equals(reported.getString("package"))&&reported.getBoolean("verified")&&matched)
                        done.add("playback");
                    else invalidReceipt=true;
                }catch(JSONException|IllegalArgumentException ex){invalidReceipt=true;}
                continue;
            }
            if(out.has("receipt")&&name.matches("avatar|photo_filter|jpg|cut_movie|movie|join|mute|slideshow|pack|zip|pdf")){
                String key=out.optString("receipt");
                if(key.isEmpty()||!verify.valid(key,name)){
                    invalidReceipt=true;
                    continue;
                }
                String kind=name.matches("avatar|photo_filter|jpg")?"image":name.matches("pack|zip")?"archive":
                    name.equals("pdf")?"pdf":"video";
                confirmed(kind,key);
                if(name.matches("cut_movie|slideshow")&&!new JSONObject(call.getString("arguments")).optString("audio").isEmpty())
                    confirmed("soundtrack",key);
                continue;
            }
            if(name.equals("outcomes")){
                for(Map.Entry<String,Integer> goal:quotas(new JSONObject(call.getString("arguments")).getString("kinds")).entrySet()){
                    expected.add(goal.getKey());
                    required.merge(goal.getKey(),goal.getValue(),Math::max);
                }
            }else if(build){
                String key=out.optString("buildId");
                if(out.optBoolean("signedBuild")&&!key.isEmpty()&&verify.valid(key,name)){
                    failedBuilds.remove(app);
                    done.add("apk");
                }else invalidReceipt=true;
            }else if(name.matches("theme_info|apk_palette|apk_layout|apk_manifest|apk_tree|apk_list|apk_diff")){
                inspectedApk=true;
                done.add("inspection");
            }else if(name.matches("apk_patch|apk_customize|apk_export_build")){
                // A low-level patch or export has its own output, never a new signed build.
                inspectedApk=false;
            }else if(name.matches("download|web_download|web_get")){
                if(value.startsWith("Скачано и проверено • inbox/")){done.add("download");source=true;}
            }else if(name.matches("import_file|fs_stage|import_text|web_save"))source=true;
            else if(name.equals("check_program")&&value.startsWith("PASS • "))done.add("test");
            else if(name.equals("unpack"))done.add("extract");
            else if(name.equals("pack")||name.equals("zip"))exported("archive",value);
            else if(name.equals("pdf"))exported("pdf",value);
            else if(name.matches("avatar|jpg"))exported("image",value);
            else if(name.equals("register_tool"))done.add("tool");
            else if(name.matches("cut_movie|movie|join|mute|slideshow")){
                exported("video",value);
                if(name.matches("cut_movie|slideshow")&&new JSONObject(call.getString("arguments")).optString("audio").length()>0)
                    exported("soundtrack",value);
            }else if(name.matches("write|patch|undo|restore_version|apply_program|compute|filter|transform|fs_run|process_text")){
                done.add("text");
                // Applying an already checked program only creates a new output file.
                if(!name.equals("apply_program"))done.remove("test");
                String path=args.optString(name.matches("write|patch|undo|restore_version")?"path":"destination");
                tested.remove(path);
                if(path.matches(".+[.](js|py)")){
                    programs.add(path);
                    done.add("program");
                }
            }else if(name.matches("run|py|js|analyze")&&value.startsWith("exit 0 "))done.add("test");
        }
        if(!failedBuilds.isEmpty())done.remove("apk");
        if(!programs.isEmpty()&&(expected.contains("test")||testAttempted)){
            require("test");
            for(String file:programs)if(!tested.containsKey(file))unchecked.add(file);
        }
        if(digest!=null)for(Map.Entry<String,String> test:tested.entrySet()){
            String file=test.getKey();
            if(file.matches(".+[.](js|py)")&&(test.getValue().isEmpty()||!test.getValue().equals(digest.current(file))))
                unchecked.add(file);
        }
        if(!unchecked.isEmpty()){
            require("test");
            done.remove("test");
        }else if(!tested.isEmpty())done.add("test");
    }
    Set<String> missing(){
        Set<String> missing=new LinkedHashSet<>();
        for(String kind:expected)if(earned(kind)<required.get(kind))missing.add(kind);
        return missing;
    }
    String missingLabels(){
        List<String> labels=new ArrayList<>();
        List<String> kinds=Arrays.asList(KINDS.split("[|]"));
        String[] names={"загрузка","текст","изображение","PDF","архив","распаковка","программа","запуск","регистрация утилиты","видео","аудиодорожка","управление плеером","проверенная копия в папке","подписанная сборка APK","анализ APK","событие календаря"};
        for(String kind:missing()){
            int need=required.get(kind);
            labels.add(names[kinds.indexOf(kind)]+(need>1?" ("+earned(kind)+"/"+need+")":""));
        }
        if(!unchecked.isEmpty())labels.add("текущая версия "+unchecked);
        if(!failedBuilds.isEmpty())labels.add("приложение "+failedBuilds);
        return String.join(", ",labels);
    }
    boolean downloadOnly(){
        return expected.isEmpty()&&done.equals(Collections.singleton("download"));
    }
    boolean review(String last){
        return !blocked&&!reviewed&&(!missing().isEmpty()||undeclaredInspection()||downloadOnly()||source&&expected.isEmpty()&&last.matches(
            "download|web_download|web_get|import_file|import_text|web_save|fs_stage|tree|file_info|routes|handlers|inspect|apps|app_support|app_routes|probe_runtime|environment|read|fs_list"));
    }
    static int[][] cuts(String ranges,int count){
        if(count<1||count>120||ranges.length()>2400)throw new IllegalArgumentException();
        String[] parts=ranges.split("[|]",-1);
        if(parts.length!=count)throw new IllegalArgumentException();
        int[][] result=new int[count][2];
        long total=0;
        for(int i=0;i<count;i++){
            if(!parts[i].matches("[0-9]{1,9}-[0-9]{1,9}"))throw new IllegalArgumentException();
            String[] ends=parts[i].split("-");
            int start=Integer.parseInt(ends[0]),end=Integer.parseInt(ends[1]);
            if(end-start<250||(total+=end-start)>120000)throw new IllegalArgumentException();
            result[i][0]=start;result[i][1]=end;
        }
        return result;
    }
    static int movieSeconds(int count){
        if(count<1||count>12)throw new IllegalArgumentException("Нужно 1–12 клипов.");
        return 10*count;
    }
    static int duration(String seconds,int count){
        if(!seconds.matches("[1-9][0-9]?")||count<1||count>12)throw new IllegalArgumentException();
        int n=Integer.parseInt(seconds);
        if(n<Math.max(2,count)||n>60)throw new IllegalArgumentException();
        return n*1000;
    }
    static String description(String tool){
        switch(tool){
            case "app_folders":return "Connected document providers for this project. Check read/write and autoRead/autoResult.";
            case "app_files":return "Search connected tree by relative path substring. Empty query lists files. Offset 0 first.";
            case "app_import":return "Copy one file from a connected app folder into the workspace and verify.";
            case "app_export":return "New verified copy of /work/file or /result into a connected folder. No overwrite.";
            case "text_handlers":return "Visible Android text processors supporting ACTION_PROCESS_TEXT.";
            case "process_text":return "Interactive text round trip with approval. Save returned text to a new project .txt file.";
            case "device_actions":return "Текущие фоновые маршруты Android, разрешения, проверка и запасные варианты. Обнови при изменении доступа.";
            case "calendar_busy":return "Занятые интервалы одного календаря без названий. start и end местные YYYY-MM-DDTHH:mm до недели.";
            case "calendar_add":return "Создать одно событие с согласия, проверить чтением. start и end местные YYYY-MM-DDTHH:mm, до 24 ч, title до 120 знаков.";
            case "scene_page":return "Искать по содержанию страницы фото YYYY-MM. Согласие на миниатюры отдельно. Возвращает совпадения с путями и next, начинай с 0.";
            case "probe_runtime":return "Проверь на устройстве доступность модулей MicroPython или встроенных объектов QuickJS. runtime строго MicroPython или QuickJS.";
            case "environment":return "Текущие права, подключённая папка, режим, место и среда исполнения. Не перечисляет личные файлы.";
            case "app_routes":return "Проверить для видимого приложения доступные фоновые действия и форматы Android. Учитывай eligible.";
            case "routes":return "Возможные действия для конкретных файлов проекта. Пути через |.";
            case "programs":return "Найти существующие программы проекта в tools/ перед написанием новой.";
            case "check_program":return "Проверить tools/имя.js или .py без записи. Единственный виртуальный вход input[filename] равен sample. Сравнить print с expected без последнего переноса. При MISMATCH исправь код и повтори тот же пример.";
            case "apply_program":return "Выполнить tools/имя.js или .py с input по именам файлов проекта через |. Записать print в новый файл и проверить чтением.";
            case "patch":return "Изменить одно точное вхождение before в текстовом файле проекта. После правки повтори тесты.";
            default:return "";
        }
    }
    static String[] options(String mime){
        if(mime.matches("image/(jpeg|png)"))return new String[]{"slideshow","photo_filter","export_file","pack"};
        if(mime.equals("image/webp"))return new String[]{"slideshow","export_file","pack"};
        if(mime.startsWith("audio/"))return new String[]{"slideshow","cut_movie","export_file","pack"};
        if(mime.startsWith("video/"))return new String[]{"movie","cut_movie","export_file","pack"};
        if(mime.equals("application/vnd.android.package-archive"))return new String[]{"theme_info","theme_copy","apk_manifest","archive_info"};
        if(mime.equals("application/zip"))
            return new String[]{"archive_info","unpack","export_file"};
        if(mime.startsWith("text/")||mime.matches("application/(json|xml|javascript)"))
            return new String[]{"read","check_program","apply_program","transform","pdf","pack","export_file"};
        return new String[]{"file_info","pack","export_file"};
    }
}
