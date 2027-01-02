package local.yaf.studio;

import android.security.keystore.*;
import java.util.*;
import java.io.*;
import java.util.zip.ZipFile;
import java.security.*;
import java.security.cert.X509Certificate;
import javax.security.auth.x500.X500Principal;
import org.json.*;

final class ThemeTools {
    private static KeyStore.PrivateKeyEntry signingKey(String digest)throws Exception{
        String alias="YafTheme."+digest;
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(!store.containsAlias(alias)){
            KeyPairGenerator gen=KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,"AndroidKeyStore");
            gen.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(new X500Principal("CN=Yaf Studio local theme"))
                .setCertificateNotAfter(new Date(System.currentTimeMillis()+30L*365*86400000)).build());
            gen.generateKeyPair();
        }
        return (KeyStore.PrivateKeyEntry)store.getEntry(alias,null);
    }
    static void validate(File input)throws Exception{
        ApkTheme.require(input.getName().toLowerCase(Locale.ROOT).endsWith(".apk")&&input.isFile()&&
            input.length()>0&&input.length()<=ApkTheme.MAX,"Выбери одиночный APK проекта до 64 МиБ.");
    }
    static String run(Engine e,Workspace w,String name,String path,String arg)throws Exception{
        if(e.remote||!e.job.work.isEmpty())throw new Cloud.Issue("Только локальный проект.");
        e.broker.scope();
        String id=name+" "+UUID.randomUUID();
        e.record("Инструмент • "+id);
        boolean write=name.equals("theme_copy");
        File input=Inbox.file(w,path);
        File tmp=null,unsigned=null,signed=null;
        String stage="чтение APK";
        try{
            validate(input);
            if(!write&&!AutoPolicy.local(e.prefs.getInt("policy",1),false,"archive_info"))
                e.broker.approve("Прочитать ресурсы APK?",path,false,false);
            e.state("Читаю ресурсы приложения");
            File dir=e.getCacheDir();
            ApkTheme.require(dir.getUsableSpace()>input.length()+(write?216L:16L)*ApkTheme.MIB,"Недостаточно места для рабочей копии.");
            tmp=File.createTempFile("theme-src-",".apk",dir);
            String digest;
            try(OutputStream out=new FileOutputStream(tmp)){
                digest=ApkBuilder.copy(new FileInputStream(input),out,input.length(),ApkTheme.MAX);
            }
            e.guard();
            try(ZipFile zip=new ZipFile(tmp)){
                ApkTheme theme=new ApkTheme(zip);
                if(!write)return theme.report(arg).put("sha256",digest).toString();
                stage="подготовка изменений";
                theme.prepare(w,new JSONObject(arg),zip);
                boolean preview=!theme.resultPackage.equals(theme.pkg);
                String prompt=theme.pkg+"\n"+path+"\nSHA-256 "+digest+"\n"+
                    theme.changes.join("\n")+"\n\nТолько для своих приложений или с разрешения владельца. "+
                    (preview?"Это отдельный пакет .yafpreview с новой подписью и собственными данными. ":
                        "Идентификатор пакета останется прежним. Подпись будет другой. ")+
                    "Копия не заменит установленный оригинал. Удаление оригинала может привести к потере данных. "+
                    "Установка не запускается. Сохранить новый APK в Загрузки?";
                e.broker.approve("Разрешаю изменить и подписать копию APK",prompt,true,true);
                e.broker.scope();
                if(e.prefs.getInt("policy",1)==0)throw new Cloud.Issue("Только чтение.");
                e.store.begin(e.job.id,id+" • "+digest);
                stage="создание ключа в Android Keystore";
                e.state("Готовлю отдельную подпись для копии");
                KeyStore.PrivateKeyEntry key=signingKey(digest);
                stage="пересборка, подпись и проверка";
                e.state("Собираю и проверяю APK");
                unsigned=File.createTempFile("theme-build-",".apk",dir);
                signed=File.createTempFile("theme-done-",".apk",dir);
                ApkBuilder.build(zip,theme,unsigned,signed,key.getPrivateKey(),(X509Certificate)key.getCertificate());
                e.broker.scope();
                if(e.prefs.getInt("policy",1)==0)throw new Cloud.Issue("Доступ к записи отозван.");
                stage="сохранение копии";
                File verified=signed;
                String result=Artifacts.publish(e,"apk","application/vnd.android.package-archive",
                    out->ApkBuilder.copy(new FileInputStream(verified),out,verified.length(),ApkTheme.MAX));
                return result+"\nПроверены подпись v2 и ресурсы • "+theme.resultPackage+"\n"+theme.changes.join("\n")+
                    (preview?"\nОтдельная копия. Установка и запуск не проверялись.":
                        "\nAndroid не заменит оригинал с другой подписью. Установка не выполнялась.");
            }
        }catch(Cloud.Issue|InterruptedException ex){throw ex;}
        catch(ApkTheme.Problem ex){throw new Cloud.Issue(ex.getMessage());}
        catch(JSONException ex){throw new Cloud.Issue("Нужен JSON с объектами colors или fonts.");}
        catch(Exception|LinkageError|StackOverflowError ex){
            e.guard();throw new Cloud.Issue("Не удалось завершить этап «"+stage+"» • "+ex.getClass().getSimpleName());
        }finally{
            if(tmp!=null)tmp.delete();if(unsigned!=null)unsigned.delete();if(signed!=null)signed.delete();
        }
    }
}
