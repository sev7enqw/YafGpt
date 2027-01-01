package local.yaf.studio;
import java.io.*;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;

final class Versions {
    static String digest(String text)throws IOException{
        try{
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(text.getBytes("UTF-8"));
            StringBuilder out=new StringBuilder();
            for(byte b:bytes)out.append(Integer.toHexString(256+(b&255)).substring(1));
            return out.toString();
        }catch(java.security.NoSuchAlgorithmException ex){throw new IOException(ex);}
    }
    static Path folder(Workspace w,String name)throws IOException{
        Workspace.safe(w.root,name);
        String project=w.root.getFileName().toString();
        Path base=w.history.getParent().resolveSibling("versions").resolve(project);
        return Workspace.safe(base,digest(name));
    }
    static List<String> list(Workspace w,String name)throws IOException{
        String[] files=folder(w,name).toFile().list();
        List<String> ids=new ArrayList<>();
        if(files!=null)for(String id:files)if(id.matches("[0-9]{13}-[a-f0-9]{64}"))ids.add(id);
        ids.sort(Collections.reverseOrder());return ids;
    }
    static final long PROJECT_LIMIT=32L<<20;
    // Never evict another file's recovery point to make a write succeed.
    static void reserve(Path project,long bytes,long limit)throws IOException{
        if(bytes>limit)throw new IOException("snapshot quota");
        if(!java.nio.file.Files.exists(project))return;
        if(java.nio.file.Files.isSymbolicLink(project))throw new IOException("link");
        int count=0;
        try(java.util.stream.Stream<Path> paths=java.nio.file.Files.walk(project,2)){
            Iterator<Path> entries=paths.iterator();
            while(entries.hasNext()){
                Workspace.check();
                Path p=entries.next();
                if(java.nio.file.Files.isSymbolicLink(p))throw new IOException("link");
                if(java.nio.file.Files.isDirectory(p))continue;
                bytes+=java.nio.file.Files.size(p);
                if(bytes>limit || ++count>=4096)throw new IOException("snapshot quota");
            }
        }catch(UncheckedIOException e){throw e.getCause();}
    }
    static synchronized String save(Workspace w,String name,String text)throws IOException{
        Path dir=folder(w,name);
        String hash=digest(text);
        List<String> ids=list(w,name);
        if(!ids.isEmpty()&&ids.get(0).endsWith(hash)&&read(w,name,ids.get(0)).equals(text))return ids.get(0);
        long time=System.currentTimeMillis();
        if(!ids.isEmpty())time=Math.max(time,Long.parseLong(ids.get(0).substring(0,13))+1);
        if(time>9999999999999L)throw new IOException("version clock");
        reserve(dir.getParent(),text.getBytes("UTF-8").length,PROJECT_LIMIT);
        String id=time+"-"+hash;
        Workspace.atomic(Workspace.safe(dir,id),text);
        if(!read(w,name,id).equals(text))throw new IOException("snapshot verification");
        for(int i=11;i<ids.size();i++)java.nio.file.Files.deleteIfExists(Workspace.safe(dir,ids.get(i)));
        return id;
    }
    static String read(Workspace w,String name,String id)throws IOException{
        if(!id.matches("[0-9]{13}-[a-f0-9]{64}"))throw new IOException("version");
        String text=Workspace.text(Workspace.safe(folder(w,name),id));
        if(!id.endsWith(digest(text)))throw new IOException("corrupt");
        return text;
    }
}
