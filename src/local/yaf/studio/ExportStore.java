package local.yaf.studio;

import java.io.*;
import java.security.*;

/** Stage once, verify the destination before exposing it, retain a private copy on failure. */
final class ExportStore {
    interface Writer {void save(OutputStream out)throws Exception;}
    interface Guard {void check()throws InterruptedException;}
    interface Publisher<T> {T publish(File file,byte[] hash)throws Exception;}
    static final class Result<T>{
        final T published;
        final File local;
        final long size;
        final String failure;
        final byte[] hash;
        Result(T published,File local,long size,String failure,byte[] hash){
            this.hash=hash.clone();
            this.published=published;this.local=local;this.size=size;this.failure=failure;
        }
    }
    static <T> Result<T> save(File dir,String name,Writer writer,Guard guard,Publisher<T> publisher)throws Exception{
        guard.check();
        if(!name.matches("Yaf-[a-f0-9]{8}[.](png|pdf|zip|mp4|apk)"))throw new IOException("name");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("exports");
        File staged=File.createTempFile("pending-", ".tmp",dir);
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try(OutputStream out=new DigestOutputStream(new FileOutputStream(staged),digest)){
                writer.save(out);
            }
            guard.check();
            byte[] expected=digest.digest();
            long size=staged.length();
            if(size==0)throw new IOException("empty");
            String failure="volume offline";
            try{
                T uri=publisher.publish(staged,expected);
                if(uri!=null)return new Result<>(uri,null,size,null,expected);
            }catch(IllegalArgumentException|SecurityException|IOException ex){
                failure=ex.getClass().getSimpleName();
            }
            guard.check();
            verify(guard,new FileInputStream(staged),expected);
            guard.check();
            File local=new File(dir,name);
            java.nio.file.Files.move(staged.toPath(),local.toPath());
            return new Result<>(null,local,size,failure,expected);
        }finally{staged.delete();}
    }
    static void verify(Guard guard,InputStream input,byte[] expected)throws Exception{
        if(input==null)throw new IOException("open");
        try(InputStream in=input){
            MessageDigest actual=MessageDigest.getInstance("SHA-256");
            byte[] b=new byte[65536];int n;
            while((n=in.read(b))!=-1){guard.check();actual.update(b,0,n);}
            if(!MessageDigest.isEqual(expected,actual.digest()))throw new IOException("verification");
        }
    }
}
