package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import org.json.*;

/** Content-bound resource changes. No scripting or filesystem paths supplied by the APK. */
final class ApkPatch {
    final Map<String,byte[]> changes=new LinkedHashMap<>();
    final JSONArray plan=new JSONArray();
    private static String hex(byte[] bytes){
        StringBuilder text=new StringBuilder();
        for(byte b:bytes)text.append(Character.forDigit((b>>4)&15,16)).append(Character.forDigit(b&15,16));
        return text.toString();
    }
    static String sha(File file)throws Exception{
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        try(InputStream input=new DigestInputStream(new FileInputStream(file),sha)){
            Workspace.copy(input,ApkResources.DISCARD,ApkResources.MAX);
        }
        return hex(sha.digest());
    }
    // Check the exact bytes recorded after v2 signing, including every configuration split.
    static void verifyParts(Workspace w,String id,JSONObject receipt)throws Exception{
        JSONArray parts=receipt.getJSONArray("parts");
        JSONObject hashes=receipt.getJSONObject("hashes");
        require(receipt.optBoolean("signed")&&parts.length()>0&&parts.length()<=64&&
            parts.length()==hashes.length()&&receipt.getJSONArray("edits").length()>0,
            "Неполный отчёт сборки.");
        for(int i=0;i<parts.length();i++){
            Workspace.check();
            String path=parts.getString(i);
            String expected="copies/"+id+"/"+(i==0?"base.apk":"split-"+i+".apk");
            require(path.equals(expected),"Другой комплект APK.");
            File file=Workspace.safe(w.root,path).toFile();
            require(file.isFile()&&hashes.getString(path).equals(sha(file)),
                "Файлы изменились или удалены.");
        }
    }
    private static String fingerprint(byte[] bytes)throws Exception{
        return hex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    private static void require(boolean valid,String message)throws IOException{
        if(!valid)throw new IOException(message);
    }
    private static String field(JSONObject item,String key)throws Exception{
        require(item.opt(key) instanceof String,"Проверь поля патча");
        return item.getString(key);
    }
    static ApkPatch prepare(Workspace w,ZipFile zip,JSONArray items,boolean pinned,ApkResources.ImageCheck images)throws Exception{
        require(items.length()>0&&items.length()<=16,"Нужно от 1 до 16 замен");
        ApkPatch patch=new ApkPatch();
        long remaining=24L<<20;
        for(int i=0;i<items.length();i++){
            Workspace.check();
            JSONObject row=items.getJSONObject(i);
            String entry=field(row,"entry"),source=field(row,"source");
            require(row.length()==(pinned?4:2)&&!patch.changes.containsKey(entry),"Повтор или лишние поля патча");
            byte[] original=ApkResources.resource(zip,entry);
            File file=Workspace.safe(w.root,source).toFile();
            require(file.isFile()&&ApkResources.ext(entry).equals(ApkResources.ext(source)),"Проверь расширение файла замены");
            long length=file.length();
            require(length<=remaining,"Суммарный лимит замен 24 МиБ");
            byte[] replacement;
            try(InputStream in=new FileInputStream(file)){replacement=ApkResources.read(in,length);}
            remaining-=replacement.length;
            String before=fingerprint(original),after=fingerprint(replacement);
            require(!before.equals(after),"Файл не изменился");
            if(pinned)require(before.equals(field(row,"before"))&&after.equals(field(row,"after")),
                "Ресурс или замена изменились. Повтори предпросмотр");
            ApkResources.content(entry,replacement,images);
            patch.changes.put(entry,replacement);
            patch.plan.put(new JSONObject().put("entry",entry).put("source",source).put("before",before).put("after",after));
        }
        return patch;
    }
    static String run(Workspace w,File apk,ZipFile zip,String op,JSONObject args,ApkResources.ImageCheck images)throws Exception{
        boolean apply=op.equals("apk_patch");
        JSONObject recipe=apply?new JSONObject(args.getString("recipe")):new JSONObject();
        String hash=sha(apk);
        if(apply)require(recipe.length()==2&&hash.equals(field(recipe,"apkSha256")),"Другой APK. Повтори предпросмотр");
        JSONArray items=apply?recipe.getJSONArray("changes"):new JSONArray(args.getString("changes"));
        ApkPatch patch=prepare(w,zip,items,apply,images);
        if(!apply){
            String preview=new JSONObject().put("apkSha256",hash).put("changes",patch.plan).toString();
            require(preview.length()<=11500,"Слишком длинные пути. Раздели патч");
            return preview;
        }
        String dest=args.getString("destination");
        require(ApkResources.ext(dest).equals("apk"),"Нужен новый путь APK");
        return ApkResources.publish(w,zip,dest,patch.changes,null,hash);
    }
    static String diff(Workspace w,ZipFile base,String other,int offset)throws Exception{
        File file=Workspace.safe(w.root,other).toFile();
        require(offset>=0&&file.isFile()&&file.length()<=ApkResources.MAX&&ApkResources.ext(other).equals("apk"),"Проверь второй APK и смещение");
        try(ZipFile copy=new ZipFile(file)){
            ApkResources.validate(copy);
            SortedSet<String> names=new TreeSet<>();
            for(ZipFile archive:new ZipFile[]{base,copy}){
                Enumeration<? extends ZipEntry> it=archive.entries();
                while(it.hasMoreElements()){
                    ZipEntry e=it.nextElement();
                    if(!e.isDirectory()&&!ApkResources.signature(e.getName()))names.add(e.getName());
                }
            }
            JSONArray rows=new JSONArray();
            int count=0,otherCount=0;
            for(String name:names){
                Workspace.check();
                ZipEntry a=base.getEntry(name),b=copy.getEntry(name);
                String before=a==null?"":hex(ApkResources.digest(base.getInputStream(a),ApkResources.DISCARD,a));
                String after=b==null?"":hex(ApkResources.digest(copy.getInputStream(b),ApkResources.DISCARD,b));
                if(before.equals(after)&&a.getMethod()==b.getMethod())continue;
                if(!ApkResources.editable(name))otherCount++;
                if(count++>=offset&&rows.length()<12)rows.put(new JSONObject().put("entry",name)
                    .put("change",a==null?"added":b==null?"removed":before.equals(after)?"compression":"modified")
                    .put("before",before).put("after",after));
            }
            return new JSONObject().put("changes",rows).put("total",count).put("outsideEditableResources",otherCount)
                .put("next",offset<count-rows.length()?offset+rows.length():-1).put("signaturesCompared",false).toString();
        }
    }
}
