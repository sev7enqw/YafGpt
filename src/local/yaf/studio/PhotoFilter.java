package local.yaf.studio;

import android.graphics.*;
import android.media.ExifInterface;
import java.io.*;

final class PhotoFilter {
    static String render(Engine e,Workspace w,String path,String script,String call)throws Exception{
        File file=Inbox.file(w,path);
        if(file.length()>32L*1024*1024)throw new Cloud.Issue("Изображение больше 32 МиБ.");
        try(FileInputStream stream=new FileInputStream(file)){
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inJustDecodeBounds=true;
            BitmapFactory.decodeStream(stream,null,opts);
            int width=opts.outWidth,height=opts.outHeight;
            long pixels=(long)width*height;
            if(width<=0||height<=0||width>16384||height>16384||pixels>12000000||
                !("image/png".equals(opts.outMimeType)||"image/jpeg".equals(opts.outMimeType)))
                throw new Cloud.Issue("Нужен JPEG или PNG до 12 Мп, сторона до 16384.");
            stream.getChannel().position(0);
            ExifInterface exif=new ExifInterface(file.getPath());
            int orientation=exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
            if(orientation<1||orientation>8)orientation=1;
            Runtime rt=Runtime.getRuntime();
            if(rt.maxMemory()-rt.totalMemory()+rt.freeMemory()<pixels*(orientation==1?5:9)+16777216L)
                throw new Cloud.Issue("Недостаточно памяти для обработки в полном размере.");
            e.guard();
            opts.inJustDecodeBounds=false;
            opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
            opts.inMutable=true;
            Bitmap bitmap=BitmapFactory.decodeStream(stream,null,opts);
            if(bitmap==null)throw new Cloud.Issue("Ошибка декодирования фотографии.");
            try{
                if(bitmap.getWidth()!=width||bitmap.getHeight()!=height||!bitmap.isMutable())
                    throw new Cloud.Issue("Не удалось открыть пиксели.");
                int[] hist=new int[256],row=new int[width];
                for(int y=0;y<height;y++){
                    if((y&63)==0)e.guard();
                    bitmap.getPixels(row,0,width,0,y,width,1);
                    ColorCurve.count(row,hist);
                }
                boolean swap=orientation>=5;
                LocalProgram.Result result=Sandbox.execute(e,ColorCurve.bind(swap?height:width,swap?width:height,hist,script),true);
                e.guard();
                if(result.code!=0)throw new Cloud.Issue("MicroPython • exit "+result.code+". PNG не создан.");
                ColorCurve curve;
                try{curve=new ColorCurve(result.text);}
                catch(IllegalArgumentException ex){throw new Cloud.Issue("Ожидается rgb или mono и ровно 256 троек R G B от 0 до 255.");}
                for(int y=0;y<height;y++){
                    if((y&63)==0)e.guard();
                    bitmap.getPixels(row,0,width,0,y,width,1);
                    curve.apply(row);
                    bitmap.setPixels(row,0,width,0,y,width,1);
                }
                if(orientation!=1){
                    Matrix matrix=new Matrix();
                    switch(orientation){
                        case 2:matrix.setScale(-1,1);break;
                        case 3:matrix.setRotate(180);break;
                        case 4:matrix.setScale(1,-1);break;
                        case 5:matrix.setRotate(90);matrix.postScale(-1,1);break;
                        case 6:matrix.setRotate(90);break;
                        case 7:matrix.setRotate(-90);matrix.postScale(-1,1);break;
                        case 8:matrix.setRotate(-90);break;
                    }
                    Bitmap corrected=Bitmap.createBitmap(bitmap,0,0,width,height,matrix,false);
                    if(corrected!=bitmap){bitmap.recycle();bitmap=corrected;}
                }
                e.guard();
                Bitmap output=bitmap;
                e.store.begin(e.job.id,"photo_filter "+call);
                return Artifacts.publish(e,"png","image/png",out->{
                    if(!output.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG");
                });
            }finally{bitmap.recycle();}
        }catch(OutOfMemoryError ex){throw new Cloud.Issue("Недостаточно памяти для изображения.");}
    }
}
