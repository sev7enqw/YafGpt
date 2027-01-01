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
        int seconds=Delivery.movieSeconds(clips.size());
        if(subs.length!=clips.size()||title.length()>64)throw new Cloud.Issue("Нужна одна подпись на клип через | и заголовок до 64 символов.");
        List<EditedMediaItem> items=new ArrayList<>();
        boolean audio=true;
        int longest=0;
        for(int i=0;i<clips.size();i++){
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
        e.record("Media3 • "+width+"×"+height+" • "+clips.size()+" × 10 с");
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
        return export(e,composition,seconds*1000000L,audio?Boolean.TRUE:null);
    }
    static String slideshow(Engine e,Workspace w,String paths,String seconds,String audio,String title)throws Exception{
        String[] names=paths.split("[|]",-1);
        int duration;
        try{duration=Delivery.duration(seconds,names.length);}
        catch(IllegalArgumentException ex){throw new Cloud.Issue("Нужно 1–12 изображений и 2–60 секунд, минимум секунда на фото.");}
        if(title.length()>64)throw new Cloud.Issue("Заголовок до 64 символов.");
        List<EditedMediaItem> frames=new ArrayList<>();
        int width=1280,height=720;
        for(int i=0;i<names.length;i++){
            e.guard();
            File file=Inbox.file(w,names[i]);
            android.graphics.BitmapFactory.Options info=new android.graphics.BitmapFactory.Options();
            info.inJustDecodeBounds=true;
            android.graphics.BitmapFactory.decodeFile(file.getPath(),info);
            if(info.outWidth<1||info.outHeight<1||(long)info.outWidth*info.outHeight>24000000L||
                info.outMimeType==null||!info.outMimeType.matches("image/(jpeg|png|webp)"))
                throw new Cloud.Issue("Нужны JPEG, PNG или WebP до 24 Мп. Проверь файл "+(i+1));
            if(i==0&&info.outHeight>info.outWidth){width=720;height=1280;}
            int ms=duration*(i+1)/names.length-duration*i/names.length;
            MediaItem image=new MediaItem.Builder().setUri(Uri.fromFile(file)).setMimeType(info.outMimeType)
                .setImageDurationMs(ms).build();
            List<Effect> effects=new ArrayList<>();
            effects.add(Presentation.createForWidthAndHeight(width,height,Presentation.LAYOUT_SCALE_TO_FIT));
            if(i==0&&!title.isEmpty())effects.add(new OverlayEffect(Collections.singletonList(label(title,.68f))));
            frames.add(new EditedMediaItem.Builder(image).setDurationUs(ms*1000L).setFrameRate(30)
                .setEffects(new Effects(Collections.emptyList(),effects)).build());
        }
        e.record("Media3 • "+frames.size()+" фото • "+seconds+" с • "+(audio.isEmpty()?"без звука":"внешняя дорожка"));
        return compose(e,w,frames,duration,audio);
    }
    static String cut(Engine e,Workspace w,String paths,String ranges,String audio,String title)throws Exception{
        if(audio.equals("-"))audio="";
        if(title.equals("-"))title="";
        if(title.length()>64)throw new Cloud.Issue("Заголовок до 64 символов.");
        String[] names=paths.split("[|]",-1);
        int[][] cuts;
        try{cuts=Delivery.cuts(ranges,names.length);}
        catch(IllegalArgumentException ex){throw new Cloud.Issue("Укажи для каждого файла начало-конец в мс. От 250 мс на отрезок, до 120 отрезков и 120 с вместе.");}
        int duration=0,width=1280,height=720;
        List<EditedMediaItem> items=new ArrayList<>();
        for(int i=0;i<names.length;i++){
            e.guard();
            File file=Inbox.file(w,names[i]);
            MediaMetadataRetriever r=new MediaMetadataRetriever();
            try{
                r.setDataSource(file.getPath());
                if(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)==null||
                    Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))<cuts[i][1])
                    throw new Cloud.Issue("Нет видео или отрезок выходит за конец файла "+(i+1));
                if(i==0){
                    String rotation=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                    boolean vertical=Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))<
                        Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                    if(vertical^("90".equals(rotation)||"270".equals(rotation))){width=720;height=1280;}
                }
            }catch(RuntimeException invalid){throw new Cloud.Issue("Не удалось прочитать видео "+(i+1));}
            finally{r.release();}
            duration+=cuts[i][1]-cuts[i][0];
            MediaItem item=new MediaItem.Builder().setUri(Uri.fromFile(file)).setClippingConfiguration(
                new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(cuts[i][0]).setEndPositionMs(cuts[i][1]).build()).build();
            List<Effect> effects=new ArrayList<>();
            effects.add(Presentation.createForWidthAndHeight(width,height,Presentation.LAYOUT_SCALE_TO_FIT));
            if(i==0&&!title.isEmpty())effects.add(new OverlayEffect(Collections.singletonList(label(title,.68f))));
            items.add(new EditedMediaItem.Builder(item).setRemoveAudio(true).setEffects(new Effects(Collections.emptyList(),effects)).build());
        }
        e.record("Media3 • "+items.size()+" отрезков • "+duration+" мс");
        return compose(e,w,items,duration,audio);
    }
    private static String compose(Engine e,Workspace w,List<EditedMediaItem> frames,int duration,String audio)throws Exception{
        List<EditedMediaItemSequence> layers=new ArrayList<>();
        layers.add(new EditedMediaItemSequence.Builder(frames).build());
        if(!audio.isEmpty()){
            File track=Inbox.file(w,audio);
            MediaMetadataRetriever r=new MediaMetadataRetriever();
            try{
                r.setDataSource(track.getPath());
                if(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)==null||
                    Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))<duration)
                    throw new Cloud.Issue("Для этого ролика нужна аудиодорожка минимум "+(duration/1000.0)+" с.");
            }catch(RuntimeException invalid){throw new Cloud.Issue("Не удалось прочитать аудиодорожку.");}
            finally{r.release();}
            MediaItem source=new MediaItem.Builder().setUri(Uri.fromFile(track)).setClippingConfiguration(
                new MediaItem.ClippingConfiguration.Builder().setEndPositionMs(duration).build()).build();
            EditedMediaItem sound=new EditedMediaItem.Builder(source).setRemoveVideo(true).build();
            layers.add(new EditedMediaItemSequence.Builder(Collections.singletonList(sound)).build());
        }
        return export(e,new Composition.Builder(layers).build(),duration*1000L,Boolean.valueOf(!audio.isEmpty()));
    }
    private static String export(Engine e,Composition composition,long expected,Boolean sound)throws Exception{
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
            Media.verify(file.getPath(),expected,sound);
            if(Boolean.TRUE.equals(sound))Media.verifyAudio(file.getPath(),expected);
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
