package local.yaf.studio;
import java.io.*;
import java.util.zip.*;
import java.security.*;
import java.security.cert.X509Certificate;
import org.json.*;

public class ApkThemeChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        File d=new File(args[0]);
        Workspace w=new Workspace(d,"Demo");
        KeyStore keys=KeyStore.getInstance("PKCS12");
        try(InputStream in=new FileInputStream(new File(d,"test.p12"))){keys.load(in,"labonly".toCharArray());}
        try(ZipFile zip=new ZipFile(new File(d,"permission.apk"))){
            ApkTheme restricted=new ApkTheme(zip);
            check(!restricted.previewAllowed);
            try{restricted.prepare(w,new JSONObject("{colors:{title:'#010203'},separatePreview:true}"),zip);throw new AssertionError();}
            catch(ApkTheme.Problem expected){}
        }
        try{ApkTheme.font(new byte[64]);throw new AssertionError();}catch(ApkTheme.Problem expected){}
        try(java.util.zip.ZipOutputStream out=new java.util.zip.ZipOutputStream(new FileOutputStream(new File(d,"blocked.apk")))){
            for(String n:new String[]{"classes.dex","../secret"}){out.putNextEntry(new java.util.zip.ZipEntry(n));out.write(1);out.closeEntry();}
        }
        try(ZipFile zip=new ZipFile(new File(d,"blocked.apk"))){
            try{ApkTheme.validate(zip);throw new AssertionError();}catch(ApkTheme.Problem expected){}
        }
        System.out.println("PASS deny preview for permission-bearing app, malformed font and zip traversal");
        try(ZipFile zip=new ZipFile(new File(d,"input.apk"))){
            for(String bad:new String[]{"{dex:{a:'x'}}","{colors:{missing:'#ffffff'}}",
                "{colors:{title:'not a color'}}","{fonts:{body:'../new.ttf'}}","{colors:{surface:'#ffeeee'}}"}){
                try{new ApkTheme(zip).prepare(w,new JSONObject(bad),zip);throw new AssertionError(bad);}
                catch(IOException expected){}
            }
            ApkTheme t=new ApkTheme(zip);
            System.out.println(t.report(""));
            check(t.expectedColors.size()==3&&t.fonts.size()==1);
            t.prepare(w,new JSONObject("{colors:{surface:'#112233',title:'#ffffaa'},fonts:{body:'new.ttf'}}"),zip);
            System.out.println(t.changes);
            File out=new File(d,"styled.apk");
            ApkBuilder.build(zip,t,new File(d,"stage.zip"),out,(PrivateKey)keys.getKey("lab","labonly".toCharArray()),(X509Certificate)keys.getCertificate("lab"));
            try(ZipFile after=new ZipFile(out)){System.out.println(new ApkTheme(after).report(""));}
            check(!new File(d,"stage.zip").exists());
            check(t.previewAllowed);
            ApkTheme preview=new ApkTheme(zip);
            preview.prepare(w,new JSONObject("{colors:{surface:'#112233'},separatePreview:true}"),zip);
            File separate=new File(d,"preview.apk");
            ApkBuilder.build(zip,preview,new File(d,"stage.zip"),separate,(PrivateKey)keys.getKey("lab","labonly".toCharArray()),(X509Certificate)keys.getCertificate("lab"));
            try(ZipFile result=new ZipFile(separate)){
                ApkTheme copy=new ApkTheme(result);
                check(copy.pkg.equals(t.pkg+".yafpreview")&&!copy.previewAllowed&&copy.expectedColors.get("surface").equals("#FF112233"));
            }
            System.out.println("PASS separate preview package");
            System.out.println("PASS missing resource, unsupported edit, invalid color, path escape, no-op, rebuild, readback");
        }
    }
}
