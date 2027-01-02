package local.yaf.studio;

import android.app.Activity;
import android.media.session.*;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Calendars;
import android.util.Log;
import java.io.*;
import org.json.*;

public class Probe extends Activity {
    String auth(){return getPackageName()+".fixture";}
    <T>T ui(java.util.concurrent.Callable<T> operation)throws Exception{
        java.util.concurrent.FutureTask<T> call=new java.util.concurrent.FutureTask<>(operation);
        runOnUiThread(call);return call.get(90,java.util.concurrent.TimeUnit.SECONDS);
    }
    void renderFixture(Desk desk,String name)throws Exception{
        android.graphics.Bitmap image=ui(()->{
            android.view.View v=desk.chat.root;
            android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(v.getWidth(),v.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
            v.draw(new android.graphics.Canvas(b));return b;
        });
        try(OutputStream out=openFileOutput(name,MODE_PRIVATE)){
            image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
        }finally{image.recycle();}
    }
    void chatTest()throws Exception{
        String id=java.util.UUID.randomUUID().toString();
        String other=java.util.UUID.randomUUID().toString();
        SharedPreferences local=getSharedPreferences("studio",0);
        if(local.contains("oauth")||Engine.live!=null)throw new IOException("Fresh offline lab required");
        TaskStore db=TaskStore.get(this);
        db.recover();
        SharedPreferences fixture=getSharedPreferences("fixture",0);
        fixture.edit().clear().putString("project","History").putString("oauth","offline").commit();
        long first=db.add("first", "",fixture,"",id);
        db.complete(first,"REVIEW","UI only",AgentOrchestrator.turnSummary(AgentOrchestrator.initial("first",""),"REVIEW","remembered","warning").toString());
        db.add("second","",fixture,"",id);
        TaskStore.Job same=db.next();
        if(!same.checkpoint.contains("remembered")||!same.checkpoint.contains("warning")||same.checkpoint.contains("UI only"))throw new IOException("lost context");
        db.complete(same.id,"ANSWER","Ответ модели • again",null);
        db.add("new","",fixture,"",other);
        TaskStore.Job separate=db.next();
        if(separate.checkpoint.contains("remembered")||separate.checkpoint.contains("again"))throw new IOException("cross chat");
        db.complete(separate.id,"ANSWER","done",null);
        Log.i("YafTest","PASS SQLite continuity and isolation");
        String project="Studio";
        local.edit().putString("project",project).putInt("policy",0).remove("tree")
            .putString("chat/"+project,id).commit();
        Workspace w=new Workspace(getFilesDir(),project);
        w.write("inventory/README.md","Inventory");
        w.write("inventory/main.js","print(6 * 7)");
        w.write("inventory/tests.js","if(6*7!==42) throw Error()");
        runOnUiThread(()->startActivity(new Intent(this,Desk.class)));
        for(int i=0;i<400&&(Desk.visible==null||!ui(()->Desk.visible.chat.root.getHeight()>0));i++)Thread.sleep(500);
        Desk desk=Desk.visible;
        if(desk==null)throw new IOException("No Desk");
        Thread.sleep(2500);
        renderFixture(desk,"home.png");
        ui(()->{desk.input.setText("Покажи файлы");desk.chat.send.performClick();
            if(desk.chat.feed.getChildCount()!=1||desk.chat.pending.size()!=1)throw new IOException("late bubble");
            Log.i("YafTest","PASS bubble inserted synchronously before service receipt");return true;});
        for(int i=0;i<400;i++){
            Thread.sleep(500);
            if(!Engine.busy&&ui(()->desk.chat.feed.getChildCount()>=3))break;
        }
        if(!ui(()->desk.chat.feed.getChildCount()>=3&&desk.input.getTop()>=0))throw new IOException("empty response");
        Thread.sleep(2000);
        renderFixture(desk,"chat.png");
        ui(()->{desk.input.setText("draft");desk.chat.switchTo(other);return true;});
        Thread.sleep(2000);
        if(!ui(()->desk.input.length()==0&&desk.chat.feed.getChildCount()==0))throw new IOException("dirty chat");
        ui(()->{desk.chat.switchTo(id);return true;});
        for(int i=0;i<200&&!ui(()->desk.chat.feed.getChildCount()>=3);i++)Thread.sleep(500);
        if(!ui(()->desk.input.getText().toString().equals("draft")&&desk.chat.feed.getChildCount()>=3))throw new IOException("draft");
        ModelSheet sheet=ui(()->{
            ModelSheet picker=new ModelSheet(desk);
            picker.dialog.show();
            picker.dialog.getWindow().setLayout(-1,desk.chat.root.getHeight()*4/5);
            picker.populate(new ModelList(new JSONObject("{models:[{slug:'test-mini'},{slug:'test-model',supported_reasoning_efforts:['low','medium','high']},{slug:'test-plus'}]}")));
            picker.choices.getChildAt(1).performClick();
            picker.choices.getChildAt(3).performClick();
            return picker;
        });
        Thread.sleep(2000);
        ui(()->{
            if(sheet.body.getHeight()<=0||!"test-model".equals(sheet.id))throw new IOException("model layout");
            android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(sheet.body.getWidth(),sheet.body.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
            sheet.body.draw(new android.graphics.Canvas(b));
            try(OutputStream out=openFileOutput("picker.png",MODE_PRIVATE)){b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}
            b.recycle();
            sheet.save.performClick();
            if(!"test-model|high".equals(Engine.selected(local)))throw new IOException("model");
            local.edit().remove("selection").apply();
            desk.autoMode(true);
            desk.submit("/write auto21.js\nprint(21)");
            return true;
        });
        for(int i=0;i<200;i++){
            if(!Engine.question.isEmpty())throw new IOException("unexpected permission");
            if(new File(w.root.toFile(),"auto21.js").exists()&&!Engine.busy)break;
            Thread.sleep(500);
        }
        if(!"print(21)".equals(w.read("auto21.js")))throw new IOException("auto");
        ui(()->{desk.resetRules();return true;});
        if(local.getBoolean("allow/projectContext",false))throw new IOException("revoke");
        Log.i("YafTest","PASS model selection, Auto write, revoke");
        try(InputStream in=getAssets().open("demo.zip");OutputStream out=openFileOutput("demo.zip",MODE_PRIVATE)){
            Workspace.copy(in,out,Workspace.MAX);
        }
        Uri attachment=DocumentsContract.buildDocumentUri(auth(),"demo.zip");
        ui(()->{
            desk.input.setText("Проверь этот архив");
            desk.autoMode(true);
            desk.onActivityResult(72,RESULT_OK,new Intent().setData(attachment));
            return true;
        });
        for(int i=0;i<200&&ui(()->desk.chat.attachments.copying);i++)Thread.sleep(300);
        String path=ui(()->desk.chat.attachments.paths.get(0));
        if(!path.endsWith("demo.zip")||ArchiveInfo.inspect(Inbox.file(w,path)).getInt("entries")<1)throw new IOException("attachment integrity");
        Thread.sleep(2000);renderFixture(desk,"attachment.png");
        android.graphics.Bitmap thumb=PagePreview.render(new File(getFilesDir(),"attachment.png"),1);
        if(thumb.getWidth()<=0||thumb.getHeight()>1280)throw new IOException("preview");
        thumb.recycle();
        Log.i("YafTest","PASS local attachment image preview");
        String target="probe"+System.nanoTime();
        ui(()->{
            desk.chat.switchTo(other);
            if(!desk.chat.attachments.paths.isEmpty())throw new IOException("cross thread attachment");
            desk.chat.switchTo(id);
            if(!desk.chat.attachments.paths.contains(path))throw new IOException("missing attachment draft");
            desk.chat.attachments.paths.clear();desk.chat.attachments.save();
            desk.submit("/unpack "+path+"\n"+target);
            return true;
        });
        for(int i=0;i<240;i++){
            if(!Engine.question.isEmpty())throw new IOException("unexpected permission");
            if(new File(w.root.toFile(),target+"/main.js").exists()&&!Engine.busy)break;
            Thread.sleep(500);
        }
        if(w.read(target+"/main.js").isEmpty())throw new IOException("archive execution");
        ui(()->{desk.resetRules();return true;});
        Log.i("YafTest","PASS content URI attachment, verified ZIP, thread isolation, restore and Auto unpack through Engine");
        Log.i("YafTest","PASS Desk submit, persisted feed, new chat and restored draft");
    }
    static volatile boolean background;
    static final String BODY="Verified document 137";
    protected void onPause(){super.onPause();background=true;}
    void curveTest()throws Exception{
        SharedPreferences p=getSharedPreferences("studio",0);
        if(p.contains("oauth")||Engine.live!=null)throw new IOException("Fresh offline lab required");
        String project="Curve"+System.currentTimeMillis();
        p.edit().putString("project",project).remove("tree").putInt("policy",2).putBoolean("allow/projectContext",true).commit();
        Workspace w=new Workspace(getFilesDir(),project);
        w.write("tools/invert.py","print('rgb')\nfor i in range(256): print(255-i,255-i,255-i)");
        android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(64,32,android.graphics.Bitmap.Config.ARGB_8888);
        image.eraseColor(0xff204060);
        try(OutputStream out=new FileOutputStream(w.root.resolve("source.png").toFile())){
            if(!image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG");
        }finally{image.recycle();}
        startForegroundService(new Intent(this,Scripted.class).putExtra("task","Проверка кривой "+project));
        for(int i=0;i<120;i++){
            Thread.sleep(500);
            if(!Engine.question.isEmpty())throw new IOException("unexpected permission");
            if(!Engine.busy&&p.contains("lastUri/"+project)&&Engine.history().contains("CURVE COMPLETE"))break;
        }
        if(!Engine.history().contains("CURVE COMPLETE"))throw new IOException("curve incomplete");
        try(InputStream input=getContentResolver().openInputStream(Uri.parse(p.getString("lastUri/"+project,"")))){
            android.graphics.Bitmap result=android.graphics.BitmapFactory.decodeStream(input);
            if(result==null||result.getWidth()!=64||result.getHeight()!=32||result.getPixel(32,16)!=0xffdfbf9f)
                throw new IOException("curve pixels");
            result.recycle();
        }
        Log.i("YafTest","PASS curve PNG -> isolated MicroPython -> inverted PNG");
    }
    void slideshowTest()throws Exception{
        SharedPreferences p=getSharedPreferences("studio",0);
        if(p.contains("oauth")||Engine.live!=null)throw new IOException("Fresh offline lab required");
        String project="Slides"+System.currentTimeMillis();
        p.edit().putString("project",project).remove("tree").putInt("policy",2).putBoolean("allow/projectContext",true).commit();
        Workspace w=new Workspace(getFilesDir(),project);
        for(int i=0;i<3;i++){
            android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(320,180,android.graphics.Bitmap.Config.ARGB_8888);
            image.eraseColor(0xff000000|(255<<(8*i)));
            try(OutputStream out=new FileOutputStream(w.root.resolve(i+".png").toFile())){
                if(!image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG");
            }finally{image.recycle();}
        }
        // Diagnostic pulse, not a music asset.
        int samples=48000*7;
        java.nio.ByteBuffer wav=java.nio.ByteBuffer.allocate(44+2*samples).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        wav.putInt(0x46464952).putInt(36+2*samples).putInt(0x45564157).putInt(0x20746d66).putInt(16)
            .putShort((short)1).putShort((short)1).putInt(48000).putInt(96000).putShort((short)2)
            .putShort((short)16).putInt(0x61746164).putInt(2*samples);
        for(int i=0;i<samples;i++)wav.putShort((short)(i%4800==0?4000:0));
        java.nio.file.Files.write(w.root.resolve("pulse.wav"),wav.array());
        background=false;
        startForegroundService(new Intent(this,Scripted.class).putExtra("task","Проверка слайдов и дорожки"));
        boolean switched=false;
        for(int i=0;i<360;i++){
            Thread.sleep(500);
            if(!switched&&Engine.busy){
                ui(()->{startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));return true;});
                switched=true;
            }
            if(!Engine.question.isEmpty())throw new IOException("unexpected permission");
            if(switched&&!Engine.busy&&Engine.history().contains("SLIDES COMPLETE"))break;
        }
        if(!switched||!Engine.history().contains("SLIDES COMPLETE"))throw new IOException("export");
        File copy=File.createTempFile("slides-",".mp4",getCacheDir());
        try{
        try(InputStream input=getContentResolver().openInputStream(Uri.parse(p.getString("lastUri/"+project,"")));
            OutputStream output=new FileOutputStream(copy)){
            Workspace.copy(input,output,67108864L);
        }
        Media.verify(copy.getPath(),6000000L,true);
        Media.verifyAudio(copy.getPath(),6000000L);
        android.media.MediaMetadataRetriever video=new android.media.MediaMetadataRetriever();
        try{
            video.setDataSource(copy.getPath());
            for(int i=0;i<3;i++){
                android.graphics.Bitmap frame=video.getFrameAtTime((2*i+1)*1000000L,android.media.MediaMetadataRetriever.OPTION_CLOSEST);
                if(frame==null)throw new IOException("frame");
                int rgb=frame.getPixel(frame.getWidth()/2,frame.getHeight()/2);
                frame.recycle();
                if(((rgb>>(8*i))&255)<180)throw new IOException("order "+i);
            }
        }finally{video.release();}
        }finally{copy.delete();}
        Log.i("YafTest","PASS background slideshow: repair, MP4, 6 seconds, audio, three ordered frames");
    }
    void agentTest()throws Exception{
        SharedPreferences p=getSharedPreferences("studio",0);
        if(p.contains("oauth")||Engine.live!=null)throw new IOException("Fresh offline lab required");
        String project="Agent"+System.currentTimeMillis();
        p.edit().putString("project",project).remove("tree").putInt("policy",2).putBoolean("allow/projectContext",true).commit();
        background=false;
        Workspace inputs=new Workspace(getFilesDir(),project);
        inputs.write("left.csv","5,10,2");
        inputs.write("right.csv","8,17");
        String task="Обработай данные обоих CSV и сохрани сумму";
        startForegroundService(new Intent(this,Scripted.class).putExtra("task",task));
        boolean switched=false;
        for(int i=0;i<800;i++){
            Thread.sleep(500);
            if(!switched&&Engine.busy){
                ui(()->{startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));return true;});
                switched=true;
            }
            if(!Engine.question.isEmpty())throw new IOException("unexpected permission");
            if(switched&&!Engine.busy)break;
        }
        Log.i("YafTest",Engine.history());
        if(!switched||!background||!Engine.history().contains("AGENT COMPLETE"))throw new IOException("unfinished");
        Workspace w=new Workspace(getFilesDir(),project);
        if(!w.read("sum.txt").trim().equals("42")||w.files().size()!=4)throw new IOException("unexpected output");
        Log.i("YafTest","PASS background agent: scripted model, batch, reconnect, virtual filesystem, saved program, isolated QuickJS, output 42");
    }

    void webTest()throws Exception{
        SharedPreferences p=getSharedPreferences("studio",0);
        if(p.contains("oauth")||Engine.live!=null)throw new IOException("Fresh offline lab required");
        String project="Web"+System.currentTimeMillis();
        p.edit().putString("project",project).remove("tree").putInt("policy",2).putBoolean("allow/projectContext",true).commit();
        background=false;
        p.edit().putBoolean("allow/publicWeb",true).commit();
        String task="Изучи материалы Quarterly и скачай отчёт";
        startForegroundService(new Intent(this,Scripted.class).putExtra("task",task));
        boolean switched=false;
        for(int i=0;i<800;i++){
            Thread.sleep(500);
            if(!switched&&Engine.busy){
                ui(()->{startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));return true;});
                switched=true;
            }
            if(!Engine.question.isEmpty())throw new IOException("unexpected permission");
            if(switched&&!Engine.busy)break;
        }
        Log.i("YafTest",Engine.history());
        if(!switched||!background||!Engine.history().contains("WEB COMPLETE"))throw new IOException("unfinished");
        Workspace w=new Workspace(getFilesDir(),project);
        if(!w.read("page.txt").contains("Quarterly")||w.files().size()!=2)throw new IOException("page");
        String raw=p.getString("lastUri/"+project,"");
        try(InputStream in=getContentResolver().openInputStream(Uri.parse(raw));ByteArrayOutputStream out=new ByteArrayOutputStream()){
            Workspace.copy(in,out,1000);
            if(!BODY.equals(out.toString("UTF-8")))throw new IOException("wrong output");
        }
        Log.i("YafTest","PASS background web: scripted model, HTTP fixtures, follow, save, find, download, read, MediaStore verified");
    }
    void recoveryTest()throws Exception{
        if(Engine.live!=null||getSharedPreferences("studio",0).contains("oauth"))throw new IOException("Fresh offline lab required");
        TaskStore db=TaskStore.get(this);
        SharedPreferences p=getSharedPreferences("fixture",0);
        p.edit().clear().putInt("policy",2).putBoolean("allow/projectContext",true)
            .putString("allow/agentRun","lab").putString("oauth","fixture").commit();
        String thread=java.util.UUID.randomUUID().toString();
        long id=db.add("test automatic recovery","",p,"",thread);
        TaskStore.Job j=db.next();
        if(j.id!=id||!db.reserve(j))throw new IOException("reserve");
        db.disarm(id);
        db.savedBatch(id,j.checkpoint);
        if(!db.recover(p))throw new IOException("resume");
        j=db.next();
        if(j.id!=id||j.budget.used!=1||j.budget.restarts!=1||!db.reserve(j))
            throw new IOException("lost counters");
        db.disarm(id);
        db.begin(id,"ambiguous write");
        if(db.recover(p)||db.next()!=null||db.resume(id,p))throw new IOException("replay");
        db.add("waiting","",p,"",thread);
        j=db.next();
        db.status(j.id,"WAITING","");
        if(db.recover(p)||db.next()!=null)throw new IOException("waiting");
        Log.i("YafTest","PASS agent SQLite resume and replay protection");
    }
    // Dedicated emulator fixture. No account, external files, or model connection.
    static final class PhotoContext extends Engine {
        PhotoContext(Context c){attachBaseContext(c);}
        @Override void guard()throws InterruptedException{if(Thread.currentThread().isInterrupted())throw new InterruptedException();}
    }
    void memory()throws Exception{
        if(!getPackageName().endsWith(".lab")||!Build.HARDWARE.startsWith("ranchu")||Engine.live!=null)
            throw new IOException("Offline emulator only");
        Engine e=ui(()->new PhotoContext(this));
        e.prefs=getSharedPreferences("memory-test",0);
        e.prefs.edit().clear().putString("project","MemoryTest").putString("oauth","fixture")
            .putString("sub","offline").putInt("policy",2).putBoolean("allow/projectContext",true).commit();
        try(MatrixCursor task=new MatrixCursor("id,request,project,scope,model,source,checkpoint,work,thread".split(","))){
            task.addRow(new Object[]{1L,"memory","MemoryTest","","offline","",null,"",""});
            task.moveToFirst();
            e.job=new TaskStore.Job(task);
            ToolRegistry tools=new ToolRegistry(e);
            String path="tools/fixture.py";
            tools.w.write(path,"print(1)");
            JSONObject call=new JSONObject().put("type","function_call").put("call_id","a").put("name","check_program")
                .put("arguments",new JSONObject().put("program",path).toString());
            JSONObject output=new JSONObject().put("ok",true).put("result","PASS • 1")
                .put("projectDigest",AgentChecklist.fingerprint(tools.w,"run "+path));
            JSONArray history=new JSONArray().put(new JSONObject().put("role","user")).put(call)
                .put(new JSONObject().put("type","function_call_output").put("call_id","a").put("output",output.toString()));
            String key=ProjectMemory.key(e.prefs);
            ProjectMemory.update(e,tools.w,history,"COMPLETED");
            if(e.prefs.contains(key))throw new IOException("not opted in");
            e.prefs.edit().putBoolean("allow/"+key,true).commit();
            ProjectMemory.update(e,tools.w,history,"COMPLETED");
            if(!new ToolRegistry(e).schemas().getJSONObject(0).getString("description").contains(path))throw new IOException("missing");
            e.prefs.edit().putString("sub","other").commit();
            if(tools.context().contains(path))throw new IOException("account");
            e.prefs.edit().putString("sub","offline").commit();
            e.remote=true;
            if(tools.context().contains(path))throw new IOException("remote");
            e.remote=false;
            if(!tools.context().contains(path))throw new IOException("lost");
            tools.w.write(path,"print(2)");
            if(tools.context().contains(path))throw new IOException("stale");
            Log.i("YafTest","PASS memory opt-in, schema, account and Telegram isolation, file invalidation");
        }finally{e.prefs.edit().clear().commit();}
    }
    void photoPages()throws Exception{
        if(!getPackageName().endsWith(".lab")||!Build.HARDWARE.startsWith("ranchu")||
            getSharedPreferences("studio",0).contains("oauth")||Engine.live!=null)
            throw new IOException("Fresh emulator lab required");
        ContentResolver cr=getContentResolver();
        android.graphics.Bitmap pixel=android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        pixel.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,data);
        pixel.recycle();
        java.util.List<Uri> created=new java.util.ArrayList<>();
        long base=java.time.LocalDate.of(2017,4,15).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        try{
            for(int i=0;i<50;i++){
                ContentValues values=new ContentValues();
                values.put("_display_name","YafPage"+i+".jpg");
                values.put("mime_type","image/jpeg");
                values.put("relative_path","Pictures/YafPageTests");
                values.put("is_pending",1);
                Uri row=cr.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                if(row==null)throw new IOException("insert fixture");
                created.add(row);
                try(OutputStream file=cr.openOutputStream(row)){file.write(data.toByteArray());}
                try(ParcelFileDescriptor fd=cr.openFileDescriptor(row,"rw")){
                    android.media.ExifInterface exif=new android.media.ExifInterface(fd.getFileDescriptor());
                    String stamp=String.format(java.util.Locale.US,"2017:04:15 12:00:%02d",i);
                    exif.setAttribute("DateTimeOriginal",stamp);
                    exif.setAttribute("DateTime",stamp);
                    exif.saveAttributes();
                }
                values.clear();values.put("datetaken",base+1000L*i);
                values.put("is_pending",0);
                if(cr.update(row,values,null,null)!=1)throw new IOException("publish fixture");
            }
            Log.i("YafTest","50 test photos added");
            Engine e=ui(()->new PhotoContext(this));
            e.prefs=getSharedPreferences("page-test",0);
            e.prefs.edit().putString("project","PageTest").commit();
            e.broker=new CapabilityBroker(e);
            try(MatrixCursor task=new MatrixCursor("id,request,project,scope,model,source,checkpoint,work,thread".split(","))){
                task.addRow(new Object[]{1L,"pages","PageTest","","offline","",null,"",""});
                task.moveToFirst();
                e.job=new TaskStore.Job(task);
            }
            PhoneDisk disk=new PhoneDisk(e,new Workspace(getFilesDir(),"PageTest"));
            String first=null;
            int pos=0;
            for(int offset=0;offset!=-1;offset=(offset==48?-1:offset+12)){
                String rows=disk.list("/photos/2017-04",offset);
                Log.i("YafTest",rows.split("\\n")[0]);
                if(!rows.contains("next="+(offset==48?-1:offset+12)))throw new IOException("wrong offset");
                if(first==null)first=rows.split("\\n")[1].split(" ")[0];
                for(Photos.Card card:Photos.results){
                    if(!card.label.equals("YafPage"+(49-pos)+".jpg"))throw new IOException("order "+pos);
                    pos++;
                }
            }
            if(pos!=50)throw new IOException("count "+pos);
            try(InputStream old=disk.open(new VirtualDisk.Path(first))){if(old.read()!=255)throw new IOException("old handle");}
            Log.i("YafTest","PASS 50 photos over 5 pages in MediaStore, ordered, earlier handle readable");
        }finally{
            Photos.results=java.util.Collections.emptyList();
            for(Uri uri:created)cr.delete(uri,null,null);
            Log.i("YafTest","Removed test pictures");
        }
    }
    // Android provider integration, only on an empty offline emulator. Synthetic calendar only.
    static final class CalendarLab extends Engine {
        CalendarLab(Context c){attachBaseContext(c);}
        @Override void guard()throws InterruptedException{if(Thread.currentThread().isInterrupted())throw new InterruptedException();}
        @Override String waitFor(String text,boolean consent,String raw)throws Exception{
            if(!consent||!text.contains("StudioSynthetic")||!text.contains("Test fixture"))throw new IOException("unexpected prompt");
            return "once";
        }
    }
    void queueFixture()throws Exception{
        MediaSession session=ui(()->new MediaSession(this,"Studio queue test"));
        try{
            java.util.List<MediaSession.QueueItem> items=new java.util.ArrayList<>();
            for(long id:new long[]{11,17,19})items.add(new MediaSession.QueueItem(
                new android.media.MediaDescription.Builder().setMediaId(Long.toString(id)).build(),id));
            session.setQueue(items);
            MediaSession.Callback callback=new MediaSession.Callback(){
                @Override public void onSkipToQueueItem(long id){
                    session.setPlaybackState(new PlaybackState.Builder().setActiveQueueItemId(id)
                        .setActions(PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM)
                        .setState(PlaybackState.STATE_PAUSED,0,0f).build());
                }
            };
            session.setCallback(callback,new Handler(Looper.getMainLooper()));
            callback.onSkipToQueueItem(17);
            MediaController media=session.getController();
            Playback.Port port=new Playback.Port(){
                public Playback.State read()throws Exception{return PlayerAccess.read(media);}
                public void dispatch(int action,long item){media.getTransportControls().skipToQueueItem(item);}
                public void waitForUpdate()throws Exception{Thread.sleep(150);}
            };
            if(Playback.execute(new Playback.Command("next"),port).state.active!=19||
               Playback.execute(new Playback.Command("previous"),port).state.active!=17)
                throw new IOException("wrong Android queue item");
            Log.i("YafTest","PASS Android MediaSession queue 17 -> 19 -> 17 (lab session)");
        }finally{session.release();}
    }
    void deviceTest()throws Exception{
        if(!getPackageName().endsWith(".lab")||!Build.HARDWARE.startsWith("ranchu")||Engine.live!=null||
            getSharedPreferences("studio",0).contains("oauth"))throw new IOException("offline emulator only");
        Engine e=ui(()->new CalendarLab(this));
        e.prefs=getSharedPreferences("calendar-test",0);
        e.prefs.edit().clear().putString("project","DeviceTest").putInt("policy",2).commit();
        e.broker=new CapabilityBroker(e);
        e.store=TaskStore.get(this);
        try(MatrixCursor task=new MatrixCursor("id,request,project,scope,model,source,checkpoint,work,thread".split(","))){
            task.addRow(new Object[]{-35L,"device","DeviceTest","","offline","",null,"",""});
            task.moveToFirst();
            e.job=new TaskStore.Job(task);
        }
        ToolRegistry tools=new ToolRegistry(e);
        JSONArray actions=new JSONObject(tools.invoke("device_actions",new JSONObject())).getJSONArray("background");
        if(actions.length()!=10)throw new IOException("missing routes");
        for(int i=0;i<actions.length();i++){
            JSONObject row=actions.getJSONObject(i);
            if(row.getString("tool").startsWith("calendar")&&row.getBoolean("eligible"))throw new IOException("unexpected access");
        }
        Log.i("YafTest","PASS Android device_actions without a calendar connection");
        queueFixture();
        if(checkSelfPermission(CalendarAccess.WRITE)!=0||checkSelfPermission(CalendarAccess.READ)!=0){
            Log.i("YafTest","SKIP calendar provider, needs lab grants");return;
        }
        ContentResolver cr=getContentResolver();
        String owner="fixture-"+java.util.UUID.randomUUID();
        Uri base=Calendars.CONTENT_URI.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER,"true")
            .appendQueryParameter(Calendars.ACCOUNT_NAME,owner).appendQueryParameter(Calendars.ACCOUNT_TYPE,CalendarContract.ACCOUNT_TYPE_LOCAL).build();
        ContentValues v=new ContentValues();
        v.put(Calendars.ACCOUNT_NAME,owner);v.put(Calendars.ACCOUNT_TYPE,CalendarContract.ACCOUNT_TYPE_LOCAL);
        v.put(Calendars.OWNER_ACCOUNT,owner);v.put(Calendars.NAME,owner);v.put(Calendars.CALENDAR_DISPLAY_NAME,"StudioSynthetic");
        v.put(Calendars.CALENDAR_ACCESS_LEVEL,Calendars.CAL_ACCESS_OWNER);
        v.put(Calendars.VISIBLE,1);v.put(Calendars.SYNC_EVENTS,1);v.put(Calendars.CALENDAR_COLOR,0xff336699);
        CalendarAccess.targets(this);
        Uri item;
        try(ContentProviderClient client=ProviderIO.connect(cr,base)){item=client.insert(base,v);}
        if(item==null)throw new IOException("insert fixture");
        long id=ContentUris.parseId(item);
        try{
            for(CalendarAccess.Target t:CalendarAccess.targets(this))if(t.id==id&&t.label.contains(owner))
                e.prefs.edit().putString(CalendarAccess.key(e.job.project),t.pin).commit();
            JSONObject range=new JSONObject().put("start","2028-04-04T12:00").put("end","2028-04-04T13:00");
            JSONObject add=new JSONObject(range.toString()).put("title","Test fixture");
            if(new JSONObject(tools.invoke("calendar_busy",range)).getJSONArray("busy").length()!=0)throw new IOException("before");
            if(!new JSONObject(tools.invoke("calendar_add",add)).getBoolean("verified")||
                !CalendarAccess.verify(e,e.receipt))throw new IOException("receipt");
            if(new JSONObject(tools.invoke("calendar_busy",range)).getJSONArray("busy").length()!=1)throw new IOException("after");
            try{tools.invoke("calendar_add",add);throw new IOException("duplicate");}
            catch(Cloud.Issue expected){if(!expected.getMessage().contains("занят"))throw expected;}
            e.prefs.edit().remove(CalendarAccess.key(e.job.project)).commit();
            if(CalendarAccess.verify(e,e.receipt))throw new IOException("revoked");
            Log.i("YafTest","PASS Android CalendarContract insert, busy, duplicate and disconnect (scripted approval)");
        }finally{
            e.prefs.edit().clear().commit();
            try(ContentProviderClient client=ProviderIO.connect(cr,base)){
                if(client.delete(ContentUris.withAppendedId(base,id),null,null)!=1)throw new IOException("cleanup");
            }
            Log.i("YafTest","PASS synthetic calendar removed");
        }
    }
    final java.util.concurrent.BlockingQueue<Intent> grants=new java.util.concurrent.ArrayBlockingQueue<>(1);
    protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==521&&result==RESULT_OK&&data!=null)grants.offer(data);
    }
    static final class PartnerLab extends Engine {
        PartnerLab(Context c){attachBaseContext(c);}
        @Override void guard()throws InterruptedException{if(Thread.currentThread().isInterrupted())throw new InterruptedException();}
        @Override String waitFor(String text,boolean consent,String raw)throws Exception{
            if(consent&&text.contains("local.yaf.fixture.docs")&&text.contains("SHA-256"))return "once";
            if(consent&&raw.equals("local.yaf.fixture/local.yaf.fixture.Partner$Screen")&&text.endsWith("study"))return "launch";
            throw new IOException("unexpected permission");
        }
    }
    void partnerTest()throws Exception{
        if(!getPackageName().endsWith(".lab")||!Build.HARDWARE.startsWith("ranchu")||Engine.live!=null||
            getSharedPreferences("studio",0).contains("oauth"))throw new IOException("offline emulator only");
        String pkg="local.yaf.fixture",project="Partner"+System.currentTimeMillis();
        if(getPackageManager().getApplicationInfo(pkg,0).uid==getApplicationInfo().uid)throw new IOException("UID");
        Engine e=ui(()->new PartnerLab(this));
        e.prefs=getSharedPreferences("partner-test",0);
        e.prefs.edit().clear().putString("project",project).putInt("policy",2).putBoolean("allow/projectContext",true).commit();
        e.broker=new CapabilityBroker(e);e.store=TaskStore.get(this);
        try(MatrixCursor task=new MatrixCursor("id,request,project,scope,model,source,checkpoint,work,thread".split(","))){
            task.addRow(new Object[]{-36L,"partner",project,"","offline","",null,"",""});
            task.moveToFirst();e.job=new TaskStore.Job(task);
        }
        ToolRegistry tools=new ToolRegistry(e);
        ui(()->{startActivityForResult(new Intent().setClassName(pkg,pkg+".Partner$Screen"),521);return true;});
        Intent data=grants.poll(120,java.util.concurrent.TimeUnit.SECONDS);
        if(data==null)throw new IOException("missing partner result");
        Uri a=data.getData(),b=data.getClipData().getItemAt(0).getUri();
        if(!"local.yaf.fixture.docs".equals(a.getAuthority())||!"local.yaf.fixture.docs".equals(b.getAuthority()))throw new IOException("wrong grant");
        ContentResolver cr=getContentResolver();
        cr.takePersistableUriPermission(a,3);cr.takePersistableUriPermission(b,3);
        try{
            String in=AppFolders.bind(e,e.prefs,project,a,"Input"),out=AppFolders.bind(e,e.prefs,project,b,"Output");
            e.prefs.edit().putBoolean("allow/"+AppFolders.prefix(project)+in+"/in",true).commit();
            JSONArray catalog=new JSONArray(tools.invoke("app_folders",new JSONObject()));
            if(catalog.length()!=2||!catalog.getJSONObject(0).getBoolean("autoRead")||catalog.getJSONObject(1).getBoolean("autoRead")||
                AppFolders.all(e.prefs,"Other").size()!=0)throw new IOException("scope");
            if(new JSONObject(tools.invoke("device_actions",new JSONObject())).getJSONArray("background").length()!=14)throw new IOException("catalog");
            Log.i("YafTest","PASS two persisted trees, separate provider UID, project and Auto isolation");
            JSONObject find=new JSONObject().put("folder",in).put("query","source").put("offset","0");
            if(!tools.invoke("app_files",find).contains("source.txt"))throw new IOException("listing");
            tools.invoke("app_import",new JSONObject().put("folder",in).put("path","source.txt"));
            if(tools.automaticFolder==null||tools.w.files().size()!=1||!tools.w.read(tools.w.files().iterator().next()).equals("42"))
                throw new IOException("import");
            Log.i("YafTest","PASS app_files -> app_import -> verified workspace copy 42");
            tools.w.write("answer.txt","84");
            JSONObject send=new JSONObject().put("folder",out).put("path","/work/answer.txt").put("name","result-"+System.currentTimeMillis()+".txt");
            tools.invoke("app_export",send);
            if(!new ArtifactLedger(e.getNoBackupFilesDir(),e.job.id).verify(e.receipt,"app_export",src->cr.openInputStream(Uri.parse(src)),e::guard))
                throw new IOException("readback");
            try{tools.invoke("app_export",send);throw new IOException("collision accepted");}catch(Cloud.Issue expected){
                if(!expected.getMessage().contains("занято"))throw expected;
            }
            Log.i("YafTest","PASS external provider write, scripted approval, SHA-256 readback, duplicate rejected");
            cr.releasePersistableUriPermission(a,3);
            try{tools.invoke("app_files",find);throw new IOException("grant reused");}catch(Cloud.Issue expected){}
            if(AppFolders.get(e,out).access(e)==0)throw new IOException("wrong grant released");
            Log.i("YafTest","PASS revoked input denied, independent output still connected");
        }finally{
            for(Uri u:new Uri[]{a,b})try{cr.releasePersistableUriPermission(u,3);}catch(SecurityException ignore){}
        }
        String handler=TextExchange.handlers(this,pkg).getJSONObject(0).getString("handler");
        ui(()->{startActivity(new Intent(this,Desk.class));return true;});
        for(int i=0;i<240&&Desk.visible==null;i++)Thread.sleep(500);
        Thread.sleep(1000);
        tools.invoke("process_text",new JSONObject().put("handler",handler).put("text","study").put("destination","reply.txt"));
        if(!tools.w.read("reply.txt").equals("STUDY"))throw new IOException("text response");
        Log.i("YafTest","PASS ACTION_PROCESS_TEXT via Desk, scripted launch approval, separate UID, saved and read STUDY");
    }
    public void onCreate(Bundle b){
        super.onCreate(b);
        if(b!=null)return;
        new Thread(()->{
            try{
                Engine.channels(this);
                if("partner".equals(getIntent().getStringExtra("suite"))){partnerTest();return;}
                if("device".equals(getIntent().getStringExtra("suite"))){deviceTest();return;}
                if("runtime".equals(getIntent().getStringExtra("suite"))){
                    if(!getPackageName().endsWith(".lab")||!Build.HARDWARE.startsWith("ranchu"))throw new IOException();
                    for(boolean py:new boolean[]{false,true}){
                        LocalProgram.Result result=Sandbox.execute(this,RuntimeProbe.code(py),py);
                        Log.i("YafTest","PASS "+RuntimeProbe.report(py,result));
                    }
                    memory();
                    return;
                }
                if("memory".equals(getIntent().getStringExtra("suite"))){memory();return;}
                if("pages".equals(getIntent().getStringExtra("suite"))){photoPages();return;}
                if("theme".equals(getIntent().getStringExtra("suite"))){
                    SharedPreferences prefs=getSharedPreferences("studio",0);
                    if(prefs.contains("oauth")||Engine.live!=null||!getPackageName().endsWith(".lab"))
                        throw new IOException("Fresh offline lab required");
                    String project="Palette"+System.currentTimeMillis();
                    prefs.edit().putString("project",project).remove("tree").putInt("policy",2).commit();
                    android.content.pm.ApplicationInfo fixture=getPackageManager().getApplicationInfo("local.yaf.fixture.colors",0);
                    File src=new File(fixture.publicSourceDir);
                    String hash=ApkPatch.sha(src);
                    try(java.util.zip.ZipFile base=new java.util.zip.ZipFile(src)){
                        ApkPalette table=ApkPalette.read(base);
                        String view=LayoutMap.inspect(getPackageManager().getResourcesForApplication(fixture),table,"example",0);
                        JSONObject node=new JSONObject(view).getJSONArray("nodes").getJSONObject(0);
                        if(!"color/surface_test".equals(node.getString("background")))throw new IOException("layout");
                        Log.i("YafTest","PASS static XML background mapping");
                    }
                    JSONArray edits=new JSONArray().put(new JSONObject().put("name","surface_test").put("mode","default")
                        .put("from","#FF112233").put("to","#15775C"));
                    String task="/apk_theme Yaf Palette Fixture\n"+hash+"\n"+edits;
                    Log.i("YafTest","Starting name resolution + theme build");
                    startForegroundService(new Intent(this,Engine.class).putExtra("task",task));
                    String receipt=null;
                    for(int i=0;i<360;i++){
                        Thread.sleep(500);
                        for(String key:prefs.getAll().keySet())if(key.startsWith("apkBuild/"+project+"/"))receipt=prefs.getString(key,null);
                        if(receipt!=null)break;
                        if(i>80&&!Engine.busy)break;
                        if(!Engine.question.isEmpty())throw new IOException("unexpected permission");
                    }
                    if(receipt==null)throw new IOException("no receipt "+Engine.history());
                    JSONObject result=new JSONObject(receipt);
                    Workspace w=new Workspace(getFilesDir(),project);
                    JSONArray parts=result.getJSONArray("parts");
                    if(parts.length()!=2||!result.getBoolean("signed")||!ApkPatch.sha(src).equals(hash))throw new IOException("package set");
                    try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(Workspace.safe(w.root,result.getString("output")).toFile())){
                        boolean found=false;
                        for(ApkPalette.Color color:ApkPalette.read(zip).colors)if(color.name.equals("surface_test")&&color.mode.equals("default"))
                            found=color.original==0xff15775c;
                        if(!found)throw new IOException("color");
                    }
                    for(int i=0;i<parts.length();i++)java.nio.file.Files.copy(Workspace.safe(w.root,parts.getString(i)),
                        new File(getCacheDir(),"part"+i+".apk").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    Log.i("YafTest","PASS theme via Engine, two signed APKs, unchanged original");
                    return;
                }
                if("apk".equals(getIntent().getStringExtra("suite"))){
                    File temp=java.nio.file.Files.createTempDirectory(getCacheDir().toPath(),"apk-test").toFile();
                    try{
                        Workspace w=new Workspace(temp,"App");
                        java.nio.file.Files.copy(new File(getApplicationInfo().publicSourceDir).toPath(),w.root.resolve("base.apk"));
                        JSONObject query=new JSONObject().put("query",".png").put("offset","0");
                        String list=ApkResources.run(w,"apk_list","base.apk",query,ApkTools::image);
                        String entry=new JSONObject(list).getJSONArray("resources").getJSONObject(0).getString("entry");
                        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(24,24,android.graphics.Bitmap.Config.ARGB_8888);
                        bitmap.eraseColor(0xff226688);
                        try(OutputStream out=new FileOutputStream(w.root.resolve("blue.png").toFile())){
                            if(!bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))throw new IOException("png");
                        }finally{bitmap.recycle();}
                        byte[] tinted=ApkStyle.tint(java.nio.file.Files.readAllBytes(w.root.resolve("blue.png")),0xffcc4411);
                        android.graphics.Bitmap decoded=android.graphics.BitmapFactory.decodeByteArray(tinted,0,tinted.length);
                        if(decoded==null||decoded.getPixel(0,0)!=0xffcc4411)throw new IOException("tint");
                        decoded.recycle();
                        JSONObject params=new JSONObject().put("entry",entry).put("source","blue.png").put("destination","new.apk");
                        ApkResources.run(w,"apk_customize","base.apk",params,ApkTools::image);
                        ApkResources.run(w,"apk_extract","new.apk",params.put("destination","test.png"),ApkTools::image);
                        if(!java.util.Arrays.equals(java.nio.file.Files.readAllBytes(w.root.resolve("test.png")),
                            java.nio.file.Files.readAllBytes(w.root.resolve("blue.png"))))throw new IOException("readback");
                        Log.i("YafTest","PASS APK resource copy");
                    }finally{
                        try(java.util.stream.Stream<java.nio.file.Path> paths=java.nio.file.Files.walk(temp.toPath())){
                            paths.sorted(java.util.Comparator.reverseOrder()).forEach(path->path.toFile().delete());
                        }
                    }
                    return;
                }
                if("agent".equals(getIntent().getStringExtra("suite"))){recoveryTest();return;}
                if("wasm".equals(getIntent().getStringExtra("suite"))){
                    byte[] module=android.util.Base64.decode("AGFzbQEAAAABBQFgAAF/AwIBAAcHAQNydW4AAAoJAQcAQQZBB2wL",android.util.Base64.DEFAULT);
                    LocalProgram.Result report=Sandbox.executeBytes(this,module,4);
                    if(report.code!=0||!report.text.equals("42"))throw new IOException(report.report());
                    byte[] mul=android.util.Base64.decode("AGFzbQEAAAABBwFgAn9/AX8DAgEABwcBA3J1bgAACgkBBwAgACABbAs=",android.util.Base64.DEFAULT);
                    report=Sandbox.executeBytes(this,mul,4,new int[]{-6,7});
                    if(report.code!=0||!report.text.equals("-42"))throw new IOException(report.report());
                    if(Sandbox.executeBytes(this,mul,4).code==0)throw new IOException("missing arguments accepted");
                    String checks=ComputeDiagnostics.run(job->Sandbox.executeJob(this,job));
                    Log.i("YafTest",checks);
                    Workspace scratch=new Workspace(getFilesDir(),"VerifyBatch");
                    String saved=ComputeJob.publish(scratch,"result.tsv","x\t2\nx\t3");
                    if(!StreamFilter.run(scratch,"result.tsv","column 2 | sum").equals("5"))throw new IOException(saved);
                    Log.i("YafTest","PASS isolated WAMR 1024, x86-64 echo, stream");
                    return;
                }
                if("curve".equals(getIntent().getStringExtra("suite"))){curveTest();return;}
                if("slides".equals(getIntent().getStringExtra("suite"))){slideshowTest();return;}
                if("python".equals(getIntent().getStringExtra("suite"))){
                    LocalProgram.Result total=Sandbox.execute(this,"print(sum([n*n for n in range(10)]))",true);
                    if(total.code!=0||!total.text.trim().equals("285"))throw new IOException(total.report());
                    for(String code:new String[]{"import socket","open('/proc/self/status')","import os"}){
                        if(Sandbox.execute(this,code,true).code!=1)throw new IOException("isolation");
                    }
                    if(Sandbox.execute(this,"while True: pass",true).code!=124)throw new IOException("timeout");
                    if(!Sandbox.execute(this,"print(6*7)",false).text.trim().equals("42"))throw new IOException("JS");
                    Log.i("YafTest","PASS isolated MicroPython, denied modules and open, timeout, fresh QuickJS");
                    return;
                }
                if("background_agent".equals(getIntent().getStringExtra("suite"))){
                    if(!getPackageName().endsWith(".lab")||!Build.HARDWARE.startsWith("ranchu"))throw new IOException("offline emulator only");
                    agentTest();return;
                }
                if("web".equals(getIntent().getStringExtra("suite"))){webTest();return;}
                if("chat".equals(getIntent().getStringExtra("suite"))){chatTest();return;}
                if("diagnostics".equals(getIntent().getStringExtra("suite"))){
                    String pkg="com.android.settings",project="Reports"+System.currentTimeMillis();
                    SharedPreferences prefs=getSharedPreferences("studio",0);
                    prefs.edit().putInt("policy",0).remove("tree").putString("project",project).commit();
                    JSONObject data=AppReport.snapshot(this,AppReport.resolve(this,pkg));
                    if(!pkg.equals(data.getString("package"))||data.getJSONArray("currentSignerSha256").length()==0||
                       data.getJSONObject("device").getInt("androidApi")!=Build.VERSION.SDK_INT||
                       !AppReport.describe(data).contains(pkg))throw new IOException("report");
                    String key=TaskSpace.create(getFilesDir(),project,"");
                    Workspace w=TaskSpace.open(getFilesDir(),key);
                    AppFacts.attach(w,data.toString(2));
                    if(!new JSONObject(w.read("app-report.json")).getString("package").equals(pkg))throw new IOException("copy");
                    try{AppFacts.attach(w,data.toString(2));throw new IOException("overwritten");}
                    catch(IOException expected){if(!"report collision".equals(expected.getMessage()))throw expected;}
                    try(FileOutputStream file=openFileOutput("diagnostics.json",MODE_PRIVATE)){
                        file.write(w.read("app-report.json").getBytes("UTF-8"));
                    }
                    Log.i("YafTest","PASS native package report, signer, summary, protected attachment");
                    for(String command:new String[]{"/inspect "+pkg,"/app_support "+pkg+"\napplication/pdf"})
                        startForegroundService(new Intent(this,Engine.class).putExtra("task",command));
                    for(int i=0;i<600;i++){
                        Thread.sleep(500);
                        if(!Engine.question.isEmpty())throw new IOException("unexpected approval");
                        if(!Engine.busy&&Engine.history().contains("app_support"))break;
                    }
                    String history=Engine.history();
                    Log.i("YafTest",history);
                    if(!history.contains("visibleIntentMatches")||!history.contains("PackageManager default matches only"))
                        throw new IOException("queue");
                    Log.i("YafTest","PASS read-only queue, inspect + app_support");
                    return;
                }
                if("workspace".equals(getIntent().getStringExtra("suite"))){
                    String project="Private"+System.currentTimeMillis();
                    Workspace parent=new Workspace(getFilesDir(),project);
                    parent.write("data.csv","2,3,7");
                    parent.write("never.txt","PRIVATE_MARKER");
                    String key=TaskSpace.create(getFilesDir(),project,"data.csv");
                    SharedPreferences prefs=getSharedPreferences("studio",0);
                    if(prefs.contains("oauth"))throw new IOException("Lab requires signed-out device");
                    // Local fixture marker, never used for inference. Scripted overrides provider().
                    prefs.edit().putString("oauth","lab").putInt("policy",2).remove("tree")
                        .putString("project",project).commit();
                    try{
                        startForegroundService(new Intent(this,Scripted.class).setAction("workspace")
                            .putExtra("work",key).putExtra("project",project).putExtra("task","Compute product"));
                        boolean background=false;
                        for(int i=0;i<600;i++){
                            Thread.sleep(500);
                            if(Engine.busy&&!background){
                                background=true;
                                runOnUiThread(()->startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)));
                            }
                            if(!Engine.question.isEmpty())throw new IOException("unexpected approval");
                            if(!Engine.busy&&Engine.history().contains("Compute product"))break;
                        }
                        String log=Engine.history();
                        Log.i("YafTest",log);
                        Workspace child=TaskSpace.open(getFilesDir(),key);
                        if(!log.contains("TASK PASS")||log.contains("PRIVATE_MARKER")||!log.contains("Локальный ZIP")||
                           !child.read("product.txt").trim().equals("42")||parent.files().size()!=2)
                            throw new IOException("task verification failed");
                        Log.i("YafTest","PASS task scope, no extra approvals, output 42, original intact, ZIP");
                    }finally{prefs.edit().remove("oauth").commit();}
                    return;
                }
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
        @Override okhttp3.OkHttpClient webClient(){
            return Transfers.client.newBuilder().addInterceptor(chain->{
                String path=chain.request().url().encodedPath();
                boolean text=path.equals("/report.txt");
                String body=path.equals("/html/")?"<title>Search</title><a class='result__a' href='https://fixture.invalid/docs'>Documents</a>":
                    path.equals("/docs")?"<title>Quarterly</title><a href='https://cdn.invalid/report.txt'>Report</a>":text?BODY:null;
                if(body==null)throw new IOException("invalid path");
                return new okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                    .message("test").code(200).header("Content-Type",text?"text/plain":"text/html")
                    .body(okhttp3.ResponseBody.create(body.getBytes("UTF-8"),null)).build();
            }).build();
        }
        String id(String pattern,String value)throws Exception{
            java.util.regex.Matcher m=java.util.regex.Pattern.compile(pattern).matcher(value);
            if(!m.find())throw new IOException("missing observation "+value);
            return m.group(1);
        }
        String document;
        JSONArray webTurn(int n,JSONArray history)throws Exception{
            if(n==0){
                for(int i=0;i<180&&!background;i++)Thread.sleep(500);
                if(!background)throw new IOException("not in background");
                return call(n,"web_search","query","Quarterly official");
            }
            JSONObject observation=new JSONObject(history.getJSONObject(history.length()-1).getString("output"));
            if(!observation.optBoolean("ok"))throw new Cloud.Issue("Probe error "+observation);
            String value=observation.getString("result");
            switch(n){
                case 1:return call(n,"web_follow","link",id("([a-f0-9]{8}-1)  Documents",value));
                case 2:
                    document=id("Страница ([a-f0-9]{8})",value);
                    return call(n,"web_save","page",document,"path","page.txt");
                case 3:return call(n,"web_find","page",document,"query","report.txt");
                case 4:return call(n,"web_download","link",id("([a-f0-9]{8}-1)  Report",value));
                case 5:return call(n,"read","path",id("(inbox/[^ ]+/report.txt)",value));
                case 6:
                    if(!BODY.equals(value))break;
                    return new JSONArray().put(new JSONObject().put("type","message").put("content",
                        new JSONArray().put(new JSONObject().put("text","WEB COMPLETE"))));
            }
            throw new IOException("wrong observation");
        }
        int agentStep;
        JSONArray agentTurn(JSONArray history,JSONArray tools)throws Exception{
            int n=agentStep++;
            if(n==0){
                for(int i=0;i<240&&!background;i++)Thread.sleep(500);
                if(!background||!tools.toString().contains("androidApi")||!tools.toString().contains("apply_program"))throw new IOException("runtime");
                return call(1,"environment").put(call(2,"tree").getJSONObject(0));
            }
            JSONObject out=new JSONObject(history.getJSONObject(history.length()-1).getString("output"));
            String value=out.optString("result");
            if(n==5){
                if(out.optBoolean("ok")||out.optString("error").isEmpty()||out.optString("error").contains("withheld"))
                    throw new IOException("expected a local file error");
                Log.i("YafTest","Observed local fs_run error without a prompt, correcting input");
                return call(6,"fs_run","program","/work/tools/sum.js","paths","/work/left.csv|/work/right.csv","destination","/work/sum.txt");
            }
            if(!out.optBoolean("ok"))throw new Cloud.Issue("Probe error "+out);
            switch(n){
                case 1:
                    if(!value.contains("left.csv")||!value.contains("right.csv"))break;
                    return call(3,"write","path","tools/sum.js","text","print(Object.values(input).join(',').split(',').map(Number).reduce((a,b)=>a+b,0))");
                case 2:throw new java.net.ConnectException("test");
                case 3:return call(4,"fs_list","path","/work/tools","offset","0");
                case 4:
                    if(!value.contains("tools/sum.js"))break;
                    return call(5,"fs_run","program","/work/tools/sum.js","paths","/work/left.csv|/work/missing.csv","destination","/work/sum.txt");
                case 6:return call(7,"read","path","sum.txt");
                case 7:
                    if(!value.trim().equals("42"))break;
                    return new JSONArray().put(new JSONObject().put("type","message").put("content",
                        new JSONArray().put(new JSONObject().put("text","AGENT COMPLETE"))));
            }
            throw new IOException("unexpected result");
        }
        AgentOrchestrator.Provider provider(){
            return (model,history,tools)->{
                if(job.request.contains("Проверка кривой")){
                    int step=agentStep++;
                    if(step==0)return call(step,"outcomes","kinds","image");
                    if(step==1)return call(step,"photo_filter","path","source.png","program","tools/invert.py");
                    Delivery d=new Delivery(history,(key,tool)->new ArtifactLedger(getNoBackupFilesDir(),job.id).verify(key,tool,source->getContentResolver().openInputStream(Uri.parse(source)),this::guard));
                    if(d.invalidReceipt||!d.missing().isEmpty())throw new IOException("curve receipt");
                    return new JSONArray("[{type:message,content:[{text:'CURVE COMPLETE'}]}]");
                }
                if(job.request.contains("Проверка слайдов")){
                    int step=agentStep++;
                    if(step==0){
                        for(int i=0;i<100&&!background;i++)Thread.sleep(300);
                        if(!background)throw new IOException("not in background");
                        return call(step,"outcomes","kinds","video|soundtrack");
                    }
                    if(step==1)return call(step,"routes","paths","0.png|1.png|2.png|pulse.wav");
                    if(step==2)return new JSONArray("[{type:message,content:[{text:'intermediate'}]}]");
                    if(step==3){
                        if(!history.getJSONObject(history.length()-1).optString("content").startsWith(Delivery.REVIEW))throw new IOException("review");
                        return call(step,"slideshow","paths","0.png|1.png|2.png","seconds","6","audio","pulse.wav","title","");
                    }
                    if(!new Delivery(history,(key,tool)->new ArtifactLedger(getNoBackupFilesDir(),job.id).verify(key,tool,source->getContentResolver().openInputStream(Uri.parse(source)),this::guard)).missing().isEmpty())throw new IOException("missing video or audio");
                    return new JSONArray("[{type:message,content:[{text:'SLIDES COMPLETE'}]}]");
                }
                if(job.request.contains("обоих CSV"))return agentTurn(history,tools);
                int n=history.length()/2;
                if(job.request.contains("материалы Quarterly")){
                    if(history.getJSONObject(history.length()-1).optString("content").startsWith(Delivery.REVIEW))
                        return new JSONArray("[{type:message,content:[{text:'WEB COMPLETE'}]}]");
                    return webTurn(n,history);
                }
                if(!job.work.isEmpty()){
                    if(n==0){
                        JSONArray schema=tools.getJSONObject(0).getJSONArray("tools");
                        for(int k=0;k<schema.length();k++)
                            if(!TaskSpace.allows(schema.getJSONObject(k).getString("name")))throw new IOException("schema");
                        return call(n,"tree");
                    }
                    JSONObject prev=new JSONObject(history.getJSONObject(history.length()-1).getString("output"));
                    String value=prev.optString("result");
                    if(!prev.optBoolean("ok"))throw new Cloud.Issue("Probe error "+prev);
                    if(n==1&&value.trim().equals("data.csv"))
                        return call(n,"transform","paths","data.csv","destination","product.txt","code",
                            "print(input['data.csv'].split(',').map(Number).reduce((a,b)=>a*b));");
                    if(n==2)return call(n,"read","path","product.txt");
                    if(n==3&&value.trim().equals("42"))
                        return new JSONArray().put(new JSONObject().put("type","message").put("content",
                            new JSONArray().put(new JSONObject().put("text","TASK PASS"))));
                    throw new Cloud.Issue("Unexpected fixture value");
                }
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
            if(p.length==2&&"demo.zip".equals(u.getLastPathSegment())){
                c.addRow(new Object[]{"demo.zip",new File(getContext().getFilesDir(),"demo.zip").length()});return c;
            }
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
