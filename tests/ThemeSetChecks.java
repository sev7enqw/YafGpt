package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import java.security.cert.X509Certificate;
import org.json.*;

public class ThemeSetChecks {
    public static void main(String[] args)throws Exception{
        File dir=new File(args[0]);
        KeyStore store=KeyStore.getInstance("PKCS12");
        try(InputStream input=new FileInputStream(new File(dir,"test.p12"))){store.load(input,"changeit".toCharArray());}
        PrivateKey key=(PrivateKey)store.getKey("fixture","changeit".toCharArray());
        X509Certificate cert=(X509Certificate)store.getCertificate("fixture");
        for(String part:new String[]{"base","en"}){
            File tmp=new File(dir,part+".tmp");
            try(ZipFile zip=new ZipFile("out/theme/"+part+".apk")){
                ApkResources.validate(zip);
                Map<String,byte[]> changes=new HashMap<>();
                if(part.equals("base")){
                    ApkPalette p=ApkPalette.read(zip);
                    if(!p.layouts.containsKey("example"))throw new AssertionError("layout");
                    p.apply(new JSONArray().put(new JSONObject().put("name","surface_test").put("mode","default")
                        .put("from","#FF112233").put("to","#15775C")));
                    changes.put("resources.arsc",p.data);
                }
                ApkResources.rebuild(zip,changes,tmp);
            }
            ApkSeal.sign(tmp,new File(dir,part+"-signed.apk"),key,cert);
        }

        Workspace workspace=new Workspace(dir,"Signed");
        File folder=workspace.root.resolve("copies/test").toFile();
        if(!folder.mkdirs())throw new AssertionError();
        JSONArray parts=new JSONArray();
        JSONObject hashes=new JSONObject();
        for(String name:new String[]{"base","en"}){
            String path="copies/test/"+(name.equals("base")?"base.apk":"split-1.apk");
            java.nio.file.Files.copy(new File(dir,name+"-signed.apk").toPath(),workspace.root.resolve(path));
            parts.put(path);
            hashes.put(path,ApkPatch.sha(workspace.root.resolve(path).toFile()));
        }
        JSONObject receipt=new JSONObject().put("signed",true).put("parts",parts).put("hashes",hashes)
            .put("edits",new JSONArray().put("surface_test"));
        ApkPatch.verifyParts(workspace,"test",receipt);
        File split=workspace.root.resolve(parts.getString(1)).toFile();
        try(FileOutputStream appended=new FileOutputStream(split,true)){appended.write(1);}
        reject(workspace,receipt);
        if(!split.delete())throw new AssertionError();
        reject(workspace,receipt);
        parts.put(1,parts.getString(0));
        reject(workspace,receipt);
        System.out.println("PASS checked signed parts, modified, deleted and duplicate split rejected");
    }
    static void reject(Workspace w,JSONObject receipt)throws Exception{
        try{ApkPatch.verifyParts(w,"test",receipt);throw new AssertionError("incorrect receipt");}
        catch(IOException expected){}
    }
}
