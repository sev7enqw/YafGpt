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
        return search(w,project,query,"",0,false);
    }
    String search(Workspace w,String project,String query,String prefix,int offset,boolean page)throws Exception{
        if(offset<0)throw new IOException("offset");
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
        boolean more=false;
        int skipped=0,chars=0;
        String needle=query.toLowerCase(Locale.ROOT);
        try(Cursor c=db.rawQuery("SELECT path,bytes,mtime,mime FROM entry WHERE project=? ORDER BY path",new String[]{project})){
            while(c.moveToNext()){
                Workspace.check();
                String path=c.getString(0);
                if(!path.startsWith(prefix)||!(path+" "+c.getString(3)).toLowerCase(Locale.ROOT).contains(needle))continue;
                if(page)try{new VirtualDisk.Path("/work/"+path);}catch(IOException invalid){continue;}
                if(skipped++<offset)continue;
                JSONObject item=new JSONObject().put("path","/work/"+path).put("bytes",c.getLong(1))
                    .put(page?"mtimeMs":"modified",c.getLong(2)).put("mime",c.getString(3));
                if(!page)item.put("id",Versions.digest(project+"\n"+path));
                int size=item.toString().length();
                if(hits.length()>=(page?32:40)||chars+size>9600){more=true;break;}
                hits.put(item);chars+=size;
            }
        }
        return new JSONObject().put("updated",updated).put("removed",old.size()).put(page?"rows":"first40",hits)
            .put("next",more?offset+hits.length():-1).toString();
    }
}
