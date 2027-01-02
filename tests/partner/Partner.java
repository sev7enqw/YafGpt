package local.yaf.fixture;

import android.app.Activity;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsProvider;
import java.io.*;

/** Disposable emulator-only test process. No real user files or accounts. */
public class Partner extends DocumentsProvider {
    static final String AUTH="local.yaf.fixture.docs";
    static boolean lab(){return Build.HARDWARE.startsWith("ranchu");}
    public static class Screen extends Activity {
        public void onCreate(Bundle state){
            super.onCreate(state);
            if(lab()&&"local.yaf.studio.lab".equals(getCallingPackage())){
                if(Intent.ACTION_PROCESS_TEXT.equals(getIntent().getAction())){
                    String s=getIntent().getStringExtra(Intent.EXTRA_PROCESS_TEXT);
                    if("study".equals(s))setResult(RESULT_OK,new Intent().putExtra(Intent.EXTRA_PROCESS_TEXT,"STUDY"));
                }else{
                    Uri a=DocumentsContract.buildTreeDocumentUri(AUTH,"in"), b=DocumentsContract.buildTreeDocumentUri(AUTH,"out");
                    Intent r=new Intent().setData(a);r.setClipData(ClipData.newRawUri("out",b));
                    r.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|
                            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    setResult(RESULT_OK,r);
                }
            }
            finish();
        }
    }
    public boolean onCreate(){
        if(!lab())return false;
        try(FileOutputStream s=new FileOutputStream(file("in/source.txt"))){s.write(new byte[]{52,50});return true;}
        catch(Exception ex){return false;}
    }
    File file(String id)throws FileNotFoundException{
        if(!id.matches("in/source[.]txt|out/[a-z0-9-]+[.]txt"))throw new FileNotFoundException();
        return new File(getContext().getFilesDir(),id.replace('/','_'));
    }
    public boolean isChildDocument(String parent,String id){return id.startsWith(parent+"/");}
    public Cursor queryRoots(String[] projection){return new MatrixCursor(projection==null?new String[]{"root_id"}:projection);}
    private MatrixCursor rows(String[] projection){
        return new MatrixCursor(projection==null?new String[]{"document_id","_display_name","mime_type"}:projection);
    }
    void row(MatrixCursor c,String id){
        boolean folder=!id.contains("/");
        c.newRow().add("document_id",id).add("_display_name",id.substring(id.indexOf('/')+1))
            .add("mime_type",folder?DocumentsContract.Document.MIME_TYPE_DIR:"text/plain");
    }
    public Cursor queryDocument(String id,String[] projection){MatrixCursor c=rows(projection);row(c,id);return c;}
    public Cursor queryChildDocuments(String id,String[] projection,String sort){
        MatrixCursor c=rows(projection);
        if(id.equals("in"))row(c,"in/source.txt");
        if(id.equals("out"))for(String n:getContext().getFilesDir().list())
            if(n.startsWith("out_"))row(c,"out/"+n.substring(4));
        return c;
    }
    public String createDocument(String parent,String mime,String name)throws FileNotFoundException{
        if(!parent.equals("out"))throw new FileNotFoundException();
        try{if(file("out/"+name).createNewFile())return "out/"+name;}catch(IOException ignored){}
        throw new FileNotFoundException();
    }
    public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal)throws FileNotFoundException{
        if(id.startsWith("in/")&&!mode.equals("r"))throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(id),ParcelFileDescriptor.parseMode(mode));
    }
}
