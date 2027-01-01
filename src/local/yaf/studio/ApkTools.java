package local.yaf.studio;

import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.util.zip.ZipFile;
import org.json.*;

final class ApkTools {
    static void image(String type,byte[] data)throws IOException{
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(data,0,data.length,options);
        String mime="image/"+(type.equals("jpg")?"jpeg":type);
        if(!mime.equals(options.outMimeType)||options.outWidth<=0||options.outHeight<=0||
            (long)options.outWidth*options.outHeight>24000000)throw new IOException("Неверный формат изображения или больше 24 Мп");
        options.inJustDecodeBounds=false;
        options.inSampleSize=1;
        while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>512)options.inSampleSize*=2;
        Bitmap check=BitmapFactory.decodeByteArray(data,0,data.length,options);
        if(check==null)throw new IOException("Не удалось прочитать изображение");
        check.recycle();
    }
    private static String manifest(Engine engine,Workspace workspace,String path)throws Exception{
        File apk=Workspace.safe(workspace.root,path).toFile();
        if(!apk.isFile()||apk.length()>ApkResources.MAX||!ApkResources.ext(path).equals("apk"))
            throw new Cloud.Issue("Выбери APK проекта до 128 МиБ.");
        try(ZipFile zip=new ZipFile(apk)){ApkResources.validate(zip);}
        android.content.pm.PackageInfo info=engine.getPackageManager().getPackageArchiveInfo(
            apk.getAbsolutePath(),android.content.pm.PackageManager.GET_ACTIVITIES|
            android.content.pm.PackageManager.GET_SERVICES|android.content.pm.PackageManager.GET_PROVIDERS|
            android.content.pm.PackageManager.GET_RECEIVERS);
        if(info==null||info.applicationInfo==null)
            throw new Cloud.Issue("Android не распознал манифест. Для split используй базовый APK.");
        ApplicationInfo app=info.applicationInfo;
        JSONArray screens=new JSONArray();
        if(info.activities!=null)for(android.content.pm.ActivityInfo activity:info.activities){
            if(screens.length()>=40)break;
            if(activity.name!=null&&activity.name.length()<=180)screens.put(activity.name);
        }
        return new JSONObject().put("package",info.packageName).put("versionName",info.versionName)
            .put("versionCode",info.getLongVersionCode()).put("minSdk",app.minSdkVersion)
            .put("targetSdk",app.targetSdkVersion).put("themeId",app.theme).put("iconId",app.icon)
            .put("activities",info.activities==null?0:info.activities.length).put("activitySample",screens)
            .put("services",info.services==null?0:info.services.length)
            .put("providers",info.providers==null?0:info.providers.length)
            .put("receivers",info.receivers==null?0:info.receivers.length)
            .put("apkSha256",ApkPatch.sha(apk)).toString();
    }
    static String invoke(Engine e,Workspace w,String op,String arg,JSONObject args)throws Exception{
        try{
            if(op.equals("apk_manifest"))return manifest(e,w,arg);
            if(op.equals("apk_export_build"))return BuildShelf.export(e,w,arg);
            if(!op.matches("apk_import|apk_style|apk_palette|apk_theme|apk_layout|apk_rebuild"))return ApkResources.run(w,op,arg,args,ApkTools::image);
            if(!Launcher.installed(e).containsKey(arg))throw new Cloud.Issue("Приложение больше не доступно.");
            ApplicationInfo info=e.getPackageManager().getApplicationInfo(arg,0);
            if(op.equals("apk_style"))return ApkStyle.run(e,w,info,args);
            if(op.matches("apk_palette|apk_layout|apk_theme|apk_rebuild")){
                File file=info.publicSourceDir==null?null:new File(info.publicSourceDir);
                if(file==null||!file.isFile()||file.length()>ApkResources.MAX)throw new Cloud.Issue("Базовый APK недоступен или больше 128 МиБ.");
                String hash=ApkPatch.sha(file);
                ApkPalette palette;
                try(ZipFile zip=new ZipFile(file)){
                    ApkResources.validate(zip);
                    palette=ApkPalette.read(zip);
                }
                if(op.equals("apk_layout"))return LayoutMap.inspect(e.getPackageManager().getResourcesForApplication(info),
                    palette,args.getString("layout"),Integer.parseInt(args.getString("offset")));
                if(op.equals("apk_palette"))return palette.page(args.getString("query"),Integer.parseInt(args.getString("offset")))
                    .put("package",info.packageName).put("apkSha256",hash).toString();
                if(!hash.equals(args.getString("apkSha256")))throw new Cloud.Issue("Версия изменилась. Перечитай палитру.");
                JSONArray colors=new JSONArray(args.getString("changes"));
                JSONArray edits=op.equals("apk_rebuild")&&colors.length()==0?new JSONArray():palette.apply(colors);
                java.util.Map<String,byte[]> updates=new java.util.LinkedHashMap<>();
                if(edits.length()>0)updates.put(ApkPalette.TABLE,palette.data);
                if(op.equals("apk_rebuild")){
                    try(ZipFile zip=new ZipFile(file)){
                        ApkPatch patch=ApkPatch.prepare(w,zip,new JSONArray(args.getString("resources")),false,ApkTools::image);
                        updates.putAll(patch.changes);
                        for(String key:patch.changes.keySet())edits.put(new JSONObject().put("name",key).put("bytes",patch.changes.get(key).length));
                    }
                }
                return DeviceBuild.make(e,w,info,0,hash,updates,edits).toString();
            }
            String[] splits=info.splitPublicSourceDirs;
            int count=splits==null?0:splits.length;
            int part=Integer.parseInt(args.getString("part"));
            if(part<0||part>count)throw new Cloud.Issue("Основной APK — 0. Дополнительных частей • "+count);
            String path=part==0?info.publicSourceDir:splits[part-1];
            if(path==null)throw new Cloud.Issue("Android не предоставил файл пакета.");
            File file=new File(path);
            if(!file.isFile()||file.length()>ApkResources.MAX)throw new Cloud.Issue("Файл недоступен или больше 128 МиБ.");
            try(ZipFile zip=new ZipFile(file)){ApkResources.validate(zip);}
            String saved;
            try(InputStream input=new FileInputStream(file)){
                saved=Transfers.save(w,input,part==0?"base.apk":"split-"+part+".apk",file.length(),(n,total)->e.guard());
            }
            return "Проверена копия • "+arg+" • "+saved+" • часть "+part+" из 0…"+count+
                (count>0?" • Раздельная установка. Одна часть не является полным приложением.":"");
        }catch(Cloud.Issue ex){throw ex;}
        catch(InterruptedIOException interrupted){e.guard();throw new InterruptedException();}
        catch(NumberFormatException ex){throw new Cloud.Issue("Нужен целый номер части или смещение от нуля.");}
        catch(JSONException ex){throw new Cloud.Issue("Проверь JSON ресурса и параметры операции.");}
        catch(SecurityException|android.content.pm.PackageManager.NameNotFoundException ex){
            throw new Cloud.Issue("Пакет недоступен. Выбери APK через вложение.");
        }catch(IOException ex){
            e.guard();
            String reason=ex.getMessage();
            throw new Cloud.Issue("Операция APK не выполнена. "+(reason!=null&&reason.matches("[А-Яа-яЁёA-Za-z0-9 .-]{1,120}")?reason:"Проверь формат, размер и пути в проекте."));
        }
    }
}
