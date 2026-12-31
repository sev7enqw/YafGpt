package local.yaf.studio;

import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.text.SpannableString;
import android.text.style.*;
import androidx.media3.common.*;
import androidx.media3.effect.*;
import androidx.media3.transformer.*;
import java.util.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

final class Movie {
    static TextOverlay label(String text,float y){
        SpannableString span=new SpannableString(text);
        span.setSpan(new ForegroundColorSpan(0xffffffff),0,text.length(),0);
        span.setSpan(new BackgroundColorSpan(0xaa000000),0,text.length(),0);
        return TextOverlay.createStaticTextOverlay(span,new OverlaySettings.Builder()
            .setBackgroundFrameAnchor(0,y).setScale(.7f,.7f).build());
    }
    static String render(Engine e,List<Uri> clips,String title,String captions)throws Exception{
        String[] subs=captions.split("\\|",-1);
        if(clips.size()!=3||subs.length!=3||title.length()>64)throw new Cloud.Issue("Нужны три клипа и три подписи через |.");
        List<EditedMediaItem> items=new ArrayList<>();
        boolean audio=true;
        int longest=0;
        for(int i=0;i<3;i++){
            e.guard();
            Uri uri=clips.get(i);
            MediaMetadataRetriever r=new MediaMetadataRetriever();
            try{
                r.setDataSource(e,uri);
                if(Long.parseLong(r.extractMetadata(9))<10000||r.extractMetadata(17)==null)
                    throw new Cloud.Issue("Каждый клип должен содержать минимум 10 секунд видео.");
                int width=Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                int height=Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                longest=Math.max(longest,Math.max(width,height));
                audio&=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)!=null;
            }finally{r.release();}
        }
        int width=longest<=320?320:longest<=640?640:longest<=960?960:1280;
        int height=width*9/16;
        e.record("Media3 • "+width+"×"+height+" • 3 × 10 с");
        e.state("Подготовка монтажа");
        for(int i=0;i<clips.size();i++){
            Uri uri=clips.get(i);
            MediaItem item=new MediaItem.Builder().setUri(uri).setClippingConfiguration(
                new MediaItem.ClippingConfiguration.Builder().setEndPositionMs(10000).build()).build();
            List<TextureOverlay> layers=new ArrayList<>();
            if(i==0&&!title.isEmpty())layers.add(label(title,.68f));
            if(subs[i].length()>90)throw new IllegalArgumentException();
            if(!subs[i].isEmpty())layers.add(label(subs[i],-.7f));
            List<Effect> effects=new ArrayList<>();
            effects.add(Presentation.createForWidthAndHeight(width,height,Presentation.LAYOUT_SCALE_TO_FIT));
            if(!layers.isEmpty())effects.add(new OverlayEffect(layers));
            items.add(new EditedMediaItem.Builder(item).setEffects(new Effects(Collections.emptyList(),effects)).build());
        }
        Composition composition=new Composition.Builder(new EditedMediaItemSequence.Builder(items).build()).build();
        File file=File.createTempFile("movie-",".mp4",e.getCacheDir());
        HandlerThread thread=new HandlerThread("StudioTransformer");
        thread.start();
        Handler h=new Handler(thread.getLooper());
        CountDownLatch done=new CountDownLatch(1);
        AtomicReference<Exception> error=new AtomicReference<>();
        AtomicReference<Transformer> active=new AtomicReference<>();
        try{
            h.post(()->{
                try{
                    Transformer t=new Transformer.Builder(e).setLooper(thread.getLooper())
                        .setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .addListener(new Transformer.Listener(){
                            public void onCompleted(Composition c,ExportResult r){done.countDown();}
                            public void onError(Composition c,ExportResult r,ExportException ex){error.set(ex);done.countDown();}
                        }).build();
                    active.set(t);
                    t.start(composition,file.getPath());
                }catch(Exception ex){error.set(ex);done.countDown();}
            });
            long start=SystemClock.elapsedRealtime();
            while(!done.await(1,TimeUnit.SECONDS)){
                e.guard();
                if(SystemClock.elapsedRealtime()-start>1800000)throw new Cloud.Issue("Истекло время монтажа.");
                h.post(()->{
                    if(done.getCount()==0||active.get()==null)return;
                    ProgressHolder p=new ProgressHolder();
                    if(active.get().getProgress(p)==Transformer.PROGRESS_STATE_AVAILABLE)e.state("Монтаж • "+p.progress+"%");
                });
            }
            if(error.get()!=null){
                Exception ex=error.get();
                String detail=ex instanceof ExportException?((ExportException)ex).getErrorCodeName():ex.getClass().getSimpleName();
                throw new Cloud.Issue("Media3 • "+detail+". Проверь кодеки и исходники.");
            }
            e.guard();
            e.state("Проверяю видео");
            Media.verify(file.getPath(),30000000L,audio?Boolean.TRUE:null);
            e.record("MP4 проверен • "+file.length()+" Б • монтаж "+(SystemClock.elapsedRealtime()-start)/1000+" с");
            e.state("Сохраняю видео");
            return Artifacts.publish(e,"mp4","video/mp4",out->{
                try(InputStream in=new FileInputStream(file)){Workspace.copy(in,out,1L<<30);}
            });
        }finally{
            h.post(()->{
                try{if(done.getCount()!=0&&active.get()!=null)active.get().cancel();}
                finally{file.delete();thread.quitSafely();}
            });
            thread.join(5000);
        }
    }
}
