package local.yaf.studio;
import android.app.*;
import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
public class Engine extends Service {
 static volatile Engine live;
 static volatile String question="",draft="",stage="Готов к работе",pair="";
 static volatile boolean permission=false,busy=false;
 static final String[] models={"gpt-6.1-terra","gpt-6.2-sol","gpt-6.3-astra"};
 static StringBuilder journal=new StringBuilder();
 static synchronized String history(){return journal.toString();}
 static synchronized void log(String t){journal.append(t).append("\n\n");if(journal.length()>18000)journal.delete(0,journal.length()-16000);}
 SharedPreferences prefs;volatile Thread active,poll;
 volatile boolean off;volatile long owner;long offset;
 final BlockingQueue<String> response=new LinkedBlockingQueue<>();
 NotificationManager nm;
 final Session session=new Session();
 final Handler handler=new Handler(Looper.getMainLooper());
 Runnable idleStop;
 long expires, nextMessage;
 int lastStart;
 synchronized void finishTask(){
    active=null;
    busy=false;
    long ticket=session.finish();
    idleStop=()->{
        synchronized(Engine.this){
            if(!off && live==this && poll==null && session.idle(ticket)) stopSelfResult(lastStart);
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
 public void onCreate(){
 super.onCreate();live=this;prefs=getSharedPreferences("studio",0);nm=getSystemService(NotificationManager.class);
 nm.createNotificationChannel(new NotificationChannel("run","Фоновая работа",2));
 nm.createNotificationChannel(new NotificationChannel("asks","Вопросы и завершение",4));
 }
 PendingIntent action(String s){return PendingIntent.getService(this,0,new Intent(this,Engine.class).setAction(s),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
 Notification notice(String msg,boolean ongoing){
 Notification.Builder n=new Notification.Builder(this,ongoing?"run":"asks").setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("YafGpt Studio").setContentText(msg).setStyle(new Notification.BigTextStyle().bigText(msg)).setVisibility(Notification.VISIBILITY_SECRET).setOngoing(ongoing).setAutoCancel(!ongoing).setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,Desk.class),PendingIntent.FLAG_IMMUTABLE));
 if(ongoing||!question.isEmpty())n.addAction(new Notification.Action.Builder(null,"Стоп",action("stop")).build());
 return n.build();
 }
 public synchronized int onStartCommand(Intent i,int flags,int id){
 if(i==null||"stop".equals(i.getAction())){shutdown();return START_NOT_STICKY;}
 lastStart=id;if(!busy)foreground(false);
 String s=i.getStringExtra("task");
 if("telegram".equals(i.getAction())){
 if(poll==null){expires=SystemClock.elapsedRealtime()+300000;pair=Cloud.random().substring(0,18);poll=new Thread(this::polling);poll.start();}
 }else if(s!=null)start(s,false);
 return START_NOT_STICKY;
 }
 synchronized void shutdown(){off=true;handler.removeCallbacksAndMessages(null);nm.cancel(13);if(active!=null)active.interrupt();if(poll!=null)poll.interrupt();Cloud.bot="";pair="";stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
 public void onTimeout(int id,int type){shutdown();}
 public void onDestroy(){off=true;if(active!=null)active.interrupt();if(poll!=null)poll.interrupt();if(live==this){live=null;busy=false;question="";pair="";Cloud.bot="";if(off&&permission)nm.cancel(13);permission=false;draft="";stage="Готов к работе";}super.onDestroy();}
 void guard()throws InterruptedException{if(off||Thread.currentThread().isInterrupted()||live!=this)throw new InterruptedException();}
 void record(String s){if(!off&&live==this)log(s);}
 void state(String s){if(off||live!=this)return;stage=s;nm.notify(12,notice(s,true));}
 String waitFor(String text,boolean consent,String raw)throws Exception{
 guard();response.clear();draft=raw;permission=consent;question=text;
 state("Ожидаю ответ");nm.notify(13,notice(text,false));
 String a=response.poll(10,TimeUnit.MINUTES);guard();question="";nm.cancel(13);
 if(a==null||a.equals("deny"))throw new Cloud.Issue("Действие отменено или истекло время.");
 return a;
 }
 volatile boolean requestOpen; boolean remote;
 String process(String s)throws Exception{
 if(s.equals("#login")&&!remote){state("Вход в ChatGPT");Cloud.login(this);return "Вход подтверждён.";}
 String raw=Navigation.route(s);
 if(!raw.startsWith("/")){
 for(int j=0;j<4;j++){
 guard();String model=models[prefs.getInt("model",0)];state("Запрос к "+model);record("Модель • "+model);
 String a=Cloud.ask(raw,model);guard();
 if(a.startsWith("ASK ")){String answer=waitFor(a.substring(4),false,raw);raw+="\nУточнение: "+answer;continue;}
 if(!a.startsWith("/"))return a;
 raw=a;break;
 }}
 if(!raw.startsWith("/"))throw new Cloud.Issue("Нужно больше информации. Уточни задачу.");
 if(raw.startsWith("/open ")||raw.startsWith("/screen ")){
 boolean manual=raw.startsWith("/screen ");
 if(manual)return "Управление экраном недоступно.";
 String task=raw.substring(raw.indexOf(' ')+1).trim();
 if(!Navigation.valid(task)||(!manual&&task.contains("|")))return "Проверь имя приложения и шаги.";
 requestOpen=true;
 try{
 String decision=waitFor("Открыть на экране телефона? "+task,true,task);
 if(decision.equals("missing"))return "Не удалось открыть приложение.";
 if(!decision.equals("launched"))return "Запуск отменён.";
 return "Запрос передан Android. Проверь открывшееся окно.";
 }finally{requestOpen=false;}
 }
 if(raw.startsWith("/plan\n"))return executePlan(raw);
 String[] parsed=Protocol.parse(raw);String op=parsed[0],arg=parsed[1];
 if(op.equals("/help"))return "/plan (2–6 команд записи с новых строк, $prev — прошлый файл) • /photos 2026-06 • /gallery • /open Часы • /join 1.mp4|2.mp4 (совместимые AVC без звука) • /status • /list • /find текст • /note текст • /copy имя • /jpg фото.png • /mute клип.mp4 • /zip имя1|имя2";
 if(op.equals("/status"))return "Android "+Build.VERSION.RELEASE+" • "+(prefs.contains("tree")?"папка выбрана":"папка не выбрана");
 if(op.equals("/photos")){
    if(remote || !Navigation.route(s).equals(raw))return "Поиск фото запускается вручную в Studio.";
    return Photos.find(this,arg);
 }
 int mode=prefs.getInt("policy",1);
 if(mode==0&&Protocol.write(op))throw new Cloud.Issue("Создание файлов запрещено режимом чтения.");
 String key="allow"+op;
 record("План • "+raw);
 if(remote||!Protocol.allow(mode,op,prefs.getBoolean(key,false))){
 String answer=waitFor((remote?"Telegram • результат вернётся в чат. ":"")+"Разрешить "+raw+"?",true,raw);
 if(answer.equals("always")&&!remote)prefs.edit().putBoolean(key,true).apply();
 else if(!answer.equals("once"))throw new Cloud.Issue("План отменён.");
 }
 guard();if(op.matches("/(mute|join)"))foreground(true);state("Выполняю "+op);return new Files(this).run(op,arg);
 }
 String executePlan(String raw)throws Exception{
    Plan plan=new Plan(raw);
    if(prefs.getInt("policy",1)==0)throw new Cloud.Issue("Запись запрещена.");
    Files files=new Files(this);
    String message=(remote?"Telegram • итог вернётся в чат. ":"")+
        "Выполнить все шаги в выбранной папке? $prev означает предыдущий результат. Готовые файлы сохранятся при остановке.\n"+raw;
    if(!"once".equals(waitFor(message,true,raw)))throw new Cloud.Issue("План отменён.");
    guard();
    if(plan.video)foreground(true);
    int index=0;
    String result="";
    for(String[] step:plan.steps){
        guard();
        state("Шаг "+(++index)+"/"+plan.steps.size()+" • "+step[0]);
        result=files.run(step[0],step[1]);
        record(index+" • "+result);
    }
    return "План завершён • "+result;
 }
 synchronized boolean start(String s,boolean tg){
 if(off||busy||!session.begin())return false;
 if(idleStop!=null)handler.removeCallbacks(idleStop);
 busy=true;remote=tg;nm.cancel(13);
 active=new Thread(()->{
 String result;
 try{guard();record((tg?"Telegram › ":"› ")+(s.equals("#login")?"Вход":s));result=process(s);guard();}
 catch(Cloud.Issue ex){result=ex.getMessage();}
 catch(InterruptedException ex){result="Остановлено";}
 catch(IllegalArgumentException ex){result="Проверь команду через /help. Команды оболочки не выполняются.";}
 catch(Throwable ex){result="Ошибка • "+ex.getClass().getSimpleName()+". Проверь сеть и разрешения.";}
 if(live!=this||off)return;
 record(result);question="";draft="";permission=false;
 if(tg)try{send(result);}catch(Exception ex){record("Не доставлено в Telegram.");}
 if(off||live!=this)return;
 state("Готов к работе");nm.notify(13,notice("Задача завершена. Открыть журнал",false));
 finishTask();
 });active.start();return true;
 }
 JSONObject telegram(String method,JSONObject obj)throws Exception{
 guard();return Cloud.json("https://api.telegram.org/bot"+Cloud.bot+"/"+method,obj.toString(),null,false);
 }
 void send(String msg)throws Exception{telegram("sendMessage",new JSONObject().put("chat_id",owner).put("text",msg.substring(0,Math.min(1900,msg.length()))).put("link_preview_options",new JSONObject().put("is_disabled",true)));}
 void polling(){
 try{
 JSONObject me=telegram("getMe",new JSONObject()).getJSONObject("result");
 record("Telegram • @"+me.getString("username")+" • отправь код из панели подключения");
 while(!off){
 JSONArray list=telegram("getUpdates",new JSONObject().put("offset",offset).put("timeout",20).put("allowed_updates",new JSONArray().put("message"))).getJSONArray("result");
 for(int i=0;i<list.length();i++){
 JSONObject u=list.getJSONObject(i);if(u.getLong("update_id")<offset)continue;offset=u.getLong("update_id")+1;
 JSONObject m=u.optJSONObject("message");if(m==null||!m.has("text")||!m.has("from"))continue;
 long uid=m.getJSONObject("from").getLong("id");JSONObject chat=m.getJSONObject("chat");if(uid<=0||uid!=chat.getLong("id")||!"private".equals(chat.getString("type")))continue;
 String t=m.getString("text").trim();
 if(owner==0){if(SystemClock.elapsedRealtime()>expires)throw new Cloud.Issue("Код истёк. Подключи Telegram заново.");if(t.equals("/start "+pair)&&!pair.isEmpty()){owner=uid;pair="";send("Подключено • /help");}continue;}
 if(uid!=owner||t.isEmpty()||t.startsWith("#")||t.startsWith("/start"))continue;
 if(SystemClock.elapsedRealtime()<nextMessage)continue;nextMessage=SystemClock.elapsedRealtime()+1500;
 if(!start(t,true))send("Занят. Повтори после завершения.");
 }}
 }catch(Exception ex){record(ex instanceof Cloud.Issue?ex.getMessage():"Сеанс Telegram остановлен. Проверь токен, сеть и другие запущенные копии бота.");}
 finally{if(!off&&live==this){pair="";Cloud.bot="";if(busy&&remote)shutdown();else{owner=0;poll=null;if(!busy)stopSelf();}}}
 }
}
