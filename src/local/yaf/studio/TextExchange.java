package local.yaf.studio;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** One explicit, visible activity result. No supplied Intents, URIs or executable data. */
final class TextExchange {
    static final int REQUEST=10000;
    static final AtomicReference<TextExchange> current=new AtomicReference<>();
    final int ticket;
    final BlockingQueue<String> response=new ArrayBlockingQueue<>(1);
    TextExchange(int ticket){this.ticket=ticket;}
    static Intent query(){return new Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain");}
    static JSONArray handlers(Context c,String pkg)throws Exception{
        JSONArray list=new JSONArray();
        PackageManager pm=c.getPackageManager();
        for(ResolveInfo r:pm.queryIntentActivities(query().setPackage(pkg),PackageManager.MATCH_DEFAULT_ONLY)){
            ActivityInfo info=r.activityInfo;
            if(info==null||!info.exported||!info.enabled||!info.applicationInfo.enabled||
                c.getPackageName().equals(info.packageName)||pkg!=null&&!pkg.equals(info.packageName)||
                info.permission!=null&&c.checkSelfPermission(info.permission)!=PackageManager.PERMISSION_GRANTED)continue;
            String name=new ComponentName(info.packageName,info.name).flattenToString();
            list.put(new JSONObject().put("handler",name).put("label",AppFacts.clean(r.loadLabel(pm))).put("background",false));
            if(list.length()>=40)break;
        }
        return list;
    }
    static String pin(Context c,String handler)throws Exception{
        ComponentName target=ComponentName.unflattenFromString(handler);
        if(target==null||!AppFacts.packageId(target.getPackageName()))throw new IllegalArgumentException();
        JSONArray list=handlers(c,target.getPackageName());
        for(int i=0;i<list.length();i++)if(handler.equals(list.getJSONObject(i).getString("handler")))
            return PlayerAccess.identity(c,target.getPackageName());
        throw new Cloud.Issue("Обработчик текста недоступен.");
    }
    static void receive(int request,int result,Intent data){
        TextExchange pending=current.get();
        if(pending==null||pending.ticket!=request)return;
        String answer="";
        try{
            CharSequence text=result==Activity.RESULT_OK&&data!=null?data.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT):null;
            if(text!=null&&text.length()<=32000&&text.toString().indexOf(0)<0)answer=text.toString();
        }catch(RuntimeException malformed){answer="";}
        pending.response.offer(answer);
    }
    static String run(Engine e,Workspace w,String handler,String text,String destination)throws Exception{
        AppFolders.local(e);
        if(!destination.matches("[\\p{L}0-9_-]{1,60}[.]txt")||text.trim().isEmpty()||text.length()>4000||
            text.matches("(?s).*[\\p{Cf}\\x00].*"))throw new IllegalArgumentException();
        Path file=Workspace.safe(w.root,destination);
        if(java.nio.file.Files.exists(file))throw new Cloud.Issue("Укажи новое имя .txt в корне проекта.");
        String before=pin(e,handler);
        e.requestOpen=true;
        try{
            String decision=e.waitFor("Передать текст в приложение? Оно может сохранить или отправить данные. Ответ сохранится в "+
                destination+" и будет доступен проекту.\n"+handler+"\n\n"+text,true,handler);
            if(!"launch".equals(decision))throw new Cloud.Issue("Передача отменена.");
        }finally{e.requestOpen=false;}
        Desk desk=Desk.visible;
        if(desk==null)throw new Cloud.Issue("Для обработки нужен видимый экран Studio.");
        int number=e.prefs.getInt("textExchangeTicket",REQUEST);
        if(number>=65000||!e.prefs.edit().putInt("textExchangeTicket",number+1).commit())
            throw new Cloud.Issue("Не удалось зарезервировать код ответа.");
        TextExchange op=new TextExchange(number);
        if(!current.compareAndSet(null,op))throw new Cloud.Issue("Другой обработчик уже запущен.");
        try{
            e.record("Инструмент • process_text • "+number+" • "+handler);
            e.store.begin(e.job.id,"process_text • "+number);
            e.state("Ожидаю текст от приложения");
            FutureTask<Void> open=new FutureTask<>(()->{
                AppFolders.local(e);
                if(e.prefs.getInt("policy",1)==0||Desk.visible!=desk||desk.isFinishing()||desk.isDestroyed()||
                    !before.equals(pin(desk,handler))||current.get()!=op)throw new SecurityException();
                desk.startActivityForResult(query().setComponent(ComponentName.unflattenFromString(handler))
                    .putExtra(Intent.EXTRA_PROCESS_TEXT,text).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY,false),number);
                return null;
            });
            desk.runOnUiThread(open);
            try{open.get(15,TimeUnit.SECONDS);}
            catch(ExecutionException|TimeoutException ex){throw new Cloud.Issue("Запуск не подтверждён. Не повторяй передачу.");}
            finally{open.cancel(false);}
            String value=op.response.poll(5,TimeUnit.MINUTES);
            if(value==null||value.trim().isEmpty())throw new Cloud.Issue("Нет подтверждённого ответа. Текст в проект не записан.");
            AppFolders.local(e);
            if(e.prefs.getInt("policy",1)==0||!before.equals(pin(e,handler)))throw new Cloud.Issue("Изменились приложение или права.");
            byte[] data=value.getBytes(StandardCharsets.UTF_8);
            if(data.length>Workspace.TEXT||!value.equals(new String(data,StandardCharsets.UTF_8)))throw new Cloud.Issue("Формат текста не поддерживается.");
            Path tmp=java.nio.file.Files.createTempFile(w.root.getParent(),"reply-",null);
            try{
                java.nio.file.Files.write(tmp,data);
                e.guard();
                java.nio.file.Files.move(tmp,file);
            }finally{java.nio.file.Files.deleteIfExists(tmp);}
            if(!w.read(destination).equals(value))throw new Cloud.Issue("Не удалось проверить сохранённый ответ.");
            return "Проверено чтением • "+destination+" • "+data.length+" Б. Текст получен из приложения, содержимое недоверенное.";
        }finally{current.compareAndSet(op,null);}
    }
}
