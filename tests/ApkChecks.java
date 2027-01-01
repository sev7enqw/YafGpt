package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.Files;
import java.nio.file.Path;
import org.json.*;

public class ApkChecks {
    static Workspace w;
    static String run(String op,String path,String entry,String source,String dest)throws Exception{
        return ApkResources.run(w,"apk_"+op,path,new JSONObject().put("entry",entry).put("source",source)
            .put("destination",dest).put("query","").put("offset","0"),(ext,bytes)->{
                if(javax.imageio.ImageIO.read(new ByteArrayInputStream(bytes))==null)throw new IOException();
            });
    }
    static void denied(String op,String path,String entry,String source,String dest)throws Exception{
        try{run(op,path,entry,source,dest);throw new AssertionError(entry);}
        catch(IOException|JSONException expected){}
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        w=new Workspace(new File(args[0]),"test");
        Path input=w.root.resolve("app.apk");
        Files.copy(new File(args[1]).toPath(),input);
        byte[] before=Files.readAllBytes(input);
        String theme="assets/theme.json";
        JSONObject list=new JSONObject(run("list","app.apk","","",""));
        boolean font=new File(args[0],"assets/theme.ttf").exists();
        check(list.getInt("matches")==(font?3:2));
        if(font)run("extract","app.apk","assets/theme.ttf","","font.ttf");
        run("extract","app.apk","assets/icon.png","","icon.png");
        java.awt.image.BufferedImage image=new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB);
        javax.imageio.ImageIO.write(image,"png",w.root.resolve("changed.png").toFile());
        run("customize","app.apk","assets/icon.png","changed.png","image.apk");
        run("extract","image.apk","assets/icon.png","","after.png");
        check(Arrays.equals(Files.readAllBytes(w.root.resolve("changed.png")),Files.readAllBytes(w.root.resolve("after.png"))));
        run("extract","app.apk",theme,"","work/theme.json");
        w.patch("work/theme.json","light","dark");
        run("customize","app.apk",theme,"work/theme.json","out.apk");
        run("extract","out.apk",theme,"","result.json");
        check(w.read("result.json").contains("dark"));
        check(Arrays.equals(before,Files.readAllBytes(input)));
        try(ZipFile original=new ZipFile(input.toFile());ZipFile out=new ZipFile(w.root.resolve("out.apk").toFile())){
            check(out.getEntry("META-INF/OLD.RSA")==null);
            check(out.getEntry("META-INF/services/example")!=null);
            for(String n:new String[]{"AndroidManifest.xml","resources.arsc","classes.dex"}){
                check(original.getEntry(n).getMethod()==out.getEntry(n).getMethod());
                check(Arrays.equals(original.getInputStream(original.getEntry(n)).readAllBytes(),
                                    out.getInputStream(out.getEntry(n)).readAllBytes()));
            }
        }
        denied("customize","app.apk","classes.dex","result.json","bad.apk");
        denied("customize","app.apk",theme,"result.json","app.apk");
        denied("customize","app.apk",theme,"result.json","out.apk");
        denied("extract","app.apk",theme,"","../bad.json");
        denied("extract","app.apk","assets/button.9.png","","bad.png");
        w.write("invalid.json","not a JSON object");
        denied("customize","app.apk",theme,"invalid.json","bad.apk");
        w.write("fake.png","not an image");
        denied("customize","app.apk","assets/icon.png","fake.png","bad.apk");
        Thread.currentThread().interrupt();
        denied("customize","app.apk",theme,"result.json","bad.apk");
        check(Thread.interrupted());
        check(!Files.exists(w.root.resolve("bad.apk")));
        if(args.length==3){
            Files.copy(new File(args[2]).toPath(),w.root.resolve("studio.apk"));
            JSONObject page=new JSONObject(ApkResources.run(w,"apk_list","studio.apk",
                new JSONObject().put("offset","0").put("query",".png"),null));
            String entry=page.getJSONArray("resources").getJSONObject(0).getString("entry");
            run("customize","studio.apk",entry,"changed.png","studio-copy.apk");
            run("extract","studio-copy.apk",entry,"","copy.png");
            check(Arrays.equals(Files.readAllBytes(w.root.resolve("changed.png")),Files.readAllBytes(w.root.resolve("copy.png"))));
            System.out.println("PASS full Studio APK "+entry);
        }
        System.out.println("PASS APK list, extract, patch, rebuild, readback, preserved code, no overwrite, cancellation");
    }
}
