package local.yaf.studio;

import java.io.*;
import java.util.UUID;
import java.security.*;

/** Local receipts. Only the opaque key is added to the tool response. */
final class ArtifactLedger {
    interface Open { InputStream read(String source)throws IOException; }
    private final File dir;
    ArtifactLedger(File root,long job){dir=new File(new File(root,"receipts"),Long.toString(job));}

    String save(String name,String source,long size,byte[] hash)throws IOException{
        if(size<=0||hash.length!=32||source.isEmpty())throw new IOException("invalid export");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("receipt directory");
        String id=UUID.randomUUID().toString();
        File file=new File(dir,id);
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(file))){
            out.writeUTF(name);
            out.writeUTF(source);
            out.writeLong(size);
            out.write(hash);
        }catch(IOException ex){file.delete();throw ex;}
        return id;
    }

    static final class Entry {
        final String name,source;
        final long size;
        final byte[] digest;
        Entry(String name,String source,long size,byte[] digest){
            this.name=name;this.source=source;this.size=size;this.digest=digest;
        }
    }
    Entry load(String id,String tool){
        if(!id.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"))return null;
        String suffix=tool.equals("theme_copy")?"apk":tool.matches("provider_export|fs_send|app_export")?"folder":tool.matches("movie|cut_movie|slideshow|join|mute")?"mp4":tool.matches("pack|zip")?"zip":
            tool.equals("pdf")?"pdf":tool.matches("avatar|photo_filter")?"png":tool.equals("jpg")?"jpg":"";
        if(suffix.isEmpty())return null;
        try(DataInputStream entry=new DataInputStream(new FileInputStream(new File(dir,id)))){
            String name=entry.readUTF();
            if(!name.endsWith("."+suffix))return null;
            String source=entry.readUTF();
            long size=entry.readLong();
            byte[] expected=new byte[32];
            entry.readFully(expected);
            if(size<=0||source.isEmpty()||entry.read()!=-1)return null;
            return new Entry(name,source,size,expected);
        }catch(IOException|RuntimeException ex){return null;}
    }
    boolean verify(String id,String tool,Open open,ExportStore.Guard guard)throws InterruptedException{
        guard.check();
        Entry file=load(id,tool);
        if(file==null)return false;
        long remaining=file.size;
        String source=file.source;
        byte[] expected=file.digest;
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try(InputStream in=open.read(source)){
                if(in==null)return false;
                byte[] buffer=new byte[65536];
                while(remaining>0){
                    guard.check();
                    int n=in.read(buffer,0,(int)Math.min(buffer.length,remaining));
                    if(n<=0)return false;
                    digest.update(buffer,0,n);
                    remaining-=n;
                }
                return in.read()==-1&&MessageDigest.isEqual(expected,digest.digest());
            }
        }catch(IOException|RuntimeException|NoSuchAlgorithmException ex){return false;}
    }
}
