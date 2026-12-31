package local.yaf.studio;

import android.app.Activity;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.util.Log;
import java.io.*;

public class Probe extends Activity {
    static final String AUTH="local.yaf.studio.probe.fixture";
    public void onCreate(Bundle b){
        super.onCreate(b);
        if(b!=null)return;
        new Thread(()->{
            try{
                for(String f:new String[]{"sample.mp4","demo.zip"}){
                    try(InputStream in=getAssets().open(f);OutputStream out=openFileOutput(f,MODE_PRIVATE)){
                        Workspace.copy(in,out,Workspace.MAX);
                    }
                }
                getSharedPreferences("studio",0).edit().putInt("policy",2).putString("project","Test"+System.currentTimeMillis())
                    .putString("tree",DocumentsContract.buildTreeDocumentUri(AUTH,"root").toString()).commit();
                String[] tasks={"/status","/unpack demo.zip\ndemo","/run demo/main.js",
                    "/write demo/main.js\nfunction add(a,b){return a+b;}\nif(add(3,2)!==5)throw Error('wrong');\nprint('PASS',add(3,2));",
                    "/write demo/README.md\nFixed addition","/diff demo/main.js","/run demo/main.js","/pack",
                    "/js while(true){}","/avatar Studio","/pdf demo/README.md",
                    "/photos "+java.time.YearMonth.now(),"/join a.mp4|b.mp4|c.mp4",
                    "/movie a.mp4|b.mp4|c.mp4\nYafGpt\nFirst|Second|Third"};
                if("storage".equals(getIntent().getStringExtra("suite")))
                    tasks=new String[]{"/unpack demo.zip\\ndemo","/pack","/avatar Studio","/pdf demo/README.md","/photos "+java.time.YearMonth.now()};
                if("movie".equals(getIntent().getStringExtra("suite")))
                    tasks=new String[]{tasks[tasks.length-1]};
                for(String task:tasks)startForegroundService(new Intent(this,Engine.class).putExtra("task",task));
                runOnUiThread(()->startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)));
                int last=0;
                for(int i=0;i<4000;i++){
                    Thread.sleep(500);
                    Engine engine=Engine.live;
                    if(engine!=null&&!Engine.question.isEmpty())engine.reply(engine.approval,"once");
                    if(i%20==0)Log.i("YafTest","busy="+Engine.busy+" "+Engine.stage);
                    String history=Engine.history();
                    if(history.length()>last){Log.i("YafTest",history.substring(last));last=history.length();}
                    if(i>10&&!Engine.busy&&history.contains("› "+tasks[tasks.length-1]))break;
                }
                Log.i("YafTest","END "+TaskStore.get(this).history());
            }catch(Exception ex){Log.e("YafTest","failed",ex);}
        }).start();
    }
    public static class Provider extends ContentProvider {
        public boolean onCreate(){return true;}
        public String getType(Uri u){return "video/mp4";}
        public Cursor query(Uri u,String[] p,String w,String[] a,String order){
            MatrixCursor c=new MatrixCursor(p);
            for(String n:new String[]{"a.mp4","b.mp4","c.mp4","demo.zip"})c.addRow(new Object[]{n,n,n.endsWith("zip")?"application/zip":"video/mp4"});
            return c;
        }
        public Bundle call(String method,String arg,Bundle extras){
            Bundle result=new Bundle();
            result.putParcelable("uri",DocumentsContract.buildDocumentUri(AUTH,"render.mp4"));
            return result;
        }
        public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
            String name=uri.getLastPathSegment();
            if(name.matches("[abc]\\.mp4"))name="sample.mp4";
            if(!name.matches("(sample|render)\\.mp4|demo\\.zip"))throw new FileNotFoundException();
            return ParcelFileDescriptor.open(new File(getContext().getFilesDir(),name),ParcelFileDescriptor.parseMode(mode));
        }
        public Uri insert(Uri u,ContentValues v){return null;}
        public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
        public int delete(Uri u,String s,String[] a){return 0;}
    }
}
