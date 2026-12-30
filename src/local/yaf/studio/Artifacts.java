package local.yaf.studio;

import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.provider.MediaStore;
import android.os.Environment;
import java.io.*;
import java.util.UUID;
import java.security.*;

final class Artifacts {
    interface Writer {void save(OutputStream out)throws Exception;}
    static String publish(Engine e,String ext,String mime,Writer writer)throws Exception{
        e.guard();
        ContentResolver cr=e.getContentResolver();
        String name="Yaf-"+UUID.randomUUID().toString().substring(0,8)+"."+ext;
        boolean img=ext.equals("png"), video=ext.equals("mp4");
        Uri collection=img?MediaStore.Images.Media.EXTERNAL_CONTENT_URI:video?MediaStore.Video.Media.EXTERNAL_CONTENT_URI:MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        String folder=(img?Environment.DIRECTORY_PICTURES:video?Environment.DIRECTORY_MOVIES:Environment.DIRECTORY_DOWNLOADS)+"/YafGpt";
        ContentValues v=new ContentValues();
        v.put("_display_name",name);v.put("mime_type",mime);v.put("relative_path",folder);v.put("is_pending",1);
        Uri uri=cr.insert(collection,v);
        if(uri==null)throw new IOException();
        boolean published=false;
        try{
            MessageDigest expected=MessageDigest.getInstance("SHA-256"),actual=MessageDigest.getInstance("SHA-256");
            try(OutputStream out=new DigestOutputStream(cr.openOutputStream(uri),expected)){writer.save(out);}
            e.guard();
            long size=0;
            try(InputStream in=cr.openInputStream(uri)){
                byte[] b=new byte[65536];int n;
                while((n=in.read(b))!=-1){e.guard();actual.update(b,0,n);size+=n;}
            }
            if(size==0||!MessageDigest.isEqual(expected.digest(),actual.digest()))throw new IOException("verification");
            v.clear();v.put("is_pending",0);
            e.guard();
            if(cr.update(uri,v,null,null)!=1)throw new IOException();
            published=true;
            remember(e,uri,mime);
            return folder+"/"+name+" • "+size+" байт";
        }finally{if(!published)cr.delete(uri,null,null);}
    }
    static void remember(Engine e,Uri uri,String mime){
        e.prefs.edit().putString("lastUri",uri.toString()).putString("lastMime",mime).apply();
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
