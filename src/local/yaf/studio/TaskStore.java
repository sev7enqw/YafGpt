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
    private TaskStore(Context c){super(c,"tasks.db",null,1);}
    public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE task(id INTEGER PRIMARY KEY AUTOINCREMENT, request TEXT, project TEXT, scope TEXT, model TEXT, source TEXT, state TEXT, result TEXT DEFAULT '', checkpoint TEXT, pending TEXT, created INTEGER)");
        db.execSQL("CREATE TABLE event(id INTEGER PRIMARY KEY, task INTEGER, time INTEGER, message TEXT)");
    }
    public void onUpgrade(SQLiteDatabase db,int old,int next){throw new IllegalStateException();}
    void recover(){
        getWritableDatabase().execSQL("UPDATE task SET state=CASE WHEN pending IS NULL THEN 'PAUSED' ELSE 'REVIEW' END WHERE state IN ('RUNNING','WAITING','QUEUED')");
    }
    static class Job {
        long id;
        String request,project,scope,model,source,checkpoint;
        boolean remote(){return !source.isEmpty();}
        Job(Cursor c){
            id=c.getLong(0);request=c.getString(1);project=c.getString(2);scope=c.getString(3);
            model=c.getString(4);source=c.getString(5);checkpoint=c.getString(6);
        }
    }
    long add(String s,String source,SharedPreferences prefs){
        ContentValues row=new ContentValues();
        row.put("request",s);row.put("source",source);
        row.put("scope",prefs.getString("tree",""));
        row.put("project",prefs.getString("project","Studio"));
        row.put("model",Engine.models[Math.min(1,prefs.getInt("model",0))]);
        row.put("state","QUEUED");row.put("created",System.currentTimeMillis());
        return getWritableDatabase().insertOrThrow("task",null,row);
    }
    Job next(){
        SQLiteDatabase db=getWritableDatabase();
        try(Cursor c=db.rawQuery("SELECT id,request,project,scope,model,source,checkpoint FROM task WHERE state='QUEUED' ORDER BY id LIMIT 1",null)){
            if(!c.moveToFirst())return null;
            Job j=new Job(c);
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
        getWritableDatabase().execSQL("UPDATE task SET state=?,result=? WHERE id=?",new Object[]{state,result,id});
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
