package local.yaf.studio;

import android.app.Activity;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.util.Log;
import java.io.*;

// Compiled only in a disposable test copy of Studio.
public class Probe extends Activity {
    static volatile boolean delay=true;
    public void onCreate(Bundle b){
        super.onCreate(b);
        getSharedPreferences("studio",0).edit().putInt("policy",2).putString("tree",
            DocumentsContract.buildTreeDocumentUri("local.yaf.fixture","root").toString()).commit();
        task("/status");
        new Thread(()->{
            try {
                for(int i=0;i<120 && !Engine.history().contains("Android ");i++)Thread.sleep(500);
                while(Engine.busy)Thread.sleep(100);
                runOnUiThread(()->{
                    task("/join a.mp4|b.mp4|c.mp4");
                    startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
                });
                for(int i=0;i<180;i++){
                    Thread.sleep(1000);
                    if(i%10==0)Log.i("YafTest",i+" busy="+Engine.busy+" "+Engine.stage);
                    if(i>3 && !Engine.busy)break;
                }
                Log.i("YafTest",Engine.history());
            }catch(Exception ex){Log.e("YafTest","failed",ex);}
        }).start();
    }
    void task(String t){startForegroundService(new Intent(this,Engine.class).putExtra("task",t));}
    public static class Provider extends ContentProvider {
        public boolean onCreate(){return true;}
        public String getType(Uri u){return "video/mp4";}
        public Cursor query(Uri u,String[] p,String w,String[] a,String order){
            MatrixCursor c=new MatrixCursor(p);
            for(String n:new String[]{"a.mp4","b.mp4","c.mp4"})c.addRow(new Object[]{n,n,"video/mp4"});
            return c;
        }
        public Bundle call(String method,String arg,Bundle extras){
            Bundle result=new Bundle();
            result.putParcelable("uri",DocumentsContract.buildDocumentUri("local.yaf.fixture","render.mp4"));
            return result;
        }
        public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
            String name=uri.getLastPathSegment();
            if("a.mp4".equals(name)&&delay){
                delay=false;
                Log.i("YafTest","delay start");
                SystemClock.sleep(35000);
            }
            if(!name.matches("(a|b|c|render)\\.mp4"))throw new FileNotFoundException();
            return ParcelFileDescriptor.open(new File(getContext().getFilesDir(),name),ParcelFileDescriptor.parseMode(mode));
        }
        public Uri insert(Uri u,ContentValues v){return null;}
        public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
        public int delete(Uri u,String s,String[] a){return 0;}
    }
}
