package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import java.security.cert.X509Certificate;
import org.json.*;

public class PaletteChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        File dir=new File(args[0]);
        KeyStore store=KeyStore.getInstance("PKCS12");
        try(InputStream in=new FileInputStream(new File(dir,"test.p12"))){store.load(in,"changeit".toCharArray());}
        PrivateKey key=(PrivateKey)store.getKey("fixture","changeit".toCharArray());
        X509Certificate cert=(X509Certificate)store.getCertificate("fixture");
        File input=new File(args[1]);
        String before=ApkPatch.sha(input);
        File tmp=new File(dir,"unsigned.apk");
        try(ZipFile zip=new ZipFile(input)){
            ApkResources.validate(zip);
            ApkPalette p=ApkPalette.read(zip);
            check(p.colors.size()>0);
            if(args.length>2)check(!p.layouts.isEmpty());
            JSONArray edits=new JSONArray();
            for(ApkPalette.Color color:p.colors){
                if(color.name.equals("accent_test")||color.name.equals("call_notification_answer_color")){
                    edits.put(new JSONObject().put("name",color.name).put("mode",color.mode).put("from",ApkPalette.hex(color.original))
                        .put("to",color.mode.equals("night")?"#ABCDEF":"#123456"));
                }
            }
            check(edits.length()>0);
            byte[] original=p.data.clone();
            try{p.apply(new JSONArray().put(edits.get(0)).put(edits.get(0)));throw new AssertionError();}catch(IOException ok){}
            check(Arrays.equals(original,p.data));
            p.apply(edits);
            check(!Arrays.equals(original,p.data));
            if(args.length==2){
                check(edits.length()==2);
                check(p.page("accent",0).getInt("matches")==2);
            }
            for(int n:new int[]{0,7,10,p.data.length-1}){
                try{new ApkPalette(Arrays.copyOf(p.data,n));throw new AssertionError();}catch(IOException ok){}
            }
            ApkResources.rebuild(zip,Collections.singletonMap("resources.arsc",p.data),tmp);
        }
        File ready=new File(dir,"ready.apk");
        ApkSeal.sign(tmp,ready,key,cert);
        check(before.equals(ApkPatch.sha(input)));
        try(ZipFile zip=new ZipFile(ready)){
            ApkPalette p=ApkPalette.read(zip);
            for(ApkPalette.Color color:p.colors){
                if(color.name.equals("accent_test"))check(ApkPalette.hex(color.original).equals(color.mode.equals("night")?"#80ABCDEF":"#FF123456"));
                if(color.name.equals("call_notification_answer_color"))check(color.original==0xff123456);
            }
        }
        System.out.println("PASS "+input.getName()+" palette, rollback, readback, alpha, certificate and signature");
    }
}
