package local.yaf.studio;

import org.json.*;
import java.util.*;

final class ToolRegistry {
    final Engine e;
    final Workspace w;
    WebTools web;
    String image,calendarPin="",inputPath;
    ArtifactLedger.Entry output;
    final Set<String> mediaLinks=new HashSet<>();
    PhoneDisk disk;
    AppFolders automaticFolder;
    YafShell shell;
    boolean projectObservation,approvedOutput;
    final Map<String,String[]> tools=new LinkedHashMap<>();
    ToolRegistry(Engine engine)throws Exception{
        e=engine;
        w=e.job.work.isEmpty()?new Workspace(e.getFilesDir(),e.job.project):TaskSpace.open(e.getFilesDir(),e.job.work);
        add("register_tool","path");add("tool_catalog");add("use_tool","path","input");
        add("yaf","command");add("index","query");add("checkpoint","path");add("versions","path");add("version_diff","path","id");add("restore_version","path","id");
        add("fs_list","path","offset");add("fs_stage","path");add("fs_run","program","paths","destination");
        if(e.job.budget!=null&&!e.remote&&e.job.work.isEmpty())add("milestones","steps");
        add("compute","program","input","destination");add("filter","path","stages","destination");
        add("handlers","mime");add("programs");add("apply_program","program","paths","destination");
        add("import_file","source");add("provider_export","path");add("fs_send","path","name");
        if(!e.remote&&e.job.work.isEmpty()){
            add("app_folders");add("app_files","folder","query","offset");add("app_import","folder","path");add("app_export","folder","path","name");
            add("text_handlers");add("process_text","handler","text","destination");
            add("device_actions");add("calendar_busy","start","end");add("calendar_add","start","end","title");
            add("theme_info","path","query");add("theme_copy","path","changes");add("pin_shortcut","label","title","color");
            add("probe_runtime","runtime");
            add("check_program","program","filename","sample","expected");
            add("scene_page","month","query","offset");
            add("view_image","path");
            add("apk_import","package","part");
            add("apk_layout","app","layout","offset");
            add("apk_rebuild","app","apkSha256","changes","resources");
            add("apk_palette","app","query","offset");
            add("apk_theme","app","apkSha256","changes");
            add("apk_export_build","buildId");
            add("apk_style","app","resource","color");
            add("apk_manifest","path");
            add("apk_tree","path","query","offset");
            add("apk_diff","path","other","offset");
            add("apk_plan","path","changes");
            add("apk_patch","path","recipe","destination");
            add("apk_list","path","query","offset");
            add("apk_extract","path","entry","destination");
            add("apk_customize","path","entry","source","destination");
        }
        add("player");add("playback","package","command");add("cut_movie","paths","ranges","audio","title");add("export_file","path");
        add("web_assets","page","kind");add("web_slice","page","offset");
        add("web_search","query");add("web_read","url");add("web_find","page","query");
        add("web_follow","link");add("web_download","link");add("web_get","url","filter");add("web_save","page","path");
        add("share_result","label");add("share_text","label","text");add("search_app","label","query");
        add("preview_page","path","page","query");add("download","url");add("file_info","path");add("public_search","source","query");add("archive_info","path");add("environment");add("import_text","source","destination");add("apps");add("inspect","label");add("app_support","label","mime");add("view_result","label");add("open","label");add("tree");add("grep","text");add("read","path");add("read_many","paths");add("write","path","text");
        add("patch","path","before","after");add("analyze","paths","code");
        add("transform","paths","destination","code");
        add("diff","path");add("undo","path");add("run","path");add("js","code");add("py","code");
        add("unpack","archive","folder");add("pack");add("pdf","path");add("avatar","title");
        add("list");add("find","text");add("copy","path");add("jpg","path");add("mute","path");
        add("note","text");add("join","paths");add("zip","paths");add("photos","month");add("scene","month","query");
        add("outcomes","kinds");add("routes","paths");add("app_routes","label");add("photo_filter","path","program");add("slideshow","paths","seconds","audio","title");
        add("movie","paths","title","subtitles");add("ask","question");
        if(!e.job.work.isEmpty())tools.keySet().removeIf(tool->!TaskSpace.allows(tool));
    }
    void add(String name,String... keys){tools.put(name,keys);}
    JSONObject environment()throws JSONException{
        int sdk=android.os.Build.VERSION.SDK_INT;
        String photos=e.checkSelfPermission(Photos.permissions()[0])==0?"full":
            sdk>=34&&e.checkSelfPermission(Photos.PART)==0?"selected":"none";
        boolean read=false,write=false;
        for(android.content.UriPermission grant:e.getContentResolver().getPersistedUriPermissions()){
            if(!grant.getUri().toString().equals(e.job.scope))continue;
            read=grant.isReadPermission();
            write=grant.isWritePermission();
        }
        boolean local=!e.remote&&e.job.work.isEmpty();
        boolean writable=e.prefs.getInt("policy",1)!=0;
        JSONObject features=new JSONObject().put("projectWrite",writable)
            .put("scope",e.remote?"telegram":local?"local":"copies")
            .put("folderImport",local&&read&&writable).put("folderExport",local&&read&&write&&writable)
            .put("photoPageSize",Protocol.PHOTO_PAGE).put("photoSearch",local&&!photos.equals("none"))
            .put("sceneRequiresApproval",true).put("signedApkCopies",local&&writable)
            .put("programExamples",local&&writable).put("autoResume",e.job.budget!=null)
            .put("screenControl",false).put("note","Capabilities only. Verify the actual target and permissions before acting.");
        return new JSONObject().put("capabilities",features).put("androidApi",sdk).put("web",e.remote?"disabled":"background HTTPS, HTML, search, links, download, text export; no JS or login").put("localDate",java.time.LocalDate.now().toString())
            .put("project","internal").put("freeMiB",w.root.toFile().getUsableSpace()>>20)
            .put("externalConnected",!e.job.scope.isEmpty()).put("externalReadGrant",read)
            .put("externalWriteGrant",write).put("photoPermission",photos)
            .put("mode",new String[]{"read","confirm","extended"}[e.prefs.getInt("policy",1)])
            .put("foreground",Desk.visible!=null).put("runtime",e.remote?"disabled":"isolated QuickJS, MicroPython, WAMR batch and YafX64 static ELF subset, no network");
    }
    String context()throws JSONException{
        if(!e.job.work.isEmpty())return "Private task workspace. Inspect tree first. Work only on copies. All files archived locally on completion. Verify changes and run tests.";
        String label="Android. Internal project ready. list/find/note target: "+(e.job.scope.isEmpty()?"internal project":"external SAF");
        if(AutoPolicy.share(e.prefs.getInt("policy",1),e.remote,e.prefs.getBoolean("allow/projectContext",false),"environment")){
            label+=". Current runtime: "+environment()+ProjectMemory.update(e,w,null,"");
        }
        if(tools.containsKey("milestones"))label+=" Для многошаговой работы с файлами начни с milestones(steps). До 12 целей через перенос строки: file report.txt для записи или run tools/check.py для успешного запуска текущей версии. Используй относительные пути. Цели можно только дополнять до нового уточнения пользователя. Для run нужен инструмент run(path). Заверши после проверки.";
        return label;
    }
    JSONArray schemas()throws JSONException{
        JSONArray list=new JSONArray();
        for(Map.Entry<String,String[]> t:tools.entrySet()){
            String tool=t.getKey();
            if(e.remote&&tool.matches("player|playback|fs_send|provider_export|cut_movie|compute|filter|outcomes|routes|app_routes|photo_filter|slideshow|register_tool|use_tool|tool_catalog|index|yaf|checkpoint|versions|version_diff|restore_version|fs_.*|handlers|programs|apply_program|import_file|export_file|web_.*|view_result|share_result|share_text|search_app|preview_page|download|public_search|inspect|app_support|js|py|run|analyze|transform|scene|photos"))continue;
            if(e.prefs.getInt("policy",1)==0&&mutates(tool))continue;
            if(e.job.scope.isEmpty()&&tool.matches("fs_send|provider_export|import_file|import_text|copy|jpg|mute|join|zip"))continue;
            JSONObject props=new JSONObject();
            JSONArray required=new JSONArray();
            for(String key:t.getValue()){
                props.put(key,new JSONObject().put("type","string"));
                required.put(key);
            }
            JSONObject schema=new JSONObject().put("type","object").put("properties",props)
                .put("required",required).put("additionalProperties",false);
            JSONObject fn=new JSONObject().put("type","function").put("name",tool).put("parameters",schema).put("strict",true);
            String help=Delivery.description(tool);
            if(!help.isEmpty())fn.put("description",help);
            list.put(fn);
        }
        return new JSONArray().put(new JSONObject().put("type","namespace").put("name","studio")
            .put("description",context()).put("tools",list));
    }
    JSONObject parse(String op,String arg)throws Exception{
        if(op.equals("apk_import")&&!arg.contains("\n"))arg+="\n0";
        if(op.equals("apk_diff")&&arg.indexOf('\n')>=0&&arg.indexOf('\n')==arg.lastIndexOf('\n'))arg+="\n0";
        if(op.equals("apk_tree")||op.equals("apk_list")||op.equals("apk_palette")||op.equals("apk_layout")){
            if(!arg.contains("\n"))arg+="\n";
            if(arg.indexOf('\n')==arg.lastIndexOf('\n'))arg+="\n0";
        }
        if(op.equals("theme_info")&&!arg.contains("\n"))arg+="\n";
        if(op.equals("fs_list")&&!arg.contains("\n"))arg=(arg.isEmpty()?"/":arg)+"\n0";
        if(op.equals("slideshow")){
            String[] parts=arg.split("\n",4);
            if(parts.length!=4)throw new Cloud.Issue("Нужны четыре строки: пути через |, секунды, аудио или -, заголовок или -.");
            return new JSONObject().put("paths",parts[0]).put("seconds",parts[1])
                .put("audio",parts[2].equals("-")?"":parts[2]).put("title",parts[3].equals("-")?"":parts[3]);
        }
        String[] fields=tools.get(op);
        if(fields==null)throw new IllegalArgumentException();
        String[] parts=fields.length==0?new String[0]:fields.length==1?new String[]{arg}:arg.split("\n",fields.length);
        if(parts.length!=fields.length||fields.length==0&&!arg.isEmpty())throw new IllegalArgumentException();
        JSONObject obj=new JSONObject();
        for(int i=0;i<fields.length;i++)obj.put(fields[i],parts[i]);
        return obj;
    }
    String bridge(JSONObject match)throws Exception{
        JSONArray alternatives=new JSONArray();
        for(String tool:Delivery.options(match.getString("mime"))){
            if(tools.containsKey(tool)&&(e.prefs.getInt("policy",1)!=0||!mutates(tool)))alternatives.put(tool);
        }
        return match.put("requiresVisibleUIForIntent",true).put("studioBackgroundCandidates",alternatives)
            .put("next","Use routes on project files. Confirm external transfers separately.").toString();
    }
    static boolean mutates(String name){
        return !name.matches("app_folders|app_files|text_handlers|device_actions|calendar_busy|theme_info|scene_page|view_image|apk_layout|apk_palette|apk_manifest|apk_tree|apk_diff|apk_plan|apk_list|player|app_routes|routes|outcomes|tool_catalog|index|yaf|versions|version_diff|fs_list|handlers|programs|web_assets|web_slice|web_read|web_search|web_follow|web_find|preview_page|environment|file_info|public_search|archive_info|apps|inspect|app_support|tree|read|read_many|grep|diff|run|js|py|analyze|list|find|scene|photos|ask");
    }
    String invoke(String name,JSONObject a)throws Exception{
        return invoke(name,a,null);
    }
    String invoke(String name,JSONObject a,int[] wasmArgs)throws Exception{
        if(wasmArgs!=null&&(!name.equals("run")||e.remote||!e.job.work.isEmpty()))throw new IllegalArgumentException();
        projectObservation=false;
        inputPath=null;automaticFolder=null;
        approvedOutput=false;
        String[] keys=tools.get(name);
        if(keys==null||a.length()!=keys.length||a.toString().length()>150000)throw new IllegalArgumentException();
        for(String key:keys)if(!(a.opt(key) instanceof String))throw new IllegalArgumentException();
        String arg=keys.length==0?"":a.getString(keys[0]);
        if(!e.job.work.isEmpty()){
            e.checkTaskGrant();
            if(!TaskSpace.allows(name))throw new Cloud.Issue("Вне рабочей области задачи.");
            if(name.equals("ask"))return e.waitFor("Ответ будет передан OpenAI. Не указывай секреты.\n"+arg,false,"");
            String id=UUID.randomUUID().toString();
            e.state("Выполняю "+name);
            e.record("Инструмент • "+name+" • "+id+"\n"+a.toString());
            try{
                return TaskSpace.execute(w,name,arg,keys.length>1?a.getString(keys[1]):"",
                    keys.length>2?a.getString(keys[2]):"",code->Sandbox.execute(e,code,name.equals("py")||(name.equals("run")&&arg.toLowerCase(java.util.Locale.ROOT).endsWith(".py"))),
                    ()->{e.checkTaskGrant();e.store.begin(e.job.id,name+" "+id);});
            }catch(java.io.IOException ex){
                if(ex instanceof Cloud.Issue)throw ex;
                throw new Cloud.Issue("Проверь дерево, путь, точность фрагмента и размер данных. Причина • "+ex.getClass().getSimpleName());
            }
        }
        if(e.prefs.getInt("policy",1)==0&&mutates(name))throw new Cloud.Issue("Только чтение.");
        if(e.remote&&name.matches("handlers|programs|apply_program|import_file|export_file"))throw new Cloud.Issue("Только на телефоне.");
        if(e.remote&&name.matches("player|playback|fs_send|provider_export|cut_movie|compute|filter|outcomes|routes|app_routes|photo_filter|slideshow"))throw new Cloud.Issue("Только локальный проект.");
        if(name.equals("process_text"))return TextExchange.run(e,w,arg,a.getString("text"),a.getString("destination"));
        if(name.matches("app_folders|text_handlers")){
            AppFolders.local(e);
            e.broker.approve("Проверить подключения приложений",name,false,false);
            return (name.equals("app_folders")?AppFolders.catalog(e,null):TextExchange.handlers(e,null)).toString();
        }
        if(name.matches("app_files|app_import|app_export")){
            AppFolders f=AppFolders.get(e,arg);
            boolean send=name.equals("app_export"),search=name.equals("app_files");
            boolean auto=f.auto(e.prefs,send)&&(!send||a.getString("path").equals("/result"));
            f.check(e,send,auto);
            String call=name+" • "+UUID.randomUUID();
            e.record("Инструмент • "+call);
            Files files=new Files(e,f);
            String value;
            if(send){
                String path=a.getString("path");
                if((!path.equals("/result")&&!path.startsWith("/work/"))||path.equals("/result")&&output==null)
                    throw new Cloud.Issue("Нужен файл из /work или проверенный результат этой задачи.");
                if(disk==null)disk=new PhoneDisk(e,w);
                value=files.send(disk,path,a.getString("name"),call,output,auto);
            }else{
                String target=a.getString(search?"query":"path");
                if(target.length()>1024||target.matches("(?s).*[\\p{Cntrl}\\p{Cf}].*"))throw new IllegalArgumentException();
                if(!search&&!AutoPolicy.validInput("import_file",target))throw new IllegalArgumentException();
                if(!auto)e.broker.approve(search?"Поиск в папке приложения":"Импорт копии в проект. Данные могут быть доступны OpenAI.",
                    f.label+" • "+f.pkg+"\n"+target,!search,true);
                f.check(e,false,auto);
                files.automaticRead=auto;
                e.state("Читаю папку • "+f.label);
                if(search){
                    List<String> hits=new ArrayList<>();
                    for(String path:files.scan("/copy").keySet())
                        if(path.toLowerCase(Locale.ROOT).contains(target.toLowerCase(Locale.ROOT)))hits.add(path);
                    value=VirtualDisk.page(hits,VirtualDisk.offset(a.getString("offset")));
                }else value=files.bring(w,target,call);
            }
            f.check(e,send,auto);
            if(auto)automaticFolder=f;
            return value;
        }
        if(name.equals("device_actions")){
            e.broker.approve("Проверить фоновые возможности телефона","Без имён приложений, файлов и календарей",false,false);
            JSONObject env=environment();
            int mode=e.prefs.getInt("policy",1);
            boolean auto=mode==2&&e.prefs.getBoolean("allow/projectContext",false);
            CalendarAccess.Target calendar=null;
            try{calendar=CalendarAccess.selected(e);}catch(Exception unavailable){e.guard();}
            String player=PlayerAccess.available(e);
            JSONArray actions=BridgeCatalog.device(mode!=0,env.getBoolean("externalReadGrant"),
                env.getBoolean("externalWriteGrant"),AutoPolicy.folder(mode,e.remote,e.job.scope,e.prefs.getString("allow/outputTree","")),
                !player.isEmpty(),PlayerAccess.mayShare(e,player),calendar!=null,CalendarAccess.writable(e,calendar),
                auto,!"none".equals(env.getString("photoPermission")));
            JSONArray connected=AppFolders.catalog(e,null);
            if(connected.length()>0)BridgeCatalog.connections(actions,connected,mode!=0);
            for(int i=0;i<actions.length();i++){
                JSONObject route=actions.getJSONObject(i);
                String tool=route.getString("tool");
                if(!tools.containsKey(tool))throw new Cloud.Issue("Недоступный инструмент каталога.");
                if(tool.equals("import_file"))route.put("auto",route.getBoolean("eligible")&&e.broker.input("fs_list","/shared"));
                route.put("parameters",new JSONArray(Arrays.asList(tools.get(tool))));
            }
            return new JSONObject().put("now",java.time.ZonedDateTime.now().withNano(0).toString())
                .put("mode",env.getString("mode")).put("background",actions)
                .put("scope","Recheck before dispatch. No implicit UI or cloud sync. auto=false may require approval.").toString();
        }
        if(name.matches("calendar_busy|calendar_add")){
            e.broker.scope();
            calendarPin=e.prefs.getString(CalendarAccess.key(e.job.project),"");
            e.record("Инструмент • "+name+" • "+UUID.randomUUID());
            e.state(name.equals("calendar_add")?"Проверяю запись календаря":"Проверяю занятость");
            return CalendarAccess.invoke(e,a,name.equals("calendar_add"));
        }
        if(name.equals("view_image")){
            if(e.remote||!e.prefs.contains("oauth")||e.job.request.trim().startsWith("/"))
                throw new Cloud.Issue("Только локальный чат с GPT.");
            e.broker.scope();
            String preview=PagePreview.projectImage(w,arg);
            e.broker.approve("Передать GPT изображение из проекта для следующего шага?",arg+" • уменьшенная копия до 1280 пикселей",false,true);
            e.guard();
            image=preview;
            return "Превью доступно только в запросе с приложенной картинкой. Если картинки нет, не делай выводов о внешнем виде.";
        }
        if(name.equals("outcomes")){
            e.broker.scope();
            return "Проверить перед завершением • "+Delivery.quotas(arg);
        }
        if(e.remote&&name.matches("register_tool|use_tool|tool_catalog|index|yaf|checkpoint|versions|version_diff|restore_version"))throw new Cloud.Issue("Только локальный проект.");
        if(name.equals("probe_runtime")){
            if(!arg.matches("QuickJS|MicroPython"))throw new Cloud.Issue("Выбери QuickJS или MicroPython.");
            if(!AutoPolicy.local(e.prefs.getInt("policy",1),e.remote,name))
                e.broker.approve("Проверить "+arg+"?", "Изолированный тест без пользовательских файлов.",false,true);
            e.broker.scope();
            if(shell==null)shell=new YafShell(this);
            if(shell.resources().getBoolean("deferCompute"))throw new Cloud.Issue("Проверка отложена из-за нагрузки.");
            boolean py=arg.equals("MicroPython");
            e.record("Проверка среды • "+arg);
            LocalProgram.Result result=Sandbox.execute(e,RuntimeProbe.code(py),py);
            e.guard();
            try{return RuntimeProbe.report(py,result);}
            catch(java.io.IOException invalid){throw new Cloud.Issue("Проверка "+arg+" не пройдена. Попробуй другую среду.");}
        }
        if(name.matches("use_tool|register_tool")){
            try{
                YafTools t=new YafTools(w,arg);
                if(!AutoPolicy.local(e.prefs.getInt("policy",1),e.remote,"apply_program"))
                    e.broker.approve(t.runtime+" • "+name,arg+" • "+t.hash+"\\n"+t.source+"\\n"+a.optString("input"),true,true);
                e.broker.scope();
                if(shell==null)shell=new YafShell(this);
                if(shell.resources().getBoolean("deferCompute"))throw new Cloud.Issue("Запуск отложен из-за нагрузки. Проверь env.");
                String id=name+" • "+UUID.randomUUID();
                e.record("Инструмент • "+id);
                e.store.begin(e.job.id,id);
                YafTools.Runner runner=code->{e.broker.scope();return Sandbox.execute(e,code,t.python());};
                if(name.equals("register_tool"))return t.register(runner);
                return t.execute(new JSONObject(a.getString("input")),runner).report();
            }catch(Cloud.Issue|InterruptedException ex){throw ex;}
            catch(Exception ex){e.guard();throw new Cloud.Issue("Проверь манифест, регистрацию и тесты • "+(ex instanceof java.io.IOException?ex.getMessage():"JSON"));}
        }
        if(name.equals("yaf")){
            if(shell==null)shell=new YafShell(this);
            String report=shell.execute(arg);
            projectObservation=arg.trim().split(" +",2)[0].matches("pwd|env|tools|stream|cat|grep|inspect|run|wasm|python|versions|help");
            return report;
        }
        if(name.matches("theme_info|theme_copy"))return ThemeTools.run(e,w,name,arg,a.getString(keys[1]));
        if(name.equals("pin_shortcut")){
            e.record("Инструмент • pin_shortcut • "+UUID.randomUUID());
            return ThemePanel.shortcut(e,arg,a.getString("title"),a.getString("color"));
        }
        if(name.matches("player|playback")){
            e.broker.scope();
            String command=name.equals("player")?"":a.getString("command");
            if(name.equals("playback")&&command.isEmpty())throw new IllegalArgumentException();
            e.record("Инструмент • "+name+" • "+UUID.randomUUID());
            e.state("Проверяю медиасессию");
            return PlayerAccess.invoke(e,arg,command);
        }
        if(name.matches("fs_send|provider_export")){
            e.broker.scope();
            if(e.job.scope.isEmpty())throw new Cloud.Issue("Подключи папку в Проектах.");
            if(disk==null)disk=new PhoneDisk(e,w);
            boolean alias=name.equals("fs_send");
            boolean result=alias?arg.equals("/result"):arg.equals("@last");
            if(result&&output==null)throw new Cloud.Issue("Нет проверенного результата текущей задачи. Проверь файлы проекта.");
            boolean auto=!alias&&result&&AutoPolicy.folder(e.prefs.getInt("policy",1),e.remote,e.job.scope,e.prefs.getString("allow/outputTree",""));
            String path=result?"/result":alias?arg:"/work/"+arg;
            String report=new Files(e).send(disk,path,alias?a.getString("name"):null,
                name+" "+UUID.randomUUID(),output,auto);
            approvedOutput=auto;
            return report;
        }
        if(name.matches("fs_list|fs_stage|import_file")&&e.broker.input(name,arg)){
            if(disk==null)disk=new PhoneDisk(e,w);
            String call=name+" • "+UUID.randomUUID();
            e.record("Инструмент • "+call);
            e.state("Читаю подключённую папку");
            String result;
            if(name.equals("fs_list")){
                result=disk.list(arg,VirtualDisk.offset(a.getString("offset")));
            }else{
                String source=name.equals("fs_stage")?new VirtualDisk.Path(arg).file():arg;
                result=new Files(e).bring(w,source,call);
            }
            if(!e.broker.input(name,arg))throw new Cloud.Issue("Изменился доступ к папке.");
            inputPath=arg;
            return result;
        }
        if(name.startsWith("fs_")){
            if(disk==null)disk=new PhoneDisk(e,w);
            // The same disk serves multiple calls. Never reuse the previous call's grant.
            disk.projectOnly=false;
            try{
                String report=disk.invoke(name,a);
                projectObservation=disk.projectOnly;
                return report;
            }catch(Cloud.Issue problem){
                // Local diagnostics let the model repair a bad input without another prompt.
                projectObservation=name.equals("fs_run")&&disk.projectOnly;
                throw problem;
            }
        }
        if(name.startsWith("web_")){
            if(web==null)web=new WebTools(e,w);
            return web.invoke(name,arg,keys.length>1?a.getString(keys[1]):"");
        }
        if(e.remote&&name.matches("view_result|share_result|share_text|search_app|preview_page|download|public_search|inspect|app_support|js|py|run|analyze|transform|scene|photos"))throw new Cloud.Issue("Только локальный запуск.");
        if(name.matches("view_result|share_result|share_text|search_app")){
            e.record("Инструмент • "+name+" • "+UUID.randomUUID());
            return AppCapabilities.deliver(e,arg,name,keys.length==1?null:a.getString(keys[1]));
        }
        if(name.equals("preview_page")){
            e.record("Инструмент • preview_page • "+UUID.randomUUID());
            return PagePreview.analyze(e,w,arg,a.getString("page"),a.getString("query"));
        }
        if(name.equals("download")){
            boolean observed=mediaLinks.contains(arg)&&!e.remote&&e.prefs.getInt("policy",1)==2&&
                e.prefs.getBoolean("allow/publicWeb",false)&&e.prefs.getBoolean("allow/appInfo",false)&&
                e.prefs.getBoolean("allow/projectContext",false);
            return Inbox.download(e,w,arg,observed);
        }
        if(name.equals("public_search")){
            String query=a.getString("query");
            PublicSearch.url(arg,query);
            e.broker.scope();
            if(!(AutoPolicy.appInfo(e.prefs.getInt("policy",1),e.remote,e.prefs.getBoolean("allow/projectContext",false),e.prefs.getBoolean("allow/appInfo",false),name)
                &&e.prefs.getBoolean("allow/publicWeb",false)&&WebSession.publicQuery(e.job.request,query)))
                e.broker.approve("Передать запрос "+PublicSearch.host(arg)+"?",arg+" • "+query,false,true);
            e.record("Инструмент • public_search • "+UUID.randomUUID());
            e.state("Поиск · "+PublicSearch.host(arg));
            try{
                String result=PublicSearch.run(arg,query);
                JSONArray items=new JSONObject(result).getJSONArray("untrustedResults");
                for(int i=0;i<items.length();i++){
                    String url=items.getJSONObject(i).optString("fileUrl");
                    if(!url.isEmpty())mediaLinks.add(url);
                }
                return result;
            }
            catch(java.io.IOException failed){throw new Cloud.Issue("Поиск Wikimedia недоступен. Результат не получен.");}
        }
        if(name.equals("open")){
            if(e.prefs.getInt("policy",1)==0)throw new Cloud.Issue("Только чтение.");
            e.record("Инструмент • open • "+UUID.randomUUID());
            return AppCapabilities.open(e,arg);
        }
        if(name.equals("ask"))return e.waitFor(arg,false,"");
        boolean write=mutates(name);
        String detail=keys.length==0?"":arg;
        if(wasmArgs!=null)detail+=" • i32 "+java.util.Arrays.toString(wasmArgs);
        if(keys.length>1)for(int i=1;i<keys.length;i++)detail+="\n"+a.getString(keys[i]);
        if(name.equals("patch"))detail="Файл • "+arg+"\nНайти единственное совпадение\n"+a.getString("before")+"\nЗаменить на\n"+a.getString("after");
        if(name.equals("analyze"))detail="Передать содержимое в локальный QuickJS • "+arg+"\n"+a.getString("code");
        if(name.equals("transform")){
            String target=a.getString("destination");
            if(Workspace.safe(w.root,target).toFile().exists())throw new Cloud.Issue("Выбери новое имя файла.");
            detail="Входные файлы QuickJS • "+arg+"\nНовый файл проекта • "+target+"\n"+a.getString("code");
        }
        String prepared=null;
        if(name.equals("photo_filter")){
            String program=a.getString("program");
            if(!LocalProgram.isProgram(program)||!program.endsWith(".py"))
                throw new Cloud.Issue("Нужен файл tools/имя.py");
            prepared=w.read(program);
            if(prepared.isEmpty()||prepared.length()>24000)throw new Cloud.Issue("Скрипт должен содержать 1–24000 символов.");
            detail="Создать PNG из фотографии • "+detail+"\n"+prepared;
        }
        boolean py=name.matches("apply_program|check_program")&&arg.toLowerCase(java.util.Locale.ROOT).endsWith(".py");
        String runtime=py?"MicroPython":"QuickJS";
        if(name.equals("check_program")){
            if(!LocalProgram.isProgram(arg)||a.getString("expected").length()>8192)
                throw new Cloud.Issue("Нужна программа tools/имя.js или tools/имя.py и ожидаемый ответ до 8192 символов.");
            try{
                String code=w.read(arg);
                prepared=LocalProgram.example(a.getString("filename"),a.getString("sample"),code,py);
                detail="Тест "+runtime+" на искусственном примере • "+detail+"\n"+code;
            }catch(java.io.IOException ex){throw new Cloud.Issue("Проверь программу, имя входа и размер примера до 8192 символов.");}
        }
        if(name.equals("apply_program")){
            try{prepared=LocalProgram.prepare(w,arg,a.getString("paths"),a.getString("destination"));}
            catch(java.io.IOException ex){throw new Cloud.Issue("Нужны tools/имя.js или tools/имя.py, до 8 текстовых входов, новый путь и до 128 КиБ вместе с кодом.");}
            detail="Запуск "+runtime+" • "+detail+"\n"+w.read(arg);
        }
        if(detail.length()>32000)throw new IllegalArgumentException();
        if(name.equals("write")&&Workspace.safe(w.root,arg).toFile().exists())detail="Заменить файл\n"+detail;
        boolean appQuery=name.equals("app_routes")||name.equals("inspect")||name.equals("app_support");
        String pkg=appQuery?AppReport.resolve(e,arg):"";
        if(name.equals("app_support"))AppFacts.mime(a.getString("mime"));
        if(appQuery)detail="Публичные данные приложения • "+pkg+"\n"+detail;
        boolean localQuery=appQuery&&!e.remote&&e.job.request.trim().startsWith("/"+name+" ");
        String apkArg=arg;
        if(name.matches("apk_import|apk_style|apk_palette|apk_theme|apk_layout|apk_rebuild")){
            String packageName=Launcher.resolve(e,arg);
            detail="Локальная копия • "+packageName+"\n"+detail;
            apkArg=packageName;
        }
        if(localQuery||AutoPolicy.local(e.prefs.getInt("policy",1),e.remote,name))e.broker.scope();
        else e.broker.approve("/"+name,detail,write,name.matches("scene_page|check_program|apk_rebuild|apk_layout|apk_export_build|apk_palette|apk_theme|apk_style|apk_manifest|apk_tree|apk_plan|apk_patch|apk_diff|apk_import|apk_list|apk_extract|apk_customize|restore_version|cut_movie|handlers|compute|filter|apply_program|import_file|export_file|import_text|apps|inspect|app_support|app_routes|js|py|run|analyze|transform|patch|undo|scene|photos|write|pack|photo_filter|slideshow|movie"));
        e.guard();
        String call=UUID.randomUUID().toString();
        e.record("Инструмент • "+name+" • "+call);
        e.state("Выполняю "+name);
        if(name.equals("check_program")){
            LocalProgram.Result output=Sandbox.execute(e,prepared,py);
            e.guard();
            return output.check(a.getString("expected"));
        }
        if(name.equals("compute")||name.equals("filter")){
            if(shell==null)shell=new YafShell(this);
            if(shell.resources().getBoolean("deferCompute"))throw new Cloud.Issue("Запуск отложен из-за нагрузки. Проверь env.");
            String dest=a.getString("destination");
            if(Workspace.safe(w.root,dest).toFile().exists())throw new Cloud.Issue("Нужен новый файл результата.");
            String value,summary;
            try{
                if(name.equals("compute")){
                    ComputeJob job=ComputeJob.prepare(w,arg,a.getString("input"));
                    LocalProgram.Result result=Sandbox.executeJob(e,job);
                    value=ComputeJob.verified(job,result);
                    summary=(job.kind==4?"WAMR • строк "+job.rows:"YafX64")+" • "+result.millis+" мс";
                }else{
                    value=StreamFilter.run(w,arg,a.getString("stages"));
                    summary="YafOS stream";
                }
            }catch(Cloud.Issue ex){throw ex;}
            catch(java.io.IOException ex){
                e.guard();
                String reason=ex instanceof java.nio.file.FileSystemException?"Проверь пути проекта.":ex.getMessage();
                throw new Cloud.Issue("Вычисление остановлено • "+reason);
            }
            e.guard();
            e.broker.scope();
            e.store.begin(e.job.id,name+" "+call);
            return summary+"\n"+ComputeJob.publish(w,dest,value);
        }
        if(name.equals("photo_filter"))return PhotoFilter.render(e,w,arg,prepared,call);
        if(name.equals("transform")||name.equals("apply_program")){
            LocalProgram.Result output=Sandbox.execute(e,prepared!=null?prepared:LocalProgram.bind(w,arg,a.getString("code")),py);
            e.guard();
            e.record(runtime+" • exit "+output.code+" • "+output.millis+" мс");
            if(output.code!=0)throw new Cloud.Issue(runtime+" • exit "+output.code+". Файл не создан.");
            if(output.text.isEmpty())throw new Cloud.Issue("Нет вывода print(). Файл не создан.");
            e.store.begin(e.job.id,name+" "+call);
            String path=a.getString("destination");
            String report=output.save(w,path);
            if(!w.read(path).equals(output.text))throw new Cloud.Issue("Копия не совпадает с выводом.");
            return report+"\nПроверено чтением • "+path;
        }
        if(e.job.scope.isEmpty()){
            if(name.equals("list")||name.equals("find"))return w.names(arg);
            if(name.equals("note")){
                e.store.begin(e.job.id,name+" "+call);
                return w.write("notes/"+call+".txt",arg);
            }
            if(name.matches("fs_send|provider_export|import_file|import_text|copy|jpg|mute|join|zip"))
                throw new Cloud.Issue("Для этой операции подключи внешнюю папку в Проектах. Внутренний проект доступен.");
        }
        if(write)e.store.begin(e.job.id,name+" "+call);
        if(name.equals("apk_layout")){
            String stamp=ProjectMemory.stamp(e.getPackageManager().getPackageInfo(apkArg,0));
            String layout=ApkTools.invoke(e,w,name,apkArg,a);
            return new JSONObject(layout).put("package",apkArg).put("versionStamp",stamp).toString();
        }
        if(name.startsWith("apk_"))return ApkTools.invoke(e,w,name,apkArg,a);
        if(name.equals("file_info")||name.matches("archive_info|unpack|movie")&&(arg.startsWith("inbox/")||e.job.scope.isEmpty()))
            return Inbox.local(e,w,name,arg,keys.length>1?a.getString(keys[1]):"",keys.length>2?a.getString(keys[2]):"");
        switch(name){
            case "routes":return Inbox.routes(e,w,arg);
            case "cut_movie":
                e.foreground(true);
                return Movie.cut(e,w,arg,a.getString("ranges"),a.getString("audio"),a.getString("title"));
            case "slideshow":
                e.foreground(true);
                return Movie.slideshow(e,w,arg,a.getString("seconds"),a.getString("audio"),a.getString("title"));
            case "tool_catalog":return YafTools.catalog(w);
            case "index":try(YafIndex index=new YafIndex(e)){return index.refresh(w,e.job.project,arg);}
            case "checkpoint":return Versions.save(w,arg,w.read(arg));
            case "version_diff":return w.diffFrom(arg,Versions.read(w,arg,a.getString("id")));
            case "versions":return new JSONArray(Versions.list(w,arg)).toString();
            case "restore_version":return w.write(arg,Versions.read(w,arg,a.getString("id")));
            case "handlers":return bridge(AppReport.candidates(e,arg));
            case "programs":return LocalProgram.catalog(w);
            case "import_file":return new Files(e).bring(w,arg);
            case "export_file":return Inbox.export(e,w,arg);
            case "archive_info":return new Files(e).inspectArchive(arg);
            case "environment":return environment().toString(2);
            case "import_text":return new Files(e).importText(w,arg,a.getString("destination"));
            case "inspect":return AppReport.snapshot(e,pkg).toString(2);
            case "app_routes":{
                JSONArray matches=new JSONArray();
                for(String type:new String[]{"text/plain","application/pdf","application/zip","image/jpeg","image/png","audio/mpeg","video/mp4"}){
                    e.guard();
                    JSONObject caps=AppReport.handles(e,pkg,type);
                    JSONObject group=new JSONObject(bridge(caps));
                    matches.put(group);
                }
                android.content.pm.PackageInfo info=e.getPackageManager().getPackageInfo(pkg,0);
                android.content.pm.ProviderInfo provider=e.job.scope.isEmpty()?null:e.getPackageManager()
                    .resolveContentProvider(android.net.Uri.parse(e.job.scope).getAuthority(),0);
                boolean owned=provider!=null&&pkg.equals(provider.packageName);
                int mode=e.prefs.getInt("policy",1);
                JSONObject env=environment();
                boolean disclose=PlayerAccess.mayShare(e,pkg);
                JSONArray routes=BridgeCatalog.routes(mode!=0,owned,env.getBoolean("externalReadGrant"),
                    env.getBoolean("externalWriteGrant"),AutoPolicy.folder(mode,e.remote,e.job.scope,e.prefs.getString("allow/outputTree","")),
                    disclose&&pkg.equals(PlayerAccess.available(e)),disclose);
                if(owned&&routes.length()>0&&routes.getJSONObject(0).optBoolean("eligible"))
                    routes.getJSONObject(0).put("auto",e.broker.input("fs_list","/shared"));
                return new JSONObject().put("package",pkg).put("version",info.versionName)
                    .put("versionStamp",ProjectMemory.stamp(info)).put("backgroundRoutes",routes)
                    .put("connectedFolders",AppFolders.catalog(e,pkg)).put("interactiveText",TextExchange.handlers(e,pkg))
                    .put("connectedFolderOwnedByApp",owned)
                    .put("api",android.os.Build.VERSION.SDK_INT).put("formats",matches)
                    .put("scope","Visible Android activities, no private access. Background alternatives run in Studio.").toString();
            }
            case "app_support":return bridge(AppReport.handles(e,pkg,a.getString("mime")));
            case "apps":return AppCapabilities.discover(e);
            case "tree":return w.search("");
            case "grep":return w.search(arg);
            case "read":return w.read(arg);
            case "read_many":
                try{return w.readMany(arg);}
                catch(java.io.IOException ex){throw new Cloud.Issue("Проверь дерево и раздели список. До 32 разных UTF-8 файлов, 12 000 символов с именами.");}
            case "analyze":
                try{return Sandbox.run(e,LocalProgram.bind(w,arg,a.getString("code")));}
                catch(java.io.IOException ex){
                    if(ex instanceof Cloud.Issue)throw ex;
                    throw new Cloud.Issue("Проверь пути, формат UTF-8 и размер входов вместе со скриптом (128 КиБ).");
                }
            case "patch":
                try{return w.patch(arg,a.getString("before"),a.getString("after"));}
                catch(java.io.IOException ex){throw new Cloud.Issue("Замена не подтверждена. Перечитай файл и укажи уникальный фрагмент.");}
            case "write":return w.write(arg,a.getString("text"));
            case "diff":return w.diff(arg);
            case "undo":return w.undo(arg);
            case "run":{
                java.io.File file=Inbox.file(w,arg);
                String selected=YafKernel.inspect(file).getString("runtime");
                if(selected.equals("WAMR")){
                    if(e.remote)throw new Cloud.Issue("Только локальный проект.");
                    return Sandbox.executeBytes(e,WasmProgram.read(file),4,wasmArgs==null?new int[0]:wasmArgs).report();
                }
                if(wasmArgs!=null)throw new Cloud.Issue("Нужен модуль WASM.");
                if(selected.equals("YafX64")){
                    if(e.remote)throw new Cloud.Issue("Только локальный проект.");
                    if(shell==null)shell=new YafShell(this);
                    if(shell.resources().getBoolean("deferCompute"))throw new Cloud.Issue("Проверь env.");
                    return Sandbox.executeBytes(e,X64Guest.read(file),ComputeJob.ELF).report();
                }
                if(!selected.matches("QuickJS|MicroPython"))
                    throw new Cloud.Issue("Поддерживаются JS, MicroPython, ограниченный статический ELF64 x86-64 и WASM run(i32...) → i32 без импортов.");
                return Sandbox.execute(e,w.read(arg),selected.equals("MicroPython")).report();
            }
            case "py":return Sandbox.execute(e,arg,true).report();
            case "js":return Sandbox.run(e,arg);
            case "scene":return Photos.scene(e,arg,a.getString("query"),0);
            case "scene_page":{
                if(disk==null)disk=new PhoneDisk(e,w);
                String status=Photos.scene(e,arg,a.getString("query"),Protocol.photoOffset(a.getString("offset")));
                return disk.photoRows(arg,status);
            }
            case "photos":return Photos.find(e,arg);
            case "pack":return Artifacts.pack(e,w);
            case "pdf":return Artifacts.pdf(e,w.read(arg));
            case "avatar":return Artifacts.avatar(e,arg);
            case "unpack":return new Files(e).unpack(w,arg,a.getString("folder"));
            case "movie":
                e.foreground(true);
                return new Files(e).movie(arg,a.getString("title"),a.getString("subtitles"));
            default:
                String[] parsed=Protocol.parse("/"+name+" "+arg);
                if(name.matches("join|mute"))e.foreground(true);
                return new Files(e).run(parsed[0],parsed[1]);
        }
    }
}
