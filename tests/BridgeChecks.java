package local.yaf.studio;
import java.io.*;
import java.util.*;

public class BridgeChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static class Player implements Playback.Port {
        int sent,waits;boolean responds;
        public Playback.State read(){return new Playback.State(responds&&waits>1?"paused":"playing",2000,Playback.PAUSE|Playback.PLAY);}
        public void dispatch(int action,long ms){check(action==Playback.PAUSE);sent++;}
        public void waitForUpdate(){waits++;}
    }
    static class Folder implements VerifiedTransfer.Destination {
        Map<String,String> names=new HashMap<>();
        boolean corrupt,approved;
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        public void guard(){}
        public void approve(String n,long bytes,String hash){check(bytes==3&&hash.length()==64);approved=true;}
        public Map<String,String> children(){return new HashMap<>(names);}
        public String create(String name){check(approved);names.put("new",name);return "new";}
        public OutputStream output(String id){return data;}
        public InputStream input(String id){return new ByteArrayInputStream(corrupt?new byte[3]:data.toByteArray());}
        public void discard(String id){names.remove(id);}
    }
    static void transfer(Folder f)throws Exception{
        VerifiedTransfer.transfer(new File(System.getProperty("java.io.tmpdir")),new ByteArrayInputStream(new byte[]{1,2,3}),"demo.bin",f);
    }
    public static void main(String[] args)throws Exception{
        Player p=new Player();
        check(!Playback.execute(new Playback.Command("play"),p).sent);
        p.responds=true;
        check(Playback.execute(new Playback.Command("pause"),p).sent&&p.sent==1);
        p.responds=false;
        try{Playback.execute(new Playback.Command("pause"),p);throw new AssertionError();}catch(IOException expected){check(p.sent==2);}
        try{Playback.execute(new Playback.Command("seek 5"),p);throw new AssertionError();}catch(IOException expected){check(p.sent==2);}
        Folder f=new Folder();transfer(f);
        try{transfer(f);throw new AssertionError();}catch(IOException expected){check(f.data.size()==3);}
        Folder damaged=new Folder();damaged.corrupt=true;
        try{transfer(damaged);throw new AssertionError();}catch(IOException expected){check(damaged.names.isEmpty());}
        System.out.println("PASS player readback, duplicate, timeout, unsupported seek, folder hash, collision and cleanup");
    }
}
