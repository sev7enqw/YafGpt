package local.yaf.studio;

import android.content.pm.ApplicationInfo;
import android.graphics.*;
import android.util.TypedValue;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;

final class ApkStyle {
    static byte[] tint(byte[] input,int color)throws Exception{
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(input,0,input.length,opts);
        if(!"image/png".equals(opts.outMimeType)||opts.outWidth<=0||opts.outHeight<=0||
            (long)opts.outWidth*opts.outHeight>4194304)throw new Cloud.Issue("Нужен PNG до 4 Мп.");
        opts.inJustDecodeBounds=false;
        opts.inMutable=true;
        opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
        Bitmap b=BitmapFactory.decodeByteArray(input,0,input.length,opts);
        if(b==null)throw new Cloud.Issue("Невозможно прочитать PNG.");
        try{
            if(b.getNinePatchChunk()!=null)throw new Cloud.Issue("NinePatch не изменён.");
            boolean changed=false;
            int[] row=new int[b.getWidth()];
            for(int y=0;y<b.getHeight();y++){
                Workspace.check();
                b.getPixels(row,0,row.length,0,y,row.length,1);
                for(int x=0;x<row.length;x++){
                    int current=row[x];
                    if((current>>>24)==0)continue;
                    row[x]=(current&0xff000000)|(color&0xffffff);
                    changed|=current!=row[x];
                }
                b.setPixels(row,0,row.length,0,y,row.length,1);
            }
            if(!changed)return null;
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(!b.compress(Bitmap.CompressFormat.PNG,100,out)||out.size()>ApkResources.ITEM)
                throw new Cloud.Issue("Не удалось сохранить PNG до 12 МиБ.");
            return out.toByteArray();
        }finally{b.recycle();}
    }
    private static String foreground(android.content.res.Resources resources,int id,int depth)throws Exception{
        if(id==0||depth>5)return "";
        TypedValue value=new TypedValue();
        resources.getValue(id,value,true);
        String path=String.valueOf(value.string);
        if(!path.endsWith(".xml"))return path;
        String ns="http://schemas.android.com/apk/res/android";
        try(android.content.res.XmlResourceParser xml=resources.getXml(id)){
            for(int i=0;i<512;i++){
                int event=xml.next();
                if(event==org.xmlpull.v1.XmlPullParser.END_DOCUMENT)break;
                if(event!=org.xmlpull.v1.XmlPullParser.START_TAG)continue;
                String tag=xml.getName();
                if(tag.equals("background"))continue;
                if(tag.equals("foreground")||xml.getDepth()==1){
                    int next=xml.getAttributeResourceValue(ns,tag.equals("bitmap")?"src":"drawable",0);
                    if(next!=0)return foreground(resources,next,depth+1);
                }
            }
        }
        return "";
    }
    static String run(Engine e,Workspace w,ApplicationInfo info,JSONObject args)throws Exception{
        String resource=args.getString("resource"),rgb=args.getString("color");
        if(!rgb.matches("#[a-fA-F0-9]{6}"))throw new Cloud.Issue("Нужен цвет #RRGGBB.");
        if(resource.equals("icon")){
            if(info.icon==0)throw new Cloud.Issue("Приложение не указало иконку.");
            try{resource=foreground(e.getPackageManager().getResourcesForApplication(info),info.icon,0);}
            catch(android.content.res.Resources.NotFoundException ex){throw new Cloud.Issue("Не найден ресурс иконки.");}
            if(!resource.endsWith(".png"))throw new Cloud.Issue("У иконки нет доступного PNG-слоя. Векторные и WebP-иконки пока не поддерживаются.");
        }
        if(!resource.matches("(res|assets)/[^\\\\:]+[.]png")||resource.endsWith(".9.png"))
            throw new Cloud.Issue("Нужен точный путь к PNG или icon.");
        int color=Color.parseColor(rgb);
        List<String> files=new ArrayList<>();
        files.add(info.publicSourceDir);
        if(info.splitPublicSourceDirs!=null)Collections.addAll(files,info.splitPublicSourceDirs);
        if(files.size()>64)throw new Cloud.Issue("Слишком много частей пакета.");
        File selected=null;
        int part=-1;
        for(int i=0;i<files.size();i++){
            e.guard();
            String path=files.get(i);
            if(path==null)continue;
            File file=new File(path);
            if(!file.isFile())continue;
            try(ZipFile zip=new ZipFile(file)){
                if(zip.getEntry(resource)==null)continue;
                if(selected!=null)throw new Cloud.Issue("Ресурс встречается в нескольких частях. Сравни части через apk_import.");
                selected=file;part=i;
            }
        }
        if(selected==null)throw new Cloud.Issue("Ресурс не найден. Проверь список через apk_list.");
        if(selected.length()>ApkResources.MAX)throw new Cloud.Issue("Часть пакета больше 128 МиБ.");
        String key=UUID.randomUUID().toString();
        String dest="copies/"+key+"/style.apk";
        try(ZipFile zip=new ZipFile(selected)){
            ApkResources.validate(zip);
            byte[] updated=tint(ApkResources.resource(zip,resource),color);
            if(updated==null)throw new Cloud.Issue("Нет изменений цвета.");
            e.broker.scope();
            String report=ApkResources.publish(w,zip,dest,Collections.singletonMap(resource,updated),null,ApkPatch.sha(selected));
            return new JSONObject().put("package",info.packageName).put("entry",resource).put("color",rgb)
                .put("part",part).put("split",files.size()>1).put("output",dest)
                .put("installed",false).put("signed",false).put("report",report).toString();
        }
    }
}
