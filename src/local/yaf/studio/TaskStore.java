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
    private TaskStore(Context c){super(c,"tasks.db",null,7);}
    private static void createGrants(SQLiteDatabase db){
        db.execSQL("CREATE TABLE agent_run(task INTEGER PRIMARY KEY, permit TEXT NOT NULL, wall INTEGER NOT NULL, elapsed INTEGER NOT NULL, used INTEGER NOT NULL DEFAULT 0, restarts INTEGER NOT NULL DEFAULT 0, ready INTEGER NOT NULL DEFAULT 1)");
    }
    public void onCreate(SQLiteDatabase db){
        createGrants(db);createUpdates(db);
        db.execSQL("CREATE TABLE task(id INTEGER PRIMARY KEY AUTOINCREMENT, request TEXT, project TEXT, scope TEXT, model TEXT, source TEXT, state TEXT, result TEXT DEFAULT '', checkpoint TEXT, pending TEXT, created INTEGER, steering TEXT NOT NULL DEFAULT '', work TEXT NOT NULL DEFAULT '', thread TEXT NOT NULL DEFAULT '', modelchat INTEGER NOT NULL DEFAULT 0, turn_summary TEXT)");
        db.execSQL("CREATE TABLE event(id INTEGER PRIMARY KEY, task INTEGER, time INTEGER, message TEXT)");
    }
    public void onUpgrade(SQLiteDatabase db,int old,int next){
        if(old<7)db.execSQL("ALTER TABLE task ADD COLUMN turn_summary TEXT");
        if(old<6)createUpdates(db);
        if(old<5)createGrants(db);
        if(old==1)db.execSQL("ALTER TABLE task ADD COLUMN steering TEXT NOT NULL DEFAULT ''");
        if(old<3)db.execSQL("ALTER TABLE task ADD COLUMN work TEXT NOT NULL DEFAULT ''");
        if(old<4){
            db.execSQL("ALTER TABLE task ADD COLUMN thread TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE task ADD COLUMN modelchat INTEGER NOT NULL DEFAULT 0");
        }
    }
    static final java.util.concurrent.atomic.AtomicLong changes=new java.util.concurrent.atomic.AtomicLong();
    private static void createUpdates(SQLiteDatabase db){
        db.execSQL("CREATE TABLE chat_update(id INTEGER PRIMARY KEY, task INTEGER NOT NULL, body TEXT NOT NULL)");
        db.execSQL("CREATE INDEX update_task ON chat_update(task,id)");
    }
    void note(long task,String text){
        String body=text.trim();
        if(body.isEmpty())return;
        if(body.length()>1200)body=body.substring(0,1200)+"…";
        getWritableDatabase().execSQL("INSERT INTO chat_update(task,body) SELECT ?,? WHERE ? <> coalesce((SELECT body FROM chat_update WHERE task=? ORDER BY id DESC LIMIT 1),'')",new Object[]{task,body,body,task});
        changes.incrementAndGet();
    }
    String[] withNotes(String[] row){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM chat_update WHERE task=? ORDER BY id DESC LIMIT 8",new String[]{row[0]})){
            String[] result=Arrays.copyOf(row,row.length+c.getCount());
            int at=result.length;
            while(c.moveToNext())result[--at]=c.getString(0);
            return result;
        }
    }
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
    static String permit(SharedPreferences p){
        return p!=null&&p.contains("oauth")&&p.getInt("policy",1)==2&&p.getBoolean("allow/projectContext",false)
            ?p.getString("allow/agentRun",""):"";
    }
    private static final String CANDIDATES="SELECT t.id,a.permit,a.wall,a.elapsed,a.used,a.restarts FROM task t JOIN agent_run a ON t.id=a.task WHERE t.state IN ('RUNNING','QUEUED') AND t.pending IS NULL AND t.source='' AND t.work='' AND t.checkpoint IS NOT NULL AND t.modelchat=1 AND a.ready=1 AND t.project=? AND t.scope=? AND t.model=?";
    private static List<Long> eligible(SQLiteDatabase db,SharedPreferences p){
        List<Long> rows=new ArrayList<>();
        String token=permit(p);
        if(!token.isEmpty())try(Cursor c=db.rawQuery(CANDIDATES,new String[]{p.getString("project","Studio"),p.getString("tree",""),Engine.selected(p)})){
            while(c.moveToNext()){
                AgentBudget b=new AgentBudget(c.getString(1),c.getLong(2),c.getLong(3),c.getInt(4),c.getInt(5));
                if(b.canRecover(token,System.currentTimeMillis(),android.os.SystemClock.elapsedRealtime()))rows.add(c.getLong(0));
            }
        }
        return rows;
    }
    boolean unfinished(){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT 1 FROM task WHERE state IN ('RUNNING','QUEUED','WAITING') LIMIT 1",null)){
            return c.moveToFirst();
        }
    }
    void recover(){recover(null);}
    boolean recover(SharedPreferences p){
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            List<Long> eligible=eligible(db,p);
            db.execSQL("UPDATE task SET state=CASE WHEN pending IS NULL THEN 'PAUSED' ELSE 'REVIEW' END WHERE state IN ('RUNNING','WAITING','QUEUED')");
            for(long id:eligible){
                db.execSQL("UPDATE task SET state='QUEUED' WHERE id=? AND state='PAUSED' AND pending IS NULL",new Object[]{id});
                db.execSQL("UPDATE agent_run SET restarts=restarts+1 WHERE task=?",new Object[]{id});
                event(id,"Автопродолжение из сохранённого состояния");
            }
            db.execSQL("DELETE FROM agent_run WHERE task NOT IN (SELECT id FROM task WHERE state='QUEUED')");
            db.setTransactionSuccessful();
            return !eligible.isEmpty();
        }finally{db.endTransaction();changes.incrementAndGet();}
    }
    // Arm only at model boundaries. Disarm before returning any model output to the dispatcher.
    boolean reserve(Job job){
        SQLiteDatabase db=getWritableDatabase();
        try(SQLiteStatement s=db.compileStatement("UPDATE agent_run SET used=used+1,ready=1 WHERE task=? AND used=? AND used<? AND EXISTS(SELECT 1 FROM task WHERE id=agent_run.task AND state='RUNNING' AND pending IS NULL)")){
            s.bindLong(1,job.id);s.bindLong(2,job.budget.used);s.bindLong(3,AgentBudget.REQUESTS);
            if(s.executeUpdateDelete()!=1)return false;
            job.budget.used++;
            return true;
        }
    }
    void disarm(long id){
        getWritableDatabase().execSQL("UPDATE agent_run SET ready=0 WHERE task=?",new Object[]{id});
    }
    static class Job {
        long id;
        AgentBudget budget;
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
        row.put("model",Engine.selected(prefs));
        row.put("state","QUEUED");row.put("created",System.currentTimeMillis());
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            long id=db.insertOrThrow("task",null,row);
            String permit=permit(prefs);
            if(row.containsKey("modelchat")&&!permit.isEmpty())
                db.execSQL("INSERT INTO agent_run(task,permit,wall,elapsed) VALUES (?,?,?,?)",new Object[]{id,permit,System.currentTimeMillis(),android.os.SystemClock.elapsedRealtime()});
            db.setTransactionSuccessful();
            return id;
        }finally{db.endTransaction();changes.incrementAndGet();}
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
                            "SELECT request,result,turn_summary FROM task WHERE id<? AND thread=? AND project=? AND scope=? AND source='' AND work='' AND modelchat=1 AND (state IN ('ANSWER','COMPLETED') OR (state='REVIEW' AND turn_summary IS NOT NULL)) ORDER BY id DESC LIMIT 8",
                            new String[]{""+j.id,j.thread,j.project,j.scope})){
                            while(past.moveToNext()){
                                org.json.JSONArray pair=new org.json.JSONArray().put(past.getString(0)).put(past.getString(1));
                                if(!past.isNull(2)){
                                    try{pair.put(new org.json.JSONObject(past.getString(2)));}
                                    catch(org.json.JSONException corrupt){continue;}
                                }
                                pairs.put(pair);
                            }
                        }
                        if(pairs.length()>0){
                            j.checkpoint=AgentOrchestrator.continueChat(prompt,pairs).toString();
                            checkpoint(j.id,j.checkpoint);
                        }
                    }
                }catch(org.json.JSONException ex){throw new IllegalStateException(ex);}
            }
            try(Cursor run=db.rawQuery("SELECT permit,wall,elapsed,used,restarts FROM agent_run WHERE task=?",new String[]{""+j.id})){
                if(run.moveToFirst())j.budget=new AgentBudget(run.getString(0),run.getLong(1),run.getLong(2),run.getInt(3),run.getInt(4));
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
    void complete(long id,String state,String result,String summary){
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            if(state.equals("COMPLETED"))checkpoint(id,null);
            db.execSQL("DELETE FROM agent_run WHERE task=?",new Object[]{id});
            if(state.equals("PAUSED")||state.equals("NETWORK")||state.equals("LIMIT")){
                try(Cursor c=db.rawQuery("SELECT pending FROM task WHERE id=?",new String[]{""+id})){
                    if(c.moveToFirst()&&!c.isNull(0)){state="REVIEW";result="Проверь незавершённое действие в журнале.";}
                }
            }
            db.execSQL("UPDATE task SET turn_summary=? WHERE id=? AND modelchat=1",
                new Object[]{state.matches("ANSWER|COMPLETED|REVIEW")?summary:null,id});
            status(id,state,result);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    void begin(long id,String call){
        getWritableDatabase().execSQL("UPDATE task SET pending=? WHERE id=?",new Object[]{call,id});
    }
    void savedBatch(long id,String json){
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            checkpoint(id,json);
            db.execSQL("UPDATE agent_run SET ready=1 WHERE task=? AND EXISTS(SELECT 1 FROM task WHERE id=agent_run.task AND state='RUNNING' AND pending IS NULL)",new Object[]{id});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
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
