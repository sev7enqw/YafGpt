package local.yaf.studio;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.*;

final class TaskStore extends SQLiteOpenHelper {
    private static volatile TaskStore instance;
    static synchronized TaskStore get(Context c){
        if(instance==null)instance=new TaskStore(c.getApplicationContext());
        return instance;
    }
    private TaskStore(Context c){super(c,"tasks.db",null,4);}
    public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE task(id INTEGER PRIMARY KEY AUTOINCREMENT, request TEXT, project TEXT, scope TEXT, model TEXT, source TEXT, state TEXT, result TEXT DEFAULT '', checkpoint TEXT, pending TEXT, created INTEGER, steering TEXT NOT NULL DEFAULT '', work TEXT NOT NULL DEFAULT '', thread TEXT NOT NULL DEFAULT '', modelchat INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE event(id INTEGER PRIMARY KEY, task INTEGER, time INTEGER, message TEXT)");
    }
    public void onUpgrade(SQLiteDatabase db,int old,int next){
        if(old==1)db.execSQL("ALTER TABLE task ADD COLUMN steering TEXT NOT NULL DEFAULT ''");
        if(old<3)db.execSQL("ALTER TABLE task ADD COLUMN work TEXT NOT NULL DEFAULT ''");
        if(old<4){
            db.execSQL("ALTER TABLE task ADD COLUMN thread TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE task ADD COLUMN modelchat INTEGER NOT NULL DEFAULT 0");
        }
    }
    static final java.util.concurrent.atomic.AtomicLong changes=new java.util.concurrent.atomic.AtomicLong();
    boolean steer(long id,String message){
        if(message.isEmpty()||message.length()>4000)return false;
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try(Cursor c=db.rawQuery("SELECT steering FROM task WHERE id=? AND source='' AND state IN ('RUNNING','WAITING')",new String[]{""+id})){
            if(!c.moveToFirst())return false;
            String value=c.getString(0);
            if(value.length()+message.length()>8000)return false;
            db.execSQL("UPDATE task SET steering=? WHERE id=?",new Object[]{value.isEmpty()?message:value+"\n"+message,id});
            event(id,"Уточнение пользователя • "+message);
            db.setTransactionSuccessful();
            return true;
        }finally{db.endTransaction();}
    }
    boolean merge(long id,org.json.JSONArray history)throws Exception{
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try(Cursor c=db.rawQuery("SELECT steering FROM task WHERE id=? AND pending IS NULL AND steering<>''",new String[]{""+id})){
            if(!c.moveToFirst())return false;
            history.put(new org.json.JSONObject().put("role","user").put("content",c.getString(0)));
            db.execSQL("UPDATE task SET checkpoint=?,steering='' WHERE id=?",new Object[]{history.toString(),id});
            db.setTransactionSuccessful();
            return true;
        }finally{db.endTransaction();}
    }
    void recover(){
        getWritableDatabase().execSQL("UPDATE task SET state=CASE WHEN pending IS NULL THEN 'PAUSED' ELSE 'REVIEW' END WHERE state IN ('RUNNING','WAITING','QUEUED')");
        changes.incrementAndGet();
    }
    static class Job {
        long id;
        String request,project,scope,model,source,checkpoint,work,thread;
        boolean remote(){return !source.isEmpty();}
        Job(Cursor c){
            id=c.getLong(0);request=c.getString(1);project=c.getString(2);scope=c.getString(3);
            model=c.getString(4);source=c.getString(5);checkpoint=c.getString(6);work=c.getString(7);thread=c.getString(8);
        }
    }
    long add(String s,String source,SharedPreferences prefs){return add(s,source,prefs,"","");}
    long add(String s,String source,SharedPreferences prefs,String work,String thread){
        ContentValues row=new ContentValues();
        row.put("thread",thread);row.put("work",work);row.put("request",s);row.put("source",source);
        row.put("scope",prefs.getString("tree",""));
        String project=prefs.getString("project","Studio");
        row.put("project",project);
        if(source.isEmpty()&&prefs.contains("oauth")&&!s.trim().startsWith("/")&&!s.startsWith("#")){
            if(work.isEmpty()&&!thread.isEmpty())row.put("modelchat",1);
            try{row.put("checkpoint",AgentOrchestrator.initial(s,prefs.getString("instructions/"+project,"")).toString());}
            catch(org.json.JSONException ex){throw new IllegalArgumentException(ex);}
        }
        row.put("model",Engine.models[Math.min(1,prefs.getInt("model",0))]);
        row.put("state","QUEUED");row.put("created",System.currentTimeMillis());
        long id=getWritableDatabase().insertOrThrow("task",null,row);
        changes.incrementAndGet();
        return id;
    }
    Job next(){
        SQLiteDatabase db=getWritableDatabase();
        try(Cursor c=db.rawQuery("SELECT id,request,project,scope,model,source,checkpoint,work,thread,modelchat FROM task WHERE state='QUEUED' ORDER BY id LIMIT 1",null)){
            if(!c.moveToFirst())return null;
            Job j=new Job(c);
            if(c.getInt(9)==1&&j.checkpoint!=null){
                try{
                    org.json.JSONArray prompt=new org.json.JSONArray(j.checkpoint);
                    if(prompt.length()<=2&&prompt.getJSONObject(0).optString("role").equals("user")&&
                            prompt.getJSONObject(prompt.length()-1).optString("content").equals(j.request)){
                        org.json.JSONArray pairs=new org.json.JSONArray();
                        try(Cursor past=getReadableDatabase().rawQuery(
                            "SELECT request,result FROM task WHERE id<? AND thread=? AND project=? AND scope=? AND source='' AND work='' AND modelchat=1 AND state IN ('ANSWER','COMPLETED') ORDER BY id DESC LIMIT 8",
                            new String[]{""+j.id,j.thread,j.project,j.scope})){
                            while(past.moveToNext())pairs.put(new org.json.JSONArray().put(past.getString(0)).put(past.getString(1)));
                        }
                        if(pairs.length()>0){
                            j.checkpoint=AgentOrchestrator.continueChat(prompt,pairs).toString();
                            checkpoint(j.id,j.checkpoint);
                        }
                    }
                }catch(org.json.JSONException ex){throw new IllegalStateException(ex);}
            }
            status(j.id,"RUNNING","");
            return j;
        }
    }
    boolean resume(long id,SharedPreferences prefs){
        ContentValues v=new ContentValues();
        v.put("state","QUEUED");
        return getWritableDatabase().update("task",v,"id=? AND project=? AND scope=? AND source='' AND state IN ('PAUSED','NETWORK','LIMIT') AND pending IS NULL",
            new String[]{""+id,prefs.getString("project","Studio"),prefs.getString("tree","")})==1;
    }
    void status(long id,String state,String result){
        getWritableDatabase().execSQL("UPDATE task SET state=?,result=? WHERE id=?",new Object[]{state,result,id});changes.incrementAndGet();
    }
    void complete(long id,String state,String result){
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            if(state.equals("COMPLETED"))checkpoint(id,null);
            status(id,state,result);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    void begin(long id,String call){
        getWritableDatabase().execSQL("UPDATE task SET pending=? WHERE id=?",new Object[]{call,id});
    }
    void checkpoint(long id,String json){
        getWritableDatabase().execSQL("UPDATE task SET checkpoint=?,pending=NULL WHERE id=?",new Object[]{json,id});
    }
    void event(long id,String message){
        getWritableDatabase().execSQL("INSERT INTO event(task,time,message) VALUES(?,?,?)",new Object[]{id,System.currentTimeMillis(),message});
    }
    boolean canNotify(long id){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT 1 FROM task WHERE id=? AND state='NETWORK' AND source='' AND pending IS NULL",new String[]{""+id})){
            return c.moveToFirst();
        }
    }
    String audit(long id){
        StringBuilder b=new StringBuilder();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT time,message FROM event WHERE task=? ORDER BY id DESC LIMIT 50",new String[]{""+id})){
            while(c.moveToNext()&&b.length()<32000)b.insert(0,new Date(c.getLong(0))+"\n"+c.getString(1)+"\n\n");
        }
        return b.length()==0?"Нет событий":b.toString();
    }
    String history(){
        StringBuilder b=new StringBuilder();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,project,state,substr(request,1,100),substr(result,1,300),pending FROM task ORDER BY id DESC LIMIT 40",null)){
            while(c.moveToNext()){
                b.append("#").append(c.getLong(0)).append(" • ").append(c.getString(1)).append(" • ").append(c.getString(2)).append("\n").append(c.getString(3)).append("\n").append(c.getString(4));
                if(!c.isNull(5))b.append("\nПроверь результат вручную • ").append(c.getString(5));
                b.append("\n\n");
            }
        }
        return b.length()==0?"Пока нет задач":b.toString();
    }
}
