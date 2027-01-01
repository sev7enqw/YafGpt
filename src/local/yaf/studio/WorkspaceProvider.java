package local.yaf.studio;

import android.content.*;
import android.database.*;
import android.os.*;
import android.provider.DocumentsProvider;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import java.io.*;
import java.util.*;

public final class WorkspaceProvider extends DocumentsProvider {
    static final String[] ROOT={Root.COLUMN_ROOT_ID,Root.COLUMN_DOCUMENT_ID,Root.COLUMN_TITLE,Root.COLUMN_FLAGS,Root.COLUMN_MIME_TYPES};
    static final String[] DOC={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_FLAGS,Document.COLUMN_SIZE,Document.COLUMN_MIME_TYPE,Document.COLUMN_LAST_MODIFIED};
    public boolean onCreate(){return true;}
    static String authority(Context c){return c.getPackageName()+".workspace";}
    static void enable(Context c,boolean on){
        SharedPreferences p=c.getSharedPreferences("studio",0);
        SharedPreferences.Editor ed=p.edit().remove("workspaceEpoch").remove("workspaceProject");
        if(on)ed.putString("workspaceEpoch",UUID.randomUUID().toString()).putString("workspaceProject",p.getString("project","Studio"));
        ed.apply();
        c.getContentResolver().notifyChange(DocumentsContract.buildRootsUri(authority(c)),null);
    }
    static void put(MatrixCursor cursor,MatrixCursor.RowBuilder row,String col,Object value){
        if(cursor.getColumnIndex(col)>=0)row.add(col,value);
    }
    static final class Scope {
        final String epoch,project;
        final File root;
        Scope(Context c)throws FileNotFoundException{
            SharedPreferences p=c.getSharedPreferences("studio",0);
            Map<String,?> prefs=p.getAll();
            epoch=(String)prefs.get("workspaceEpoch");project=(String)prefs.get("workspaceProject");
            if(epoch==null||project==null||!project.equals(p.getString("project","Studio"))||!project.matches("[\\p{L}0-9_-]{1,48}"))
                throw new FileNotFoundException();
            root=new File(new File(c.getFilesDir(),"projects"),project);
        }
        File resolve(String id)throws FileNotFoundException{
            if(epoch.equals(id))return root;
            if(id==null||!id.startsWith(epoch+"/"))throw new FileNotFoundException();
            try{
                String name=id.substring(epoch.length()+1);
                for(String part:name.split("/"))if(part.startsWith("."))throw new FileNotFoundException();
                File f=Workspace.safe(root.toPath(),name).toFile();
                if(!f.isDirectory()&&!f.isFile())throw new FileNotFoundException();
                return f;
            }catch(IOException ex){throw new FileNotFoundException();}
        }
    }
    public Cursor queryRoots(String[] projection){
        MatrixCursor c=new MatrixCursor(projection==null?ROOT:projection);
        try{
            Scope s=new Scope(getContext());
            MatrixCursor.RowBuilder r=c.newRow();
            put(c,r,Root.COLUMN_ROOT_ID,s.epoch);put(c,r,Root.COLUMN_DOCUMENT_ID,s.epoch);
            put(c,r,Root.COLUMN_TITLE,"YafGpt · "+s.project);put(c,r,Root.COLUMN_FLAGS,Root.FLAG_LOCAL_ONLY);
            put(c,r,Root.COLUMN_MIME_TYPES,"*/*");
        }catch(FileNotFoundException off){}
        return c;
    }
    void entry(MatrixCursor c,Scope s,String id)throws FileNotFoundException{
        File f=s.resolve(id);
        boolean dir=id.equals(s.epoch)||f.isDirectory();
        MatrixCursor.RowBuilder r=c.newRow();
        put(c,r,Document.COLUMN_DOCUMENT_ID,id);put(c,r,Document.COLUMN_FLAGS,0);
        put(c,r,Document.COLUMN_DISPLAY_NAME,f.getName());
        put(c,r,Document.COLUMN_SIZE,dir?null:f.length());
        put(c,r,Document.COLUMN_LAST_MODIFIED,f.lastModified());
        put(c,r,Document.COLUMN_MIME_TYPE,dir?Document.MIME_TYPE_DIR:Inbox.mime(f));
    }
    public Cursor queryDocument(String id,String[] projection)throws FileNotFoundException{
        MatrixCursor c=new MatrixCursor(projection==null?DOC:projection);
        entry(c,new Scope(getContext()),id);return c;
    }
    public Cursor queryChildDocuments(String parent,String[] projection,String order)throws FileNotFoundException{
        Scope s=new Scope(getContext());
        MatrixCursor c=new MatrixCursor(projection==null?DOC:projection);
        File[] children=s.resolve(parent).listFiles();
        if(children!=null)for(File f:children){
            try{entry(c,s,parent+"/"+f.getName());}catch(FileNotFoundException skipped){}
        }
        return c;
    }
    public boolean isChildDocument(String parent,String child){
        try{
            Scope s=new Scope(getContext());s.resolve(parent);s.resolve(child);
            return child.startsWith(parent+"/");
        }catch(FileNotFoundException ex){return false;}
    }
    public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException();
        if(signal!=null)signal.throwIfCanceled();
        File file=new Scope(getContext()).resolve(id);
        if(!file.isFile())throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
