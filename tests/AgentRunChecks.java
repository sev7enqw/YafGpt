package local.yaf.studio;

import java.io.*;
import java.util.*;
import org.json.*;

public class AgentRunChecks {
    static void check(boolean value){if(!value)throw new AssertionError();}
    static Workspace w;
    static String digest(String key){
        try{return AgentChecklist.fingerprint(w,key);}catch(IOException invalid){return null;}
    }
    static class Test extends AutonomyChecks.Test {
        Test(String saved,Provider p){super(saved,p);}
        JSONArray schemas()throws Exception{return new JSONArray("[{tools:[{name:milestones},{name:write},{name:run}]}]");}
        String projectDigest(String target){return digest(target);}
        String invoke(String name,JSONObject args)throws Exception{
            events.add(name);
            if(name.equals("write"))return w.write(args.getString("path"),args.getString("text"));
            if(name.equals("run"))return "exit 0 • 1 ms\n42";
            throw new AssertionError(name);
        }
    }
    static JSONArray declare(int i,String steps)throws Exception{
        return LoopChecks.call(i,"milestones",new JSONObject().put("steps",steps).toString());
    }
    static void budgets(){
        AgentBudget b=new AgentBudget("grant",1000,10,47,2);
        check(b.canRecover("grant",2000,1010));
        check(!b.canRecover("",2000,1010)&&!b.canRecover("new",2000,1010));
        check(!b.canRecover("grant",999,11)&&!b.canRecover("grant",1001,9));
        check(!b.canRecover("grant",1000+AgentBudget.TTL,10+AgentBudget.TTL));
        check(!b.canRecover("grant",62000,11));
        b.restarts++;check(!b.canRecover("grant",2000,1010));b.restarts--;
        b.used++;check(!b.canRecover("grant",2000,1010));
        check(AgentBudget.delay(0)==1500&&AgentBudget.delay(6)==30000);
    }
    public static void main(String[] args)throws Exception{
        budgets();
        w=new Workspace(new File(args[0]),"Agent");
        int[] turn={0};
        Test first=new Test(null,(m,h,t)->{
            switch(turn[0]++){
                case 0:return declare(0,"file sum.py\nrun sum.py");
                case 1:return LoopChecks.call(1,"write","{path:'sum.py',text:'print(42)'}");
                case 2:return LoopChecks.call(2,"run","{path:'sum.py'}");
                default:throw new java.net.ConnectException();
            }
        });
        try{first.run("test");throw new AssertionError();}catch(java.net.ConnectException expected){}
        check(first.delays==3&&first.events.equals(Arrays.asList("write","run")));
        AgentChecklist done=new AgentChecklist(new JSONArray(first.saved));
        check(done.targets.size()==2&&done.missing(AgentRunChecks::digest).isEmpty());
        w.write("sum.py","print(43)");
        check(done.missing(AgentRunChecks::digest).size()==2);
        turn[0]=0;
        Test second=new Test(first.saved,(m,h,t)->{
            switch(turn[0]++){
                case 0:return AutonomyChecks.answer();
                case 1:
                    check(h.getJSONObject(h.length()-1).getString("content").startsWith(AgentChecklist.REVIEW));
                    return LoopChecks.call(3,"write","{path:'sum.py',text:'print(6*7)'}");
                case 2:return LoopChecks.call(4,"run","{path:'sum.py'}");
                default:return AutonomyChecks.answer();
            }
        });
        second.run("test");
        check(second.status.equals("COMPLETED")&&second.events.equals(Arrays.asList("write","run")));
        AgentChecklist saved=new AgentChecklist(new JSONArray(second.saved));
        check(saved.repairs==1&&saved.missing(AgentRunChecks::digest).isEmpty());
        java.nio.file.Files.delete(w.root.resolve("sum.py"));
        Test blocked=new Test(second.saved,(m,h,t)->AutonomyChecks.answer());
        check(blocked.run("test").contains("Проверка не пройдена"));
        check(blocked.status.equals("REVIEW")&&new AgentChecklist(new JSONArray(blocked.saved)).repairs==2);
        JSONArray changed=new JSONArray(blocked.saved).put(new JSONObject().put("role","user").put("content","new goal"));
        check(new AgentChecklist(changed).targets.isEmpty());
        for(String invalid:new String[]{"","file /x","run x/../y","run .","file a\\b","file x|y","file x\ninvalid","file x\nrun "})
            try{done.declare(invalid);throw new AssertionError(invalid);}catch(AgentOrchestrator.Failure ok){}
        Test refused=new Test(null,(m,h,t)->h.length()==1?declare(0,"file absent.txt"):AutonomyChecks.answer()){
            boolean share(String n,String s){return false;}
        };
        refused.run("test");
        check(new AgentChecklist(new JSONArray(refused.saved)).targets.isEmpty());
        System.out.println("PASS grant, time, restart & request ceilings, paired write/run, interrupted inference, changed file, repair, deletion, review, steering and withheld plan");
    }
}
