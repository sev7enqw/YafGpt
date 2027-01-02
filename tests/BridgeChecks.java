package local.yaf.studio;
import java.io.*;
import java.util.*;
import org.json.*;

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
        VerifiedTransfer.transfer(new File(System.getProperty("java.io.tmpdir")),new ByteArrayInputStream(new byte[]{1,2,3}),"demo.bin",f,null);
    }
    static void event(JSONArray h,String tool,String args,String data)throws Exception{
        String id="bridge-"+h.length();
        h.put(new JSONObject().put("type","function_call").put("call_id",id).put("name",tool).put("arguments",args));
        h.put(new JSONObject().put("type","function_call_output").put("call_id",id).put("output",data));
    }
    static void evidence()throws Exception{
        JSONArray app=AgentOrchestrator.initial("customize","");
        event(app,"outcomes","{kinds:'apk'}","{ok:true}");
        event(app,"theme_info","{}","{ok:true,result:'success',receipt:'fake'}");
        check(new Delivery(app,(k,t)->true).missing().contains("apk"));
        event(app,"theme_copy","{}","{ok:true,receipt:'apk1'}");
        check(new Delivery(app,(k,t)->k.equals("apk1")&&t.equals("theme_copy")).missing().isEmpty());
        check(new Delivery(app,(k,t)->false).invalidReceipt);
        check(new BridgeHistory(app).latest.equals("apk1"));
        event(app,"pin_shortcut","{}","{ok:true}");
        check(AgentOrchestrator.observedStatus(app).equals("REVIEW"));
        event(app,"theme_copy","{}","{ok:false,error:'Действие отклонено.'}");
        check(new BridgeHistory(new JSONArray(app.toString())).refused.contains("theme_copy"));
        check(Arrays.asList(Delivery.options("application/vnd.android.package-archive")).contains("theme_copy"));
        System.out.println("PASS APK route, proof vs metadata, deleted output, shortcut request, refusal after restart");
        JSONArray h=AgentOrchestrator.initial("export","");
        event(h,"outcomes","{kinds:'folder:2|playback'}","{ok:true}");
        event(h,"read","{}","{ok:true,result:'Проверено чтением • /shared/demo.bin',receipt:'fake'}");
        event(h,"open","{}","{ok:false,error:denied}");
        event(h,"apps","{}","{ok:true}");
        check(!new BridgeHistory(h).unconfirmed);
        event(h,"open","{}","{ok:true}");
        event(h,"apps","{}","{ok:true}");
        check(AgentOrchestrator.observedStatus(h).equals("REVIEW"));
        check(new Delivery(h).done.isEmpty());
        event(h,"avatar","{}","{ok:true,receipt:'source1'}");
        event(h,"provider_export","{path:'@last'}","{ok:true,receipt:'dest'}");
        BridgeHistory first=new BridgeHistory(new JSONArray(h.toString()));
        check(first.latest.equals("source1")&&first.copied.contains(first.key("fs_send",new JSONObject("{path:'/result'}"))));
        event(h,"pdf","{}","{ok:true,receipt:'source2'}");
        BridgeHistory next=new BridgeHistory(h);
        check(!next.copied.contains(next.key("provider_export",new JSONObject("{path:'@last'}"))));
        event(h,"fs_send","{path:'/result'}","{ok:true,receipt:'dest'}");
        check(new Delivery(h,(id,tool)->true).earned("folder")==1);
        check(new Delivery(h,(id,tool)->!id.equals("dest")).invalidReceipt);
        event(h,"fs_send","{path:'/work/file'}","{ok:true,receipt:'dest2'}");
        event(h,"playback","{package:'demo',command:'pause'}","{ok:true,result:'{package:demo,verified:true,state:paused,reportedPositionMs:10}'}");
        check(new Delivery(h,(id,tool)->true).missing().isEmpty());
        event(h,"playback","{package:'other',command:'pause'}","{ok:true,result:'{package:demo,verified:true,state:paused,reportedPositionMs:10}'}");
        check(new Delivery(h,(id,tool)->true).invalidReceipt);
        h.put(new JSONObject().put("role","user").put("content","new task"));
        check(new BridgeHistory(h).latest.isEmpty());
        event(h,"provider_export","{path:'file'}","{ok:false,error:'withheld'}");
        event(h,"player","{}","{ok:true}");
        check(new BridgeHistory(h).blockedCopy&&AgentOrchestrator.observedStatus(h).equals("REVIEW"));
        int[] turns={0};
        DeliveryChecks.Loop retry=new DeliveryChecks.Loop(h.toString(),(m,history,t)->turns[0]++==0?
            LoopChecks.call(77,"fs_send","{path:'/work/file',name:'other.bin'}"):AutonomyChecks.answer());
        retry.run("export");
        check(!retry.events.contains("fs_send")&&retry.status.equals("REVIEW"));
        System.out.println("PASS paired bridge receipts, alias denial across restart, changed task, wrong player, distinct copies, UI handoff then discovery");
    }
    static void partner()throws Exception{
        JSONArray history=AgentOrchestrator.initial("copy","");
        event(history,"outcomes","{kinds:'folder:2'}","{ok:true}");
        event(history,"app_export","{folder:'a',path:'/work/data.txt'}","{ok:true,receipt:'first'}");
        BridgeHistory bridge=new BridgeHistory(history);
        check(bridge.copied.contains(bridge.key("app_export",new JSONObject("{folder:'a',path:'/work/data.txt',name:'other.txt'}"))));
        check(!bridge.copied.contains(bridge.key("app_export",new JSONObject("{folder:'b',path:'/work/data.txt'}"))));
        check(!new Delivery(history,(k,t)->true).missing().isEmpty());
        event(history,"app_export","{folder:'b',path:'/work/data.txt'}","{ok:true,receipt:'second'}");
        check(new Delivery(history,(k,t)->t.equals("app_export")).missing().isEmpty());
        check(new Delivery(history,(k,t)->!k.equals("first")).invalidReceipt);
        event(history,"app_export","{folder:'c',path:'/work/data.txt'}","{ok:false,error:'uncertain'}");
        check(new BridgeHistory(history).blockedCopy);
        event(history,"process_text","{}","{ok:false,error:'cancelled'}");
        event(history,"app_files","{}","{ok:false,error:'Действие отклонено.'}");
        check(new BridgeHistory(history).refused.containsAll(Arrays.asList("app_import","app_files","process_text")));
        check(AgentOrchestrator.observedStatus(history).equals("REVIEW"));
        for(int mask=0;mask<8;mask++){
            boolean read=(mask&1)!=0,write=(mask&2)!=0,mode=(mask&4)!=0;
            JSONArray actions=new JSONArray();
            BridgeCatalog.connections(actions,new JSONArray().put(new JSONObject().put("read",read).put("write",write&&read)),mode);
            check(actions.length()==4);
            check(actions.getJSONObject(0).getBoolean("eligible"));
            check(actions.getJSONObject(1).getBoolean("eligible")==read);
            check(actions.getJSONObject(2).getBoolean("eligible")== (read&&mode));
            check(actions.getJSONObject(3).getBoolean("eligible")== (read&&write&&mode));
        }
        System.out.println("PASS provider routing, two destinations, no fake receipt, ambiguous export blocked, text cancellation and denied inputs");
    }
    public static void main(String[] args)throws Exception{
        partner();
        evidence();
        check(BridgeCatalog.routes(true,false,true,true,true,false,true).length()==0);
        JSONArray denied=BridgeCatalog.routes(false,true,true,true,true,true,false);
        for(int i=0;i<denied.length();i++){
            JSONObject row=denied.getJSONObject(i);
            check(!row.getBoolean("auto")&&row.getBoolean("eligible")==row.getString("tool").equals("player"));
        }
        JSONArray eligible=BridgeCatalog.routes(true,true,true,true,true,true,true);
        check(eligible.length()==5&&eligible.getJSONObject(1).getBoolean("auto")&&!eligible.getJSONObject(2).getBoolean("auto"));
        check(!BridgeCatalog.routes(true,true,false,true,true,false,false).getJSONObject(1).getBoolean("eligible"));
        System.out.println("PASS routes: provider owner, revoked grant, read-only mode, auto scope and selected player");
        Folder clean=new Folder();
        try{VerifiedTransfer.transfer(new File(System.getProperty("java.io.tmpdir")),new ByteArrayInputStream(new byte[]{1,2,3}),
            "demo.bin",clean,new byte[32]);throw new AssertionError();}
        catch(IOException mismatch){check(!clean.approved&&clean.names.isEmpty());}
        Folder revoked=new Folder(){public void guard(){if(approved)throw new SecurityException();}};
        try{transfer(revoked);throw new AssertionError();}catch(SecurityException expected){check(revoked.names.isEmpty());}
        Folder reused=new Folder(){
            public String create(String name){return "old";}
        };
        reused.names.put("old","important.bin");
        try{transfer(reused);throw new AssertionError();}catch(IOException expected){
            check(reused.data.size()==0&&reused.names.containsKey("old"));
        }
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
