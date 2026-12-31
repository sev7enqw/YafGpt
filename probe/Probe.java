package local.yaf.studio;

import android.app.Activity;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.util.Log;
import java.io.*;
import org.json.*;

public class Probe extends Activity {
    String auth(){return getPackageName()+".fixture";}
    public void onCreate(Bundle b){
        super.onCreate(b);
        if(b!=null)return;
        new Thread(()->{
            try{
                Engine.channels(this);
                if("device".equals(getIntent().getStringExtra("suite"))){
                    getSharedPreferences("studio",0).edit().putInt("policy",2).remove("tree")
                        .putString("project","Device"+System.currentTimeMillis()).commit();
                    runOnUiThread(()->startActivity(new Intent(this,Desk.class)));
                    for(int i=0;i<600&&Desk.visible==null;i++)Thread.sleep(250);
                    if(Desk.visible==null)throw new IOException("Desk not resumed");
                    for(String command:new String[]{"/status","/note sandbox","покажи файлы","найди txt","открой com.android.settings"})
                        startForegroundService(new Intent(this,Engine.class).putExtra("task",command));
                    for(int i=0;i<600;i++){
                        Thread.sleep(500);
                        if(!Engine.question.isEmpty())throw new IOException("unexpected approval");
                        if(Engine.history().contains("Запрос запуска передан Android"))break;
                    }
                    Log.i("YafTest",Engine.history());
                    return;
                }
                for(String f:new String[]{"sample.mp4","demo.zip"}){
                    try(InputStream in=getAssets().open(f);OutputStream out=openFileOutput(f,MODE_PRIVATE)){
                        Workspace.copy(in,out,Workspace.MAX);
                    }
                }
                getSharedPreferences("studio",0).edit().putInt("policy",2).putString("project","Test"+System.currentTimeMillis())
                    .putString("tree",DocumentsContract.buildTreeDocumentUri(auth(),"root").toString()).commit();
                String[] tasks={"/status","/unpack demo.zip\ndemo","/run demo/main.js",
                    "/write demo/main.js\nfunction add(a,b){return a+b;}\nif(add(3,2)!==5)throw Error('wrong');\nprint('PASS',add(3,2));",
                    "/write demo/README.md\nFixed addition","/diff demo/main.js","/run demo/main.js","/pack",
                    "/js while(true){}","/avatar Studio","/pdf demo/README.md",
                    "/photos "+java.time.YearMonth.now(),"/join a.mp4|b.mp4|c.mp4",
                    "/movie a.mp4|b.mp4|c.mp4\nYafGpt\nFirst|Second|Third"};
                if("storage".equals(getIntent().getStringExtra("suite")))
                    tasks=new String[]{"/unpack demo.zip\ndemo","/pack","/avatar Studio","/pdf demo/README.md","/photos "+java.time.YearMonth.now()};
                if("photos".equals(getIntent().getStringExtra("suite")))
                    tasks=new String[]{"/photos "+java.time.YearMonth.now()};
                if("movie".equals(getIntent().getStringExtra("suite")))
                    tasks=new String[]{tasks[tasks.length-1]};
                boolean scripted="agent".equals(getIntent().getStringExtra("suite"));
                if(scripted)tasks=new String[]{"Проверь и исправь сложение в проекте из архива"};
                for(String task:tasks)startForegroundService(new Intent(this,scripted?Scripted.class:Engine.class).putExtra("task",task));
                boolean switched=false;
                int last=0;
                for(int i=0;i<4000;i++){
                    Thread.sleep(500);
                    Engine engine=Engine.live;
                    if(!switched&&engine!=null&&Engine.busy){
                        switched=true;
                        runOnUiThread(()->startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)));
                    }
                    if(engine!=null&&!Engine.question.isEmpty())engine.reply(engine.approval,"once");
                    if(i%20==0)Log.i("YafTest","busy="+Engine.busy+" "+Engine.stage);
                    String history=Engine.history();
                    if(history.length()>last){Log.i("YafTest",history.substring(last));last=history.length();}
                    if(switched&&i>10&&!Engine.busy&&history.contains("› "+tasks[tasks.length-1]))break;
                }
                Log.i("YafTest","END "+TaskStore.get(this).history());
            }catch(Exception ex){Log.e("YafTest","failed",ex);}
        }).start();
    }
    /** Offline model double. All executions, approvals and checkpoints use the actual Android engine. */
    public static class Scripted extends Engine {
        JSONArray call(int n,String name,String... args)throws Exception{
            JSONObject fields=new JSONObject();
            for(int i=0;i<args.length;i+=2)fields.put(args[i],args[i+1]);
            return new JSONArray().put(new JSONObject().put("type","function_call").put("namespace","studio")
                .put("name",name).put("arguments",fields.toString()).put("call_id","fixture-"+n));
        }
        AgentOrchestrator.Provider provider(){
            return (model,history,tools)->{
                int n=history.length()/2;
                if(n==0)return call(n,"list");
                JSONObject observation=new JSONObject(history.getJSONObject(history.length()-1).getString("output"));
                String result=observation.optString("result");
                String path="demo/main.js";
                if(n!=4&&!observation.optBoolean("ok"))throw new Cloud.Issue("Probe failed at "+n+" "+observation);
                switch(n){
                    case 1:
                        if(!result.contains("demo.zip"))break;
                        return call(n,"unpack","archive","demo.zip","folder","demo");
                    case 2:return call(n,"tree");
                    case 3:
                        if(!result.contains(path))break;
                        return call(n,"run","path",path);
                    case 4:
                        if(!result.startsWith("exit 1 ")||!result.contains("wrong"))break;
                        return call(n,"read","path",path);
                    case 5:
                        if(!result.contains("a-b"))break;
                        return call(n,"patch","path",path,"before","a-b","after","a+b");
                    case 6:return call(n,"diff","path",path);
                    case 7:
                        if(!result.contains("a+b"))break;
                        return call(n,"run","path",path);
                    case 8:
                        if(!result.startsWith("exit 0 ")||!result.contains("PASS 5"))break;
                        return call(n,"analyze","paths",path+"|demo/README.md","code","print(Object.keys(input).length)");
                    case 9:
                        if(!result.startsWith("exit 0 ")||!result.trim().endsWith("2"))break;
                        return call(n,"write","path","demo/README.md","text","Verified addition 3+2=5");
                    case 10:return call(n,"pack");
                    case 11:
                        if(!result.contains(".zip"))break;
                        return new JSONArray().put(new JSONObject().put("type","message").put("content",
                            new JSONArray().put(new JSONObject().put("text","PROBE PASS 11"))));
                }
                throw new Cloud.Issue("Probe unexpected result at "+n+" "+observation);
            };
        }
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
            result.putParcelable("uri",DocumentsContract.buildDocumentUri(getContext().getPackageName()+".fixture","render.mp4"));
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
