package local.yaf.studio;

import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.provider.MediaStore;
import android.os.Environment;
import java.io.*;
import java.util.UUID;


final class Artifacts {
    static String publish(Engine e,String ext,String mime,ExportStore.Writer writer)throws Exception{
        e.guard();
        ContentResolver cr=e.getContentResolver();
        String name="Yaf-"+UUID.randomUUID().toString().substring(0,8)+"."+ext;
        boolean img=ext.equals("png"), video=ext.equals("mp4");
        String volume=MediaStore.VOLUME_EXTERNAL_PRIMARY;
        Uri collection=img?MediaStore.Images.Media.getContentUri(volume):video?MediaStore.Video.Media.getContentUri(volume):MediaStore.Downloads.getContentUri(volume);
        String folder=(img?Environment.DIRECTORY_PICTURES:video?Environment.DIRECTORY_MOVIES:Environment.DIRECTORY_DOWNLOADS)+"/YafGpt";
        File dir=new File(new File(e.getFilesDir(),"exports"),e.job.project);
        ExportStore.Result<Uri> result=ExportStore.save(dir,name,writer,e::guard,(file,hash)->{
            if(!MediaStore.getExternalVolumeNames(e).contains(volume))return null;
            return publishCopy(e,cr,collection,folder,name,mime,file,hash);
        });
        if(result.published!=null){
            remember(e,result.published,mime);
            e.saveReceipt(name,result.published,result.size,result.hash);
            return folder+"/"+name+" • "+result.size+" байт";
        }
        e.record("MediaStore • "+result.failure);
        Uri uri=androidx.core.content.FileProvider.getUriForFile(e,e.getPackageName()+".exports",result.local);
        remember(e,uri,mime);
        e.saveReceipt(name,uri,result.size,result.hash);
        return "Публикация недоступна. Сохранено внутри Studio • "+name+" • "+result.size+" байт. Открой раздел «Проекты».";
    }
    static Uri publishCopy(Engine e,ContentResolver cr,Uri collection,String folder,String name,
                           String mime,File file,byte[] expected)throws Exception{
        ContentValues v=new ContentValues();
        v.put("_display_name",name);v.put("mime_type",mime);v.put("relative_path",folder+"/");v.put("is_pending",1);
        if(mime.startsWith("image/"))v.put("datetaken",System.currentTimeMillis());
        Uri uri=cr.insert(collection,v);
        if(uri==null)throw new IOException("insert");
        boolean published=false;
        try{
            try(InputStream in=new FileInputStream(file);OutputStream out=cr.openOutputStream(uri)){
                if(out==null)throw new IOException("output");
                Workspace.copy(in,out,file.length());
            }
            ExportStore.verify(e::guard,cr.openInputStream(uri),expected);
            v.clear();v.put("is_pending",0);
            e.guard();
            if(cr.update(uri,v,null,null)!=1)throw new IOException("publish");
            published=true;
            return uri;
        }finally{
            if(!published)try{cr.delete(uri,null,null);}catch(RuntimeException ex){e.record("Не удалось удалить незавершённую запись MediaStore.");}
        }
    }
    static void remember(Engine e,Uri uri,String mime){
        e.prefs.edit().putString("lastUri/"+e.job.project,uri.toString()).putString("lastMime/"+e.job.project,mime).apply();
    }
    static String pack(Engine e,Workspace w)throws Exception{return publish(e,"zip","application/zip",w::pack);}
    static String pdf(Engine e,String data)throws Exception{
        if(data.trim().isEmpty())throw new Cloud.Issue("Пустой текст.");
        return publish(e,"pdf","application/pdf",out->{
            android.text.TextPaint p=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
            p.setTextSize(13);
            android.text.StaticLayout layout=android.text.StaticLayout.Builder.obtain(data,0,data.length(),p,515).build();
            PdfDocument doc=new PdfDocument();try{
                int first=0,index=0;
                while(first<layout.getLineCount()){
                    e.guard();
                    int y=layout.getLineTop(first),limit=first+1;
                    while(limit<layout.getLineCount()&&layout.getLineBottom(limit)-y<=750)limit++;
                    PdfDocument.Page page=doc.startPage(new PdfDocument.PageInfo.Builder(595,842,++index).create());
                    Canvas c=page.getCanvas();
                    c.translate(40,40-y);
                    c.clipRect(0,y,515,layout.getLineTop(limit));
                    layout.draw(c);
                    doc.finishPage(page);
                    first=limit;
                }
                doc.writeTo(out);
            }finally{doc.close();}
        });
    }
    static String avatar(Engine e,String title)throws Exception{
        if(title.length()>32)throw new IllegalArgumentException();
        return publish(e,"png","image/png",out->{
            Bitmap bitmap=Bitmap.createBitmap(1024,1024,Bitmap.Config.ARGB_8888);
            try{
                Canvas c=new Canvas(bitmap);
                Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setShader(new LinearGradient(0,0,800,1024,0xff784337,0xff21120f,Shader.TileMode.CLAMP));
                c.drawPaint(p);p.setShader(null);p.setColor(0xfff4d5a5);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);
                c.drawCircle(512,512,432,p);c.drawCircle(512,512,414,p);
                p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Typeface.create("serif",Typeface.BOLD_ITALIC));p.setTextSize(490);
                c.drawText("Y",494,606,p);
                p.setTypeface(Typeface.create("serif",Typeface.BOLD));p.setTextSize(75);
                p.setTextSize(75*Math.min(1,590/Math.max(1,p.measureText(title))));
                c.drawText(title,512,743,p);
                if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException();
            }finally{bitmap.recycle();}
        });
    }
}
