package local.yaf.studio;

import android.content.pm.ApplicationInfo;
import android.security.keystore.*;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import java.security.cert.X509Certificate;
import org.json.*;

/** Only used with resources rebuilt directly from public APKs of the selected installation. */
final class DeviceBuild {
    static JSONObject make(Engine engine,Workspace w,ApplicationInfo info,int changedPart,String sourceHash,Map<String,byte[]> changes,JSONArray edits)throws Exception{
        List<String> paths=new ArrayList<>();
        paths.add(info.publicSourceDir);
        if(info.splitPublicSourceDirs!=null)Collections.addAll(paths,info.splitPublicSourceDirs);
        if(paths.size()>64||changedPart<0||changedPart>=paths.size())throw new Cloud.Issue("Проверь состав пакета.");
        long total=0;
        for(String path:paths){
            if(path==null)throw new Cloud.Issue("Android не предоставил все части.");
            File file=new File(path);
            if(!file.isFile()||file.length()>ApkResources.MAX||(total+=file.length())>384L<<20)
                throw new Cloud.Issue("Не удалось собрать комплект. Лимит части 128 МиБ, всего 384 МиБ.");
        }
        if(w.root.toFile().getUsableSpace()<total*2+128L*1024*1024)throw new Cloud.Issue("Недостаточно места для рабочей копии.");
        String id=UUID.randomUUID().toString();
        String dest="copies/"+id;
        Path folder=Workspace.safe(w.root,dest);
        Files.createDirectories(folder.getParent());
        Path staging=Files.createTempDirectory(w.history,"set-");
        String alias="YafStudio-"+id;
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        try{
            engine.guard();
            // The same fresh key signs all parts. No application credentials or exported private keys.
            KeyPairGenerator generator=KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,"AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1).build());
            PrivateKey key=generator.generateKeyPair().getPrivate();
            X509Certificate cert=(X509Certificate)store.getCertificate(alias);
            String edited=null;
            JSONArray files=new JSONArray();
            for(int i=0;i<paths.size();i++){
                engine.guard();
                File original=new File(paths.get(i));
                String name=i==0?"base.apk":"split-"+i+".apk";
                Path temp=staging.resolve("unsigned.tmp");
                String hash=ApkPatch.sha(original);
                if(i==changedPart&&!sourceHash.equals(hash))throw new Cloud.Issue("Приложение обновилось. Повтори анализ.");
                try(ZipFile zip=new ZipFile(original)){
                    ApkResources.validate(zip);
                    ApkResources.rebuild(zip,i==changedPart?changes:Collections.emptyMap(),temp.toFile());
                }
                if(!hash.equals(ApkPatch.sha(original)))throw new Cloud.Issue("Пакет обновился во время сборки.");
                File signed=staging.resolve(name).toFile();
                ApkSeal.sign(temp.toFile(),signed,key,cert);
                if(signed.length()>ApkResources.MAX)throw new Cloud.Issue("Подписанный файл больше 128 МиБ.");
                Files.delete(temp);
                files.put(dest+"/"+name);
                if(i==changedPart)edited=dest+"/"+name;
            }
            engine.broker.scope();
            JSONObject result=new JSONObject().put("package",info.packageName).put("output",edited)
                .put("parts",files).put("split",paths.size()>1).put("signed",true).put("installed",false)
                .put("report","Подпись v2 проверена • "+files.length()+" APK • "+dest+
                    "\nКлюч копии отличается. Оригинал не обновлён.");
            JSONObject receipt=new JSONObject(result.toString()).put("edits",edits).put("time",System.currentTimeMillis());
            JSONObject hashes=new JSONObject();
            for(int i=0;i<files.length();i++){
                String name=files.getString(i);
                hashes.put(name,ApkPatch.sha(staging.resolve(name.substring(name.lastIndexOf('/')+1)).toFile()));
            }
            receipt.put("hashes",hashes);
            engine.broker.scope();
            Files.move(staging,folder);
            engine.prefs.edit().putString("apkBuild/"+engine.job.project+"/"+id,receipt.toString()).apply();
            result.put("buildId",id).put("edits",edits);
            return result;
        }catch(InterruptedException|Cloud.Issue ex){throw ex;}
        catch(InterruptedIOException interrupted){throw new InterruptedException();}
        catch(LinkageError|Exception failure){
            engine.guard();
            throw new Cloud.Issue("Не удалось собрать и проверить подписанный комплект • "+failure.getClass().getSimpleName());
        }finally{
            try{store.deleteEntry(alias);}catch(KeyStoreException ignored){}
            if(Files.exists(staging)){
                File[] children=staging.toFile().listFiles();
                if(children!=null)for(File file:children)file.delete();
                staging.toFile().delete();
            }
        }
    }
}
