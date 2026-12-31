package local.yaf.studio;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;

// Directory only. Never extract, load code, follow links or open a path from an entry.
final class ArchiveInfo {
    static JSONObject inspect(File input)throws Exception{
        if(input.length()>64L*1024*1024)throw new IOException("64 MiB");
        try(ZipFile zip=new ZipFile(input)){
            if(zip.size()>12000)throw new IOException("Too many entries");
            Enumeration<? extends ZipEntry> it=zip.entries();
            JSONArray sample=new JSONArray();
            Set<String> abi=new TreeSet<>();
            int dex=0,libs=0,assets=0,resources=0;
            while(it.hasMoreElements()){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                String name=it.nextElement().getName();
                if(name.matches("classes[0-9]*[.]dex"))dex++;
                if(name.startsWith("res/"))resources++;
                if(name.startsWith("assets/"))assets++;
                if(name.matches("lib/[a-zA-Z0-9_-]{1,32}/[^/]+[.]so")){
                    libs++;if(abi.size()<16)abi.add(name.split("/")[1]);
                }
                if(sample.length()<32&&name.length()<=150)sample.put(name);
            }
            return new JSONObject().put("bytes",input.length()).put("entries",zip.size())
                .put("androidManifest",zip.getEntry("AndroidManifest.xml")!=null)
                .put("dexFiles",dex).put("nativeLibraries",libs).put("abis",new JSONArray(abi))
                .put("resources",resources).put("assets",assets).put("sampleUntrustedNames",sample);
        }
    }
}
