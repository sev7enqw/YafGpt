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
    }
}
