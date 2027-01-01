package local.yaf.studio;

import android.graphics.*;
import android.media.*;
import android.net.Uri;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

final class Media {
    static void jpeg(Engine e,Uri src,Uri out)throws Exception{
        ImageDecoder.Source input=ImageDecoder.createSource(e.getContentResolver(),src);
        Bitmap b=ImageDecoder.decodeBitmap(input,(decoder,info,source)->{
            int longest=Math.max(info.getSize().getWidth(),info.getSize().getHeight());
            decoder.setTargetSampleSize(Math.max(1,(longest+2559)/2560));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        try(OutputStream stream=e.getContentResolver().openOutputStream(out)){
            e.guard();
            if(stream==null || !b.compress(Bitmap.CompressFormat.JPEG,87,stream))throw new IOException();
        }finally{b.recycle();}
    }

    static void export(Engine e,Map<String,Uri> docs,String[] names,Uri out)throws Exception{
        File tmp=File.createTempFile("render-",".mp4",e.getCacheDir());
        try{
            long expected=mux(e,docs,names,tmp);
            verify(tmp.getPath(),expected);
            e.guard();
            try(InputStream in=new FileInputStream(tmp);
                OutputStream stream=e.getContentResolver().openOutputStream(out)){
                if(stream==null)throw new IOException();
                byte[] buf=new byte[65536];
                int n;
                while((n=in.read(buf))!=-1){e.guard();stream.write(buf,0,n);}
            }
            try(InputStream in=e.getContentResolver().openInputStream(out)){
                long size=0;
                byte[] buf=new byte[65536];
                int n;
                while((n=in.read(buf))!=-1){e.guard();size+=n;}
                if(size!=tmp.length())throw new IOException();
                e.record("MP4 • "+size+" байт • "+expected/1000+" мс • AVC без звука");
            }
        }finally{tmp.delete();}
    }

    static long mux(Engine e,Map<String,Uri> docs,String[] names,File tmp)throws Exception{
        MediaMuxer mux=new MediaMuxer(tmp.getPath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        long offset=0;
        int track=-1;
        List<Object> config=null;
        ByteBuffer data=ByteBuffer.allocateDirect(1024*1024);
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        try{
            for(String name:names){
                e.guard();
                MediaExtractor x=new MediaExtractor();
                try{
                    x.setDataSource(e,docs.get(name),null);
                    int i=0;
                    while(i<x.getTrackCount() && !"video/avc".equals(x.getTrackFormat(i).getString("mime")))i++;
                    if(i==x.getTrackCount())throw new Cloud.Issue("Нужен клип H.264.");
                    x.selectTrack(i);
                    MediaFormat f=x.getTrackFormat(i);
                    int rotation=f.getInteger("rotation-degrees",0);
                    List<Object> signature=Arrays.asList(f.getInteger("width"),f.getInteger("height"),
                        rotation,f.getByteBuffer("csd-0"),f.getByteBuffer("csd-1"));
                    if(config==null){
                        config=signature;
                        mux.setOrientationHint(rotation);
                        track=mux.addTrack(f);
                        mux.start();
                    }else if(!config.equals(signature))throw new Cloud.Issue("Параметры клипов различаются.");
                    long duration=f.getLong("durationUs"),first=x.getSampleTime();
                    if(duration<=0 || first<0 || (x.getSampleFlags()&1)==0)throw new IOException();
                    int last=-1;
                    do{
                        e.guard();
                        long size=x.getSampleSize(),t=x.getSampleTime()-first;
                        if(size<=0 || size>16777216 || t<0 || t>=duration || (x.getSampleFlags()&2)!=0)
                            throw new Cloud.Issue("Неподдерживаемая структура видео.");
                        if(size>data.capacity())data=ByteBuffer.allocateDirect((int)size);
                        data.clear();
                        if(x.readSampleData(data,0)!=size)throw new IOException();
                        info.set(0,(int)size,offset+t,x.getSampleFlags()&1);
                        mux.writeSampleData(track,data,info);
                        int step=(int)(t*20/duration);
                        if(step>last){last=step;e.state(name+" • "+step*5+"%");}
                    }while(x.advance());
                    offset+=duration;
                }finally{x.release();}
            }
            mux.stop();
            return offset;
        }finally{mux.release();}
    }

    static void verify(String path,long expected)throws Exception{verify(path,expected,Boolean.FALSE);}
    static void verifyAudio(String path,long expected)throws Exception{
        MediaExtractor extractor=new MediaExtractor();
        try{
            extractor.setDataSource(path);
            for(int i=0;i<extractor.getTrackCount();i++){
                MediaFormat track=extractor.getTrackFormat(i);
                String mime=track.getString(MediaFormat.KEY_MIME);
                if(mime==null||!mime.startsWith("audio/"))continue;
                extractor.selectTrack(i);
                if(extractor.getSampleSize()<=0||Math.abs(extractor.getSampleTime())>250000)break;
                extractor.seekTo(Math.max(0,expected-150000),MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                if(extractor.getSampleSize()>0&&Math.abs(extractor.getSampleTime()-expected)<400000)return;
                break;
            }
            throw new Cloud.Issue("Аудиодорожка не покрывает ролик. Публикация остановлена.");
        }finally{extractor.release();}
    }
    static void verify(String path,long expected,Boolean audio)throws Exception{
        MediaMetadataRetriever r=new MediaMetadataRetriever();
        try{
            r.setDataSource(path);
            long ms=Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            if(ms<=0 || Math.abs(ms-expected/1000)>250 ||
                audio!=null && audio!=(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)!=null))throw new IOException();
            Bitmap frame=r.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,160,90);
            if(frame==null)throw new IOException();
            frame.recycle();
        }finally{r.release();}
    }
}
