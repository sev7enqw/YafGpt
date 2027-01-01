package local.yaf.studio;
import android.database.sqlite.*;
import android.database.Cursor;
import android.content.*;
import java.io.*;
import java.util.*;
import org.json.*;

final class YafIndex extends SQLiteOpenHelper {
    YafIndex(Context c){super(c,"workspace-index.db",null,1);}
    public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE entry(project TEXT,path TEXT,bytes INTEGER,mtime INTEGER,mime TEXT,PRIMARY KEY(project,path))");
    }
    public void onUpgrade(SQLiteDatabase db,int before,int after){throw new IllegalStateException();}
    String refresh(Workspace w,String project,String query)throws Exception{
        if(query.length()>120)throw new IOException("query");
        SQLiteDatabase db=getWritableDatabase();
        int updated=0;
        Map<String,long[]> old=new HashMap<>();
        db.beginTransaction();
        try{
            try(Cursor c=db.rawQuery("SELECT path,bytes,mtime FROM entry WHERE project=?",new String[]{project})){
                while(c.moveToNext())old.put(c.getString(0),new long[]{c.getLong(1),c.getLong(2)});
            }
            for(String path:w.files()){
                Workspace.check();
                File f=Workspace.safe(w.root,path).toFile();
                long size=f.length(),time=f.lastModified();
                long[] before=old.remove(path);
                if(before!=null&&before[0]==size&&before[1]==time)continue;
                db.execSQL("INSERT OR REPLACE INTO entry VALUES(?,?,?,?,?)",new Object[]{project,path,size,time,Inbox.mime(f)});
                updated++;
            }
            for(String path:old.keySet())db.delete("entry","project=? AND path=?",new String[]{project,path});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        JSONArray hits=new JSONArray();
        try(Cursor c=db.rawQuery("SELECT path,bytes,mtime,mime FROM entry WHERE project=? ORDER BY path",new String[]{project})){
            while(c.moveToNext()&&hits.length()<40){
                String path=c.getString(0);
                if(!(path+" "+c.getString(3)).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))continue;
                hits.put(new JSONObject().put("id",Versions.digest(project+"\n"+path)).put("path","/work/"+path)
                    .put("bytes",c.getLong(1)).put("modified",c.getLong(2)).put("mime",c.getString(3)));
            }
        }
        return new JSONObject().put("updated",updated).put("removed",old.size()).put("first40",hits).toString();
    }
}
