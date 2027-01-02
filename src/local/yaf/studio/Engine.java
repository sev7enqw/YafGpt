package local.yaf.studio;
import android.app.*;
import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
public class Engine extends Service {
 String receipt;
 void saveReceipt(String name,android.net.Uri uri,long bytes,byte[] hash){
    try{receipt=new ArtifactLedger(getNoBackupFilesDir(),job.id).save(name,uri.toString(),bytes,hash);}
    catch(java.io.IOException ex){receipt="";record("Не удалось сохранить подтверждение экспорта.");}
 }
 static volatile Engine live;
 static volatile String question="",draft="",stage="Готов к работе",pair="";
 static volatile boolean permission=false,busy=false;
 static String selected(SharedPreferences p){
    return p.getString("selection",models[Math.min(1,p.getInt("model",0))]);
 }
 static final String[] models={"gpt-6.1-terra","gpt-6.2-sol"};
 static StringBuilder journal=new StringBuilder(),chat=new StringBuilder();
 static synchronized String conversation(){return chat.toString();}
 static synchronized void message(String value){
    chat.append(value).append("\n\n");
    if(chat.length()>20000)chat.delete(0,chat.length()-18000);
 }
 static synchronized String history(){return journal.toString();}
 static synchronized void log(String t){journal.append(t).append("\n\n");if(journal.length()>18000)journal.delete(0,journal.length()-16000);}
 SharedPreferences prefs;volatile Thread active,poll;
 volatile boolean off;volatile long owner;
 final BlockingQueue<String> response=new LinkedBlockingQueue<>();
 NotificationManager nm;
 TaskStore store;
 volatile TaskStore.Job job;
 CapabilityBroker broker;
 volatile String connection=UUID.randomUUID().toString();
 volatile long approval;
 synchronized void reply(long id,String text){
    if(approval==id&&!question.isEmpty()&&response.isEmpty())response.offer(text);
 }

 final Session session=new Session();
 final ExecutorService intake=Executors.newSingleThreadExecutor();
 int accepting;
 final Handler handler=new Handler(Looper.getMainLooper());
 Runnable idleStop;

 boolean restored;
 int lastStart;
 synchronized void finishTask(){
    active=null;
    // Keep the queue locked until the next claim is resolved.
    long ticket=session.finish();
    job=null;
    if(pump())return;busy=false;
    idleStop=()->{
        synchronized(Engine.this){
            if(!off && live==this && poll==null && accepting==0 && session.idle(ticket)) stopSelfResult(lastStart);
        }
    };
    if(poll==null)handler.postDelayed(idleStop,30000);
 }
 void foreground(boolean media){
    int type=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
    if(media && Build.VERSION.SDK_INT>=35){
        type=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING;
        if(poll!=null) type|=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
    }
    startForeground(12,notice(stage,true),type);
 }
 public IBinder onBind(Intent i){return null;}
 static void channels(Context ctx){
    NotificationManager manager=ctx.getSystemService(NotificationManager.class);
    if(manager.getNotificationChannel("run")==null)
        manager.createNotificationChannel(new NotificationChannel("run","Фоновая работа",2));
    if(manager.getNotificationChannel("asks")==null)
        manager.createNotificationChannel(new NotificationChannel("asks","Вопросы и завершение",4));
 }
 public void onCreate(){
    super.onCreate();
    nm=getSystemService(NotificationManager.class);
    channels(this);
    stage="Запускаю службу";
    foreground(false);
    live=this;
    prefs=getSharedPreferences("studio",0);
    store=TaskStore.get(this);
    intake.execute(()->{
        try{
            synchronized(Engine.this){
                if(!off&&live==this)restored=store.recover(prefs);
            }
        }
        catch(android.database.SQLException ex){
            log("Не удалось открыть журнал задач.");
            synchronized(this){off=true;stopSelf();}
        }
    });
 }
 PendingIntent action(String s){return PendingIntent.getService(this,0,new Intent(this,Engine.class).setAction(s),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
 Notification notice(String msg,boolean ongoing){
 Notification.Builder n=new Notification.Builder(this,ongoing?"run":"asks").setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("YafGpt Studio").setContentText(msg).setStyle(new Notification.BigTextStyle().bigText(msg)).setVisibility(Notification.VISIBILITY_SECRET).setOngoing(ongoing).setAutoCancel(!ongoing).setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,Desk.class),PendingIntent.FLAG_IMMUTABLE));
 if(ongoing||!question.isEmpty())n.addAction(new Notification.Action.Builder(null,"Стоп",action("stop")).build());
 return n.build();
 }
 public synchronized int onStartCommand(Intent i,int flags,int id){
 if(i==null||"stop".equals(i.getAction())){shutdown();return START_NOT_STICKY;}
 if(off){ack(i,0);return START_NOT_STICKY;}
 lastStart=id;
 if(idleStop!=null)handler.removeCallbacks(idleStop);
 accepting++;
 intake.execute(()->{
    synchronized(Engine.this){
        accepting--;
        if(off||live!=Engine.this){ack(i,0);return;}
        try{dispatch(i,id);}
        catch(RuntimeException ex){
            ack(i,0);message("Не удалось поставить задачу в очередь.");record("Не удалось поставить задачу в очередь • "+ex.getClass().getSimpleName());
            if(!busy&&poll==null&&accepting==0)stopSelfResult(id);
        }
    }
 });
 return START_NOT_STICKY;
 }
 void ack(Intent i,int result){
    ResultReceiver receipt=i.getParcelableExtra("receipt");
    if(receipt!=null)receipt.send(result,null);
 }
 void dispatch(Intent i,int id){
 String s=i.getStringExtra("task");
 String thread=i.getStringExtra("thread");
 if(thread==null||!thread.matches("[a-f0-9-]{36}"))thread="";
 if("telegram".equals(i.getAction())){
 if(poll==null){connection=UUID.randomUUID().toString();pair=Cloud.random().substring(0,18);TelegramSession link=new TelegramSession(pair,SystemClock.elapsedRealtime());poll=new Thread(()->polling(link));poll.start();}
 }else if("resume".equals(i.getAction())){
    if(!store.resume(i.getLongExtra("id",-1),prefs))record("Возобновление недоступно. Проверь проект и статус.");
    pump();
 }else if("workspace".equals(i.getAction())){
    String key=i.getStringExtra("work");
    TaskSpace.validate(key);
    if(!prefs.getString("project","Studio").equals(i.getStringExtra("project"))||
       !prefs.contains("oauth")||prefs.getInt("policy",1)!=2||s==null||s.trim().isEmpty()||
       s.length()>32000||s.trim().startsWith("/")||s.trim().startsWith("#")){
        message("Изменились условия запуска. Проверь проект, режим доступа и вход.");
    }else{
        long task=store.add(s,"",prefs,key,thread);
        grants.put(task,SystemClock.elapsedRealtime()+TaskSpace.TTL);
        message("В очереди • автономная задача #"+task);
        pump();
    }
 }else if(s!=null)ack(i,start(s,false,thread)?1:0);
 if(restored){restored=false;pump();}
 if(!busy&&poll==null&&accepting==0)stopSelfResult(id);
 }
 synchronized void shutdown(){off=true;if(store!=null)store.recover();handler.removeCallbacksAndMessages(null);nm.cancel(13);if(active!=null)active.interrupt();if(poll!=null)poll.interrupt();Cloud.bot="";pair="";stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
 public void onTimeout(int id,int type){shutdown();}
 public void onDestroy(){off=true;intake.shutdown();if(active!=null)active.interrupt();if(poll!=null)poll.interrupt();if(live==this){live=null;busy=false;question="";pair="";Cloud.bot="";if(off&&permission)nm.cancel(13);permission=false;draft="";stage="Готов к работе";}super.onDestroy();}
 void guard()throws InterruptedException{
    if(off||Thread.currentThread().isInterrupted()||live!=this)throw new InterruptedException();
    TaskStore.Job j=job;
    if(j!=null&&j.budget!=null&&(!j.model.equals(selected(prefs))||
        !j.project.equals(prefs.getString("project","Studio"))||!j.scope.equals(prefs.getString("tree",""))||
        !j.budget.valid(TaskStore.permit(prefs),System.currentTimeMillis(),SystemClock.elapsedRealtime())))
        throw new InterruptedException("Agent grant expired");
 }
 volatile String steps="";
 void record(String s){if(!off&&live==this){log(s);TaskStore.Job current=job;
 if(current!=null&&Thread.currentThread()==active){
    if(s.startsWith("Сводка • ")||s.startsWith("Инструмент • ")||s.startsWith("План • ")||s.startsWith("QuickJS • ")||s.startsWith("Шаг ")){
        String next=steps+s.substring(0,Math.min(s.length(),1200))+"\n";
        steps=next.substring(Math.max(0,next.length()-10000));
    }
    store.event(current.id,s.substring(0,Math.min(s.length(),8000)));
 }}}
 void state(String s){if(off||live!=this)return;stage=s;nm.notify(12,notice(s,true));}
 String waitFor(String text,boolean consent,String raw)throws Exception{
 guard();synchronized(this){response.clear();approval++;draft=raw;permission=consent;question=text;}
 store.status(job.id,"WAITING","");
 state("Ожидаю ответ");nm.notify(13,notice(text,false));
 String a=response.poll(10,TimeUnit.MINUTES);guard();question="";nm.cancel(13);store.status(job.id,"RUNNING","");
 if(a==null||a.equals("deny"))throw new Cloud.Issue("Действие отменено или истекло время.");
 return a;
 }
 volatile boolean requestOpen; boolean remote;
 volatile String currentPlan="",checklistStatus="";
 volatile long steeringId;
 String modelOutcome,modelTurn;
 AgentOrchestrator.Provider provider(){return (m,h,t)->Cloud.turn(prefs,m,h,t);}
 synchronized boolean steer(long id,String message){
    return id>0&&steeringId==id&&!off&&live==this&&store.steer(id,message);
 }
 final Map<Long,Long> grants=new HashMap<>();
 long deadline;
 void checkTaskGrant()throws Exception{
    broker.scope();
    if(job.work.isEmpty()||!TaskSpace.validGrant(SystemClock.elapsedRealtime(),deadline,remote,prefs.getInt("policy",1)))
        throw new InterruptedException("Grant expired");
 }
 void activateTask()throws Exception{
    if(remote||prefs.getInt("policy",1)!=2||!prefs.contains("oauth"))
        throw new Cloud.Issue("Требуется расширенный доступ и вход в ChatGPT.");
    Long first;
    synchronized(this){first=grants.remove(job.id);}
    deadline=first==null?0:first;
    if(deadline<=SystemClock.elapsedRealtime()){
        if(!"once".equals(waitFor("Продолжить автономную задачу #"+job.id+"?\n"+job.request+
            "\nДо 30 минут. Разрешить работу с копиями, запуск QuickJS и MicroPython и передачу истории и результатов OpenAI?",true,"#once")))
            throw new InterruptedException();
        deadline=SystemClock.elapsedRealtime()+TaskSpace.TTL;
    }
    checkTaskGrant();
    record("Доступ задачи #"+job.id+" • отдельная область, QuickJS и MicroPython, обмен с OpenAI");
 }
 okhttp3.OkHttpClient webClient(){return Transfers.client;}
 String process(String s)throws Exception{
 if(s.equals("#diagnostic")&&!remote&&job.work.isEmpty()){
    if(!prefs.contains("oauth"))throw new Cloud.Issue("Сначала выполни вход через ChatGPT.");
    java.security.SecureRandom rng=new java.security.SecureRandom();
    int[] turn={0};
    long started=SystemClock.elapsedRealtime();
    AgentDiagnostic test=new AgentDiagnostic(job.model,(model,history,schema)->{
        guard();
        state(++turn[0]==1?"Проверяю вызов инструмента GPT":"Проверяю ответ GPT на результат");
        return Cloud.infer(prefs,model,history,schema,AgentDiagnostic.RULES);
    },this::guard,100+rng.nextInt(900),100+rng.nextInt(900));
    try{return test.verify()+"\nВремя • "+(SystemClock.elapsedRealtime()-started)+" мс";}
    catch(AgentOrchestrator.Failure ex){
        throw new Cloud.Issue("Проверка GPT • ход "+turn[0]+" из 2 • "+ex.getMessage());
    }
 }

 if(s.equals("#login")&&!remote){state("Вход в ChatGPT");Cloud.login(this);return "Вход подтверждён.";}
 broker.scope();
 boolean scoped=!job.work.isEmpty();
 if(scoped)activateTask();
 String raw=s.trim();
 if(!raw.startsWith("/")&&!prefs.contains("oauth")&&job.checkpoint==null)raw=Navigation.route(s);
 ToolRegistry tools=new ToolRegistry(this);
 if(!raw.startsWith("/")){
    if(remote)broker.approve("Отправить задачу из Telegram в OpenAI?",s,false,true);
    if(!remote)steeringId=job.id;
    AgentOrchestrator.Provider backend=provider();
    try{
    String answer=new AgentOrchestrator(job.model,job.checkpoint,(m,h,t)->{
        if(scoped)checkTaskGrant();
        AgentBudget budget=job.budget;
        if(budget!=null){
            guard();
            if(!store.reserve(job))throw new Cloud.Issue("Лимит ходов автономной задачи. Продолжи вручную.");
            state("Агент • запрос "+budget.used+" из "+AgentBudget.REQUESTS);
        }
        JSONArray response=backend.turn(m,h,t);
        if(budget!=null)store.disarm(job.id);
        if(scoped)checkTaskGrant();
        return response;
    }){
        boolean privateTask(){return scoped;}
        int retryBudget(){return remote?0:job.budget!=null?AgentBudget.RETRIES:3;}
        void retryDelay(int attempt)throws InterruptedException{
            if(job.budget==null){super.retryDelay(attempt);return;}
            long delay=AgentBudget.delay(attempt);
            state("Жду связь • повтор через "+((delay+999)/1000)+" с");
            Thread.sleep(delay);
        }
        int turnLimit(){return scoped?TaskSpace.TURNS:job.budget!=null?AgentBudget.REQUESTS:super.turnLimit();}
        void remember(JSONObject summary){if(!remote&&!job.thread.isEmpty())modelTurn=summary.toString();}
        void outcome(String status){modelOutcome=status;}
        void learn(JSONArray history,String status){ProjectMemory.update(Engine.this,tools.w,history,status);}
        boolean updateGoal(JSONArray history,boolean finishing)throws Exception{
            synchronized(Engine.this){
                guard();
                if(!remote&&store.merge(job.id,history))return true;
                if(finishing)steeringId=0;
                return false;
            }
        }
        JSONArray schemas()throws Exception{return tools.schemas();}
        String imageForTurn(){return tools.image;}
        void clearImage(){tools.image=null;}
        String receiptId(){return receipt;}
        void selectOutput(String id,String producer){
            tools.output=new ArtifactLedger(getNoBackupFilesDir(),job.id).load(id,producer);
        }
        String projectDigest(String target)throws InterruptedException{
            if(remote||scoped||job.budget==null&&!target.startsWith("run "))return null;
            guard();
            try{return AgentChecklist.fingerprint(tools.w,target);}
            catch(java.io.IOException invalid){guard();return null;}
        }
        Delivery.Digest testDigest(){return remote||scoped?null:path->projectDigest("run "+path);}
        boolean verifyReceipt(String id,String name)throws InterruptedException{
            if(name.equals("calendar_add"))return CalendarAccess.verify(Engine.this,id);
            if(name.matches("apk_style|apk_theme|apk_rebuild")){
                guard();
                try{BuildShelf.verified(Engine.this,tools.w,id);return true;}
                catch(InterruptedException stopped){throw stopped;}
                catch(Exception invalid){guard();return false;}
            }
            return new ArtifactLedger(getNoBackupFilesDir(),job.id).verify(id,name,
                source->getContentResolver().openInputStream(android.net.Uri.parse(source)),this::guard);
        }
        String invoke(String name,JSONObject args)throws Exception{
            receipt=name.matches(BridgeHistory.OUTPUTS)?"":null;
            try{return tools.invoke(name,args);}
            finally{if(!off&&live==Engine.this&&name.matches("movie|cut_movie|slideshow|join|mute"))foreground(false);}
        }
        void guard()throws InterruptedException{Engine.this.guard();}
        void record(String msg){Engine.this.record(msg);}
        void update(String text){if(!remote)store.note(job.id,text);}
        void plan(String text){currentPlan=text;message("План\n"+text);}
        void state(String msg){Engine.this.state(msg);}
        void save(String data){
            synchronized(Engine.this){
                if(off||live!=Engine.this)return;
                if(job.budget!=null)store.savedBatch(job.id,data);
                else store.checkpoint(job.id,data);
            }
        }
        void progress(String text){checklistStatus=text;}
        boolean trackProgress(){return job.budget!=null;}
        boolean share(String name,String value)throws Exception{
            // The observation is saved locally first. The next provider turn checks consent again.
            if(scoped)return TaskSpace.allows(name);
            if(name.equals("view_image"))return tools.image!=null;
            broker.scope();
            boolean projectOnly=(job.budget!=null&&name.equals("milestones"))||tools.projectObservation&&name.matches("fs_list|fs_run|yaf")||job.scope.isEmpty()&&name.matches("list|find|note|unpack|archive_info");
            if(name.matches("app_files|app_import|app_export")&&tools.automaticFolder!=null&&new JSONObject(value).optBoolean("ok")){
                tools.automaticFolder.check(Engine.this,name.equals("app_export"),true);
                return true;
            }
            if(name.matches("calendar_busy|calendar_add")&&!remote&&prefs.getInt("policy",1)==2&&
                prefs.getBoolean("allow/projectContext",false)&&new JSONObject(value).optBoolean("ok")&&
                tools.calendarPin.equals(prefs.getString(CalendarAccess.key(job.project),""))&&!tools.calendarPin.isEmpty()
                &&checkSelfPermission(CalendarAccess.READ)==0)return true;
            if(name.matches("player|playback")){
                JSONObject response=new JSONObject(value);
                if(response.optBoolean("ok")&&PlayerAccess.mayShare(Engine.this,
                        new JSONObject(response.getString("result")).getString("package")))return true;
            }
            if(tools.inputPath!=null&&new JSONObject(value).optBoolean("ok")&&broker.input(name,tools.inputPath))return true;
            if(name.equals("provider_export")&&tools.approvedOutput&&AutoPolicy.folder(prefs.getInt("policy",1),remote,job.scope,prefs.getString("allow/outputTree","")))return true;
            if(AutoPolicy.appInfo(prefs.getInt("policy",1),remote,prefs.getBoolean("allow/projectContext",false),prefs.getBoolean("allow/appInfo",false),name))return true;
            if(AutoPolicy.share(prefs.getInt("policy",1),remote,prefs.getBoolean("allow/projectContext",false),projectOnly?"tree":name))return true;
            try{broker.approve("Передать OpenAI результат "+name+"?",value,false,true);return true;}
            catch(Cloud.Issue denied){return false;}
        }
    }.run(s);
    if(scoped&&!tools.w.files().isEmpty()){
        checkTaskGrant();
        store.begin(job.id,"Архив копий");
        ExportStore.Result<String> zip=TaskSpace.archive(getFilesDir(),job.project,tools.w,this::guard);
        android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".exports",zip.local);
        Artifacts.remember(this,uri,"application/zip");
        String label="Локальный ZIP • "+zip.local.getName()+" • "+zip.size+" Б";
        record(label);
        answer=label+"\n"+answer;
    }
    return answer;
    }finally{steeringId=0;}
 }
 if(raw.startsWith("/plan\n"))return executePlan(raw);
 String[] words=raw.split("\\s+",2);
 String op=words[0],arg=words.length==1?"":words[1];
 if(op.matches("/(status|help)"))Protocol.parse(raw);
 if(op.equals("/help"))return "/app_folders • /app_files ID, запрос и смещение с отдельных строк • /text_handlers • /theme_info путь • /theme_copy путь и JSON со следующей строки • /pin_shortcut пакет, название и #RRGGBB с отдельных строк • /apk_palette приложение • /apk_theme приложение, SHA-256, JSON цветов • /apk_style приложение, icon или путь PNG, #RRGGBB • /apk_import название или пакет • /apk_manifest путь • /apk_tree путь • /apk_diff оригинал, копия • /apk_plan путь, JSON замен • /apk_patch путь, план, результат • /apk_list путь • /apk_extract путь, ресурс, результат • /apk_customize путь, ресурс, замена, результат (аргументы с новой строки) • /player • /playback пакет и команда с новой строки • /provider_export путь или @last • /fs_send путь и имя с новой строки • /yaf selftest • /yaf help • /compute программа, вход, новый файл (три строки) • /filter путь, фильтры, новый файл (три строки) • /index запрос • /checkpoint файл • /versions файл • /version_diff файл и id с новой строки • /restore_version файл и id с новой строки • /fs_list / • /fs_list /work • /fs_stage путь • /fs_run программа, пути через | и новый файл с новых строк • /web_search запрос • /web_read https://… • /web_get https://… и имя файла на следующей строке • /download https://… • /file_info путь • /apps • /view_result пакет • /inspect имя или пакет • /app_support пакет и MIME с новой строки • /environment • /import_text путь из папки и новый путь проекта с новой строки • /tree • /grep текст • /read_many файл1|файл2 • /read путь • /write путь и текст с новой строки • /patch путь, фрагмент и замена с новых строк • /analyze пути через | и JS с новой строки • /transform пути, новый файл и JS с новых строк • /diff путь • /undo путь • /py код • /js код • /run файл.js • /unpack архив и папка с новой строки • /pack • /avatar YafGpt • /pdf файл • /app_routes имя приложения • /routes пути через | • /photo_filter путь к JPEG или PNG, затем tools/фильтр.py с новой строки • /slideshow пути через |, секунды, аудио или -, заголовок или - с новых строк • /provider_export путь проекта • /cut_movie видео через |, интервалы начало-конец в мс через |, аудио или -, заголовок или - с новых строк • /movie 1–12 имён через |, заголовок и по одной подписи на клип через | с новых строк • /plan (2–6 команд записи с новых строк, $prev — прошлый файл) • /photos 2026-06 • /gallery • /open Часы • /join 1.mp4|2.mp4 (совместимые AVC без звука) • /status • /list • /find текст • /note текст • /copy имя • /jpg фото.png • /mute клип.mp4 • /zip имя1|имя2";
 if(op.equals("/status"))return tools.invoke("environment",new JSONObject());
 String name=op.substring(1);
 String result=tools.invoke(name,tools.parse(name,arg));
 if(name.equals("apk_style")||name.equals("apk_theme")){
    JSONObject change=new JSONObject(result);
    return "Изменено в копии • "+change.getJSONArray("edits").length()+"\n"+change.getString("report")+
        "\nПроекты → Сборки приложений"+
        "\nУстановленное приложение оставлено без изменений.";
 }
 return result;
 }
 String executePlan(String raw)throws Exception{
    Plan plan=new Plan(raw);
    if(prefs.getInt("policy",1)==0)throw new Cloud.Issue("Запись запрещена.");
    Files files=new Files(this);
    PlanProgress saved=job.checkpoint==null?null:PlanProgress.decode(job.checkpoint,plan);
    int completed=saved==null?0:saved.done;
    String message=(remote?"Telegram • ":"")+"Готово шагов "+completed+" из "+plan.steps.size()+
        ". "+(completed==plan.steps.size()?"Проверить последний файл?":"Выполнить с шага "+(completed+1)+"?")+
        " $prev означает предыдущий результат. Готовые файлы сохранятся при остановке.\n"+raw;
    if((remote||prefs.getInt("policy",1)!=2)&&!"once".equals(waitFor(message,true,"#once")))throw new Cloud.Issue("План отменён.");
    broker.scope();
    if(saved!=null)files.restore(saved);
    if(plan.video)foreground(true);
    PlanProgress result=PlanProgress.execute(plan,saved,new PlanProgress.Executor(){
        public void begin(int index)throws Exception{
            broker.scope();
            state("Шаг "+index+"/"+plan.steps.size()+" • "+plan.steps.get(index-1)[0]);
            store.begin(job.id,"plan "+index);
        }
        public PlanProgress perform(int index,String[] step)throws Exception{
            guard();
            String value=files.run(step[0],step[1]);
            record(index+" • "+value);
            return new PlanProgress(index,files.previous.toString(),files.previousName,files.previousHash);
        }
        public void save(String data){store.checkpoint(job.id,data);}
    });
    return "План завершён • "+result.name;
 }
 synchronized boolean start(String s,boolean tg){return start(s,tg,"");}
 synchronized boolean start(String s,boolean tg,String thread){
    if(off||s.length()>150000||s.isEmpty())return false;
    // A signed-in chat must retain the whole request, including constraints and follow-ups.
    if(!tg)s=Navigation.chatInput(s,prefs.contains("oauth"));
    long id=store.add(s,tg?connection:"",prefs,"",thread);
    log("В очереди • #"+id);
    pump();
    return true;
 }
 synchronized boolean pump(){
    if(off||active!=null||live!=this)return false;
    while((job=store.next())!=null){
        if(!job.remote()||job.source.equals(connection)&&owner!=0)break;
        store.status(job.id,"PAUSED","Telegram отключён");
    }
    if(job==null||!session.begin())return false;
    if(idleStop!=null)handler.removeCallbacks(idleStop);
    busy=true;foreground(false);remote=job.remote();broker=new CapabilityBroker(this);
    nm.cancel(13);
    active=new Thread(this::perform,"studio-"+job.id);
    active.start();
    return true;
 }
 void perform(){
    TaskStore.Job j=job;
    String result,status="COMPLETED";
    steps="";currentPlan="";checklistStatus="";modelOutcome=null;modelTurn=null;
    try{
        guard();
        if(j.budget!=null)record("Автономный режим • запросов уже использовано "+j.budget.used+" • восстановлений "+j.budget.restarts);
        message((remote?"Telegram":"Вы")+"   ·   #"+j.id+"\n"+j.request.substring(0,Math.min(500,j.request.length())));
        record("#"+j.id+(remote?" Telegram › ":" › ")+j.request.substring(0,Math.min(500,j.request.length())));
        result=process(j.request);
        guard();
        if(modelOutcome!=null)status=modelOutcome;
        else if(j.request.startsWith("/yaf ")&&new JSONObject(result).optInt("exitCode",1)!=0)status="FAILED";
        else if(result.startsWith("exit ")&&!result.startsWith("exit 0 "))status="FAILED";
    }catch(AgentOrchestrator.Failure ex){
        result=ex.getMessage();status=result.contains("429")||result.contains("Лимит ходов")||result.startsWith("Лимит модели")?"LIMIT":"FAILED";
    }catch(InterruptedException ex){result=j.budget!=null?"Автономная работа остановлена. Проверь доступ и время в журнале.":(!j.work.isEmpty()&&deadline<=SystemClock.elapsedRealtime())?"Истёк доступ. Продолжи задачу из истории.":"Остановлено";status="PAUSED";}
    catch(ResponsesStream.InterruptedStream ex){
        result="Поток модели оборвался до завершения. Продолжи задачу из истории.";status="PAUSED";
    }catch(java.net.SocketTimeoutException|java.net.UnknownHostException|java.net.SocketException|java.io.EOFException ex){
        result="Нет связи. Продолжи задачу из истории.";status="NETWORK";
    }catch(IllegalArgumentException ex){result="Проверь параметры через /help.";status="FAILED";}
    catch(Exception ex){result="Ошибка • "+ex.getClass().getSimpleName();status="FAILED";}
    if(off||live!=this)return;
    message("Studio   ·   #"+j.id+"\n"+result.substring(0,Math.min(16000,result.length())));
    record(result.substring(0,Math.min(16000,result.length())));
    if(remote)try{
        broker.approve("Отправить результат в Telegram?",result.substring(0,Math.min(1900,result.length())),false,true);
        send(result);
    }catch(Exception ex){record("Не доставлено в Telegram.");}
    synchronized(this){
        if(off||live!=this)return;
        question="";draft="";permission=false;
        store.complete(j.id,status,result.substring(0,Math.min(16000,result.length())),modelTurn);
        if(status.equals("NETWORK")&&!remote)ResumeWorker.schedule(this,j.id);
        state("Готов к работе");
        nm.notify(13,notice("#"+j.id+" • "+status,false));
        finishTask();
    }
 }
 JSONObject telegram(String method,JSONObject obj)throws Exception{
 guard();return Cloud.json("https://api.telegram.org/bot"+Cloud.bot+"/"+method,obj.toString(),null,false);
 }
 void send(String msg)throws Exception{telegram("sendMessage",new JSONObject().put("chat_id",owner).put("text",msg.substring(0,Math.min(1900,msg.length()))).put("link_preview_options",new JSONObject().put("is_disabled",true)));}
 void polling(TelegramSession link){
 try{
 JSONObject me=telegram("getMe",new JSONObject()).getJSONObject("result");
 record("Telegram • @"+me.getString("username")+" • отправь код из панели подключения");
 while(!off){
 if(link.expired(SystemClock.elapsedRealtime()))throw new Cloud.Issue("Код истёк. Подключи Telegram заново.");
 JSONArray list=telegram("getUpdates",new JSONObject().put("offset",link.offset()).put("timeout",20).put("allowed_updates",new JSONArray().put("message"))).getJSONArray("result");
 boolean throttled=false;
 for(int i=0;i<list.length();i++){
    guard();
    JSONObject update=list.getJSONObject(i);
    switch(link.receive(update,SystemClock.elapsedRealtime())){
        case EXPIRED:throw new Cloud.Issue("Код истёк. Подключи Telegram заново.");
        case PAIRED:owner=link.owner();pair="";send("Подключено • /help");break;
        case COMMAND:
            if(!start(update.getJSONObject("message").getString("text").trim(),true))send("Задача не принята.");
            break;
        case THROTTLED:throttled=true;break;
        case IGNORE:break;
    }
 }
 if(throttled)send("Часть команд не принята. Интервал между командами — 1,5 секунды.");
 }
 }catch(Exception ex){record(ex instanceof Cloud.Issue?ex.getMessage():"Сеанс Telegram остановлен. Проверь токен, сеть и другие запущенные копии бота.");}
 finally{if(!off&&live==this){pair="";Cloud.bot="";if(busy&&remote)shutdown();else{owner=0;poll=null;if(!busy)stopSelf();}}}
 }
}
