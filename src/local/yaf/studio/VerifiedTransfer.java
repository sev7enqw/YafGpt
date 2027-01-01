package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.security.*;

/** A provider copy never overwrites an existing entry and never trusts a successful write alone. */
final class VerifiedTransfer {
    static final long LIMIT=128L<<20;
    interface Destination {
        void guard()throws Exception;
        void approve(String name,long bytes,String sha)throws Exception;
        Map<String,String> children()throws Exception;
        String create(String name)throws Exception;
        OutputStream output(String id)throws Exception;
        InputStream input(String id)throws Exception;
        void discard(String id)throws Exception;
    }
    static String name(String name)throws IOException{
        if(!name.matches("[\\p{L}\\p{N}_-][\\p{L}\\p{N}._ -]{0,89}")||!name.equals(name.trim())||name.endsWith(".")||
           name.getBytes("UTF-8").length>220)throw new IOException("name");
        return name;
    }
    static long copy(InputStream in,OutputStream out,Destination dest,long max)throws Exception{
        if(in==null||out==null)throw new IOException("stream");
        long bytes=0;
        byte[] buffer=new byte[65536];
        int n;
        while((n=in.read(buffer))!=-1){
            dest.guard();
            if(n<=0||(bytes+=n)>max)throw new IOException("quota");
            out.write(buffer,0,n);
        }
        if(bytes==0)throw new IOException("empty");
        return bytes;
    }
    static final class Result {
        final String id,hash;
        final byte[] digest;
        final long bytes;
        Result(String id,String hash,byte[] digest,long bytes){
            this.id=id;this.hash=hash;this.digest=digest;this.bytes=bytes;
        }
    }
    static Result transfer(File cache,InputStream source,String label,Destination dest,byte[] required)throws Exception{
        name(label);
        dest.guard();
        File snapshot=File.createTempFile("outbound-",".tmp",cache);
        try{
            MessageDigest sha=MessageDigest.getInstance("SHA-256");
            long bytes;
            try(OutputStream out=new DigestOutputStream(new FileOutputStream(snapshot),sha)){
                bytes=copy(source,out,dest,Math.min(LIMIT,cache.getUsableSpace()-(16L<<20)));
            }
            byte[] expected=sha.digest();
            if(required!=null&&!MessageDigest.isEqual(required,expected))throw new IOException("source changed");
            String hash=String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,expected));
            dest.approve(label,bytes,hash);
            dest.guard();
            Map<String,String> before=dest.children();
            for(String old:before.values())if(old.equalsIgnoreCase(label))throw new IOException("collision");
            dest.guard();
            String id=dest.create(label);
            if(id==null||id.isEmpty()||before.containsKey(id))throw new IOException("provider reused document");
            Map<String,String> current=dest.children();
            if(!label.equals(current.get(id)))throw new IOException("unconfirmed name");
            try{
                dest.guard();
                try(InputStream in=new FileInputStream(snapshot);OutputStream out=dest.output(id)){
                    if(copy(in,out,dest,bytes)!=bytes)throw new IOException("changed");
                }
                try(InputStream in=dest.input(id);OutputStream sink=new DigestOutputStream(new OutputStream(){
                    public void write(int b){}
                    public void write(byte[] buffer,int offset,int len){}
                },sha)){
                    if(copy(in,sink,dest,bytes)!=bytes||!MessageDigest.isEqual(expected,sha.digest()))
                        throw new IOException("verification");
                }
                dest.guard();
                return new Result(id,hash,expected,bytes);
            }catch(Exception failure){
                try{dest.discard(id);}catch(Exception cleanup){failure.addSuppressed(cleanup);}
                throw failure;
            }
        }finally{snapshot.delete();}
    }
}
