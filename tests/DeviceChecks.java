package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.time.*;
import org.json.*;

public class DeviceChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static class Calendar implements Agenda.Port {
        int inserts,queries;boolean approved,decline,revoke,conflict,changed;
        public void guard(){if(approved&&revoke)throw new SecurityException();}
        public List<Agenda.Slot> query(Agenda.Slot s){
            queries++;
            List<Agenda.Slot> list=new ArrayList<>();
            if(approved&&conflict)list.add(s);
            return list;
        }
        public void approve(){if(decline)throw new SecurityException();approved=true;}
        public long insert(){check(approved&&queries==2);inserts++;return 13;}
        public boolean readBack(long id){return id==13&&!changed;}
    }
    static void calendar()throws Exception{
        ZoneId zone=ZoneId.of("Europe/Berlin");
        for(String invalid:new String[]{"2026-03-29T02:30","2026-10-25T02:30","2026-04-31T12:15","2026-02-01T04:00Z"}){
            try{Agenda.instant(invalid,zone);throw new AssertionError();}catch(DateTimeException|IllegalArgumentException expected){}
        }
        try{Agenda.window("2026-07-01T08:30","2026-07-02T09:00",zone,true);throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        Agenda.Slot s=Agenda.window("2026-07-01T08:30","2026-07-01T09:30",zone,true);
        check(s.end-s.start==3600000);
        List<Agenda.Slot> busy=Agenda.busy(new Agenda.Slot(2,20),Arrays.asList(
            new Agenda.Slot(19,22),new Agenda.Slot(6,8),new Agenda.Slot(0,6),new Agenda.Slot(20,23)));
        check(busy.size()==2&&busy.get(0).same(new Agenda.Slot(2,8))&&busy.get(1).same(new Agenda.Slot(19,20)));
        for(int i=0;i<5;i++){
            Calendar c=new Calendar();
            c.decline=i==1;c.revoke=i==2;c.conflict=i==3;c.changed=i==4;
            try{check(Agenda.create(c,s)==13&&i==0);}
            catch(IOException|SecurityException stopped){check(i!=0);}
            check(c.inserts==((i==0||i==4)?1:0));
        }
        JSONArray h=AgentOrchestrator.initial("calendar","");
        BridgeChecks.event(h,"calendar_add","{}","{ok:true,receipt:'event-id'}");
        check(new Delivery(h,(id,name)->false).invalidReceipt);
        check(new Delivery(h,(id,name)->name.equals("calendar_add")&&id.equals("event-id")).done.contains("event"));
        JSONArray failed=AgentOrchestrator.initial("calendar","");
        BridgeChecks.event(failed,"calendar_add","{}","{ok:false,error:'withheld'}");
        BridgeChecks.event(failed,"calendar_busy","{}","{ok:true}");
        JSONArray privateHistory=AgentOrchestrator.initial("private","");
        BridgeChecks.event(privateHistory,"calendar_busy","{}","{ok:false,error:'withheld'}");
        BridgeHistory denied=new BridgeHistory(privateHistory);
        check(denied.blockedCalendar&&denied.refused.contains("calendar_busy"));
        int[] turns={0};
        AutonomyChecks.Test agent=new AutonomyChecks.Test(failed.toString(),(m,hist,tools)->turns[0]++==0?
            LoopChecks.call(70,"calendar_add","{title:changed}"):AutonomyChecks.answer());
        agent.run("calendar");
        check(agent.events.isEmpty()&&agent.status.equals("REVIEW"));
        System.out.println("PASS calendar DST, limits, merged intervals, double check, denial, revoke, conflict, failed readback, stale evidence and restart");
    }
    static class Queue implements Playback.Port {
        long[] ids={11,17,19};
        long active=17,target;
        int sent;
        boolean wrong;
        public Playback.State read(){return new Playback.State("playing",0,Playback.PLAY,active,ids);}
        public void dispatch(int action,long item){target=item;sent++;}
        public void waitForUpdate(){active=wrong?11:target;}
    }
    static void player()throws Exception{
        Queue q=new Queue();
        check(Playback.execute(new Playback.Command("next"),q).sent&&q.active==19);
        try{Playback.execute(new Playback.Command("next"),q);throw new AssertionError();}catch(IOException expected){}
        check(Playback.execute(new Playback.Command("previous"),q).sent&&q.active==17);
        q.wrong=true;
        try{Playback.execute(new Playback.Command("next"),q);throw new AssertionError();}catch(IOException expected){}
        check(q.sent==3&&q.active==11);
        q.ids=new long[]{11,17,11};
        try{Playback.execute(new Playback.Command("next"),q);throw new AssertionError();}catch(IOException expected){}
        check(q.sent==3);
        JSONArray h=AgentOrchestrator.initial("next","");
        BridgeChecks.event(h,"playback","{package:demo,command:next}","{ok:true,result:'{package:demo,verified:true,sent:true,verifiedCommand:next}'}");
        check(new Delivery(h).done.contains("playback"));
        BridgeChecks.event(h,"playback","{package:demo,command:previous}","{ok:true,result:'{package:demo,verified:true,sent:true,verifiedCommand:next}'}");
        check(new Delivery(h).invalidReceipt);
        System.out.println("PASS adjacent player selection, end, reverse, wrong item, duplicate queue ID, receipt mismatch");
    }
    static void workflow(boolean changed)throws Exception{
        int[] step={0};
        AutonomyChecks.Test agent=new AutonomyChecks.Test(null,(model,h,t)->{
            int n=step[0]++;
            switch(n){
                case 0:return LoopChecks.call(n,"device_actions","{}");
                case 1:return AutonomyChecks.answer();
                case 2:
                    check(h.getJSONObject(h.length()-1).getString("role").equals("developer"));
                    return LoopChecks.call(n,"calendar_busy","{start:'2028-04-04T11:00',end:'2028-04-04T15:00'}");
                case 3:
                    JSONObject out=new JSONObject(h.getJSONObject(h.length()-1).getString("output"));
                    check(new JSONObject(out.getString("result")).getJSONArray("busy").length()==0);
                    return LoopChecks.call(n,"calendar_add","{start:'2028-04-04T11:00',end:'2028-04-04T12:00',title:Test}");
                default:return AutonomyChecks.answer();
            }
        }){
            JSONArray schemas()throws Exception{
                return new JSONArray("[{tools:[{name:environment},{name:device_actions},{name:calendar_busy},{name:calendar_add}]}]");
            }
            String receiptId(){return events.get(events.size()-1).equals("calendar_add")?"token":null;}
            boolean verifyReceipt(String id,String tool){return !changed&&id.equals("token")&&tool.equals("calendar_add");}
            String invoke(String name,JSONObject args)throws Exception{
                events.add(name);
                if(name.equals("device_actions"))return BridgeCatalog.device(true,false,false,false,false,false,true,true,true,false).toString();
                if(name.equals("calendar_busy"))return "{busy:[]}";
                if(name.equals("calendar_add"))return "{verified:true}";
                throw new AssertionError(name);
            }
        };
        agent.run("Check schedule and create event");
        check(agent.events.equals(Arrays.asList("device_actions","calendar_busy","calendar_add")));
        check(agent.status.equals(changed?"REVIEW":"COMPLETED"));
        System.out.println("PASS premature answer -> replan -> calendar read -> one write -> "+agent.status);
    }
    static void providers()throws Exception{
        int[] opens={0},checks={0};
        String read=ProviderRetry.read(()->checks[0]++,()->{
            if(++opens[0]==1)throw new ProviderRetry.Disconnected(null);
            return "snapshot";
        });
        check(read.equals("snapshot")&&opens[0]==2&&checks[0]>=2);
        opens[0]=0;
        try{
            ProviderRetry.read(()->{},()->{opens[0]++;throw new ProviderRetry.Disconnected(null);});
            throw new AssertionError();
        }catch(ProviderRetry.Disconnected expected){check(opens[0]==2);}
        opens[0]=0;
        try{
            ProviderRetry.read(()->{if(opens[0]!=0)throw new SecurityException();},()->{
                opens[0]++;throw new ProviderRetry.Disconnected(null);
            });
            throw new AssertionError();
        }catch(SecurityException expected){check(opens[0]==1);}
        opens[0]=0;
        try{
            ProviderRetry.read(()->{},()->{opens[0]++;throw new IOException("bad query");});
            throw new AssertionError();
        }catch(IOException expected){check(opens[0]==1);}
        opens[0]=0;
        try{
            ProviderRetry.read(()->{},()->{opens[0]++;Thread.currentThread().interrupt();throw new ProviderRetry.Disconnected(null);});
            throw new AssertionError();
        }catch(InterruptedException stopped){check(opens[0]==1);}
        Calendar failed=new Calendar(){
            public long insert(){inserts++;throw new IllegalStateException("unknown write status");}
        };
        try{Agenda.create(failed,new Agenda.Slot(10,20));throw new AssertionError();}
        catch(IllegalStateException expected){check(failed.inserts==1);}
        System.out.println("PASS provider recovery, bounded retry, revoked grant, invalid query, cancellation, no ambiguous write replay");
    }
    public static void main(String[] args)throws Exception{
        providers();calendar();player();workflow(false);workflow(true);
        for(int mask=0;mask<256;mask++){
            boolean write=(mask&1)>0,read=(mask&2)>0,grant=(mask&4)>0,session=(mask&8)>0;
            boolean calendar=(mask&16)>0,modify=(mask&32)>0,auto=(mask&64)>0,gallery=(mask&128)>0;
            JSONArray actions=BridgeCatalog.device(write,read,grant,auto,session,auto,calendar,modify,auto,gallery);
            check(actions.length()==10);
            for(int i=0;i<actions.length();i++){
                JSONObject row=actions.getJSONObject(i);
                String tool=row.getString("tool");
                boolean expected=tool.equals("player")?session:tool.equals("playback")?session&&write:
                    tool.equals("calendar_busy")?calendar:tool.equals("calendar_add")?calendar&&write&&modify:
                    tool.equals("import_file")?write&&read:tool.matches("provider_export|fs_send")?write&&read&&grant:
                    tool.equals("photos")?gallery:true;
                check(row.getBoolean("eligible")==expected&&row.has("access")&&row.has("cost")&&row.has("verification")&&row.has("fallback"));
                if(row.getBoolean("auto"))check(auto&&expected&&!tool.equals("calendar_add"));
            }
        }
        CompletionChecks.scenario("Только каталог","ANSWER","device_actions","{}");
        if(CompletionChecks.errors!=0)throw new AssertionError();
        System.out.println("PASS 256 device action grant combinations, discovery alone is not a completed action");
    }
}
