package local.yaf.studio;

import java.io.File;
import org.json.*;

public class ExperienceChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static JSONArray pair(String kind,JSONObject info)throws Exception{
        return LoopChecks.call(1,kind,"{}").put(new JSONObject().put("type","function_call_output")
            .put("call_id","c1").put("output",new JSONObject().put("ok",true).put("result",info.toString()).toString()));
    }
    public static void main(String[] args)throws Exception{
        Workspace w=new Workspace(new File(args[0]),"Learning");
        String path="tools/convert.py";
        w.write(path,"print('private')");
        long now=100000;
        Experience memory=new Experience("broken",now);
        int[] turns={0};
        AutonomyChecks.Test agent=new AutonomyChecks.Test(null,(m,h,t)->turns[0]++==0?
            LoopChecks.call(1,"check_program","{program:'tools/convert.py',filename:'private.txt',sample:'private',expected:'private'}"):
            AutonomyChecks.answer()){
            String invoke(String name,JSONObject a){return "PASS • 1 мс";}
            String projectDigest(String target){
                try{return AgentChecklist.fingerprint(w,target);}catch(Exception e){throw new AssertionError(e);}
            }
            void learn(JSONArray history,String status){memory.observe(history,status);}
        };
        agent.run("private");
        check(memory.hints().contains("check_program PASS txt")&&!memory.save().contains("private"));
        Experience restored=new Experience(memory.save(),now+1);
        restored.validate(target->AgentChecklist.fingerprint(w,"run "+target),false);
        check(restored.hints().contains(path));
        check(new Experience(memory.save(),now+Experience.TTL).entries.isEmpty());
        w.write(path,"print(2)");
        restored.validate(target->AgentChecklist.fingerprint(w,"run "+target),true);
        check(restored.entries.isEmpty());
        JSONArray fail=LoopChecks.call(2,"run","{path:'tools/convert.py'}").put(new JSONObject()
            .put("type","function_call_output").put("call_id","c2").put("output","{ok:false}"));
        memory.observe(fail,"REVIEW");
        check(memory.entries.isEmpty());
        JSONObject info=new JSONObject("{package:'org.demo',versionStamp:'7-42',layout:'main',nodes:[{id:'id/title',text:'private',background:'color/bg',tint:'private'}]}");
        JSONArray layout=pair("apk_layout",info);
        memory.observe(layout,"REVIEW");
        check(memory.entries.isEmpty());
        memory.observe(pair("apk_layout",info).put(new JSONObject().put("role","user")),"COMPLETED");
        check(memory.entries.isEmpty());
        memory.observe(layout,"ANSWER");
        check(memory.hints().contains("main id/title color/bg")&&!memory.save().contains("private"));
        info.put("backgroundRoutes",new JSONArray("[{tool:'fs_send',eligible:true},{tool:'private',eligible:true},{tool:'provider_export',eligible:false}]"));
        memory.observe(pair("app_routes",info),"COMPLETED");
        check(memory.hints().contains("fs_send")&&!memory.save().contains("private")&&!memory.hints().contains("provider_export"));
        memory.validate(pkg->"7-42",true);
        check(memory.entries.size()==2);
        memory.validate(pkg->"8-44",true);
        check(memory.entries.isEmpty());
        memory.observe(pair("apk_layout",info.put("layout","foo\nprivate")),"ANSWER");
        check(memory.entries.isEmpty());
        for(int i=0;i<20;i++)memory.observe(pair("apk_layout",info.put("layout","screen"+i)),"ANSWER");
        check(memory.entries.size()==8&&!memory.hints().contains("screen0 "));
        memory.validate(pkg->{throw new AssertionError();},false);
        check(memory.entries.isEmpty());
        String tool="tools/demo.yaf.json";
        w.write(tool,"fixture");
        String hash=AgentChecklist.fingerprint(w,"run "+tool);
        JSONArray actions=LoopChecks.call(10,"register_tool","{path:'tools/demo.yaf.json'}");
        JSONObject result=new JSONObject().put("ok",true).put("projectDigest",hash)
            .put("result","{registered:true,testsPassed:2}");
        actions.put(new JSONObject().put("type","function_call_output").put("call_id","c10").put("output",result.toString()));
        memory.observe(actions,"COMPLETED");
        memory.validate(target->hash,false);
        check(memory.hints().contains("package tests=2"));
        actions.put(LoopChecks.call(11,"patch","{path:'tools/demo.yaf.json'}").getJSONObject(0));
        actions.put(new JSONObject().put("type","function_call_output").put("call_id","c11").put("output","{ok:true}"));
        check(!AgentOrchestrator.unverifiedRuns(actions).isEmpty());
        actions.put(LoopChecks.call(12,"register_tool","{path:'tools/demo.yaf.json'}").getJSONObject(0));
        actions.put(new JSONObject().put("type","function_call_output").put("call_id","c12").put("output",result.toString()));
        check(AgentOrchestrator.unverifiedRuns(actions).isEmpty());
        actions.put(LoopChecks.call(13,"use_tool","{path:'tools/demo.yaf.json',input:'private'}").getJSONObject(0));
        actions.put(new JSONObject().put("type","function_call_output").put("call_id","c13")
            .put("output",result.put("result","exit 0 • 2 private").toString()));
        memory.observe(actions,"COMPLETED");
        check(memory.hints().contains("package exit 0")&&!memory.save().contains("private"));
        actions.put(LoopChecks.call(14,"use_tool","{path:'tools/demo.yaf.json',input:'other'}").getJSONObject(0));
        actions.put(new JSONObject().put("type","function_call_output").put("call_id","c14").put("output","{ok:false}"));
        actions.put(LoopChecks.call(15,"use_tool","{path:'tools/demo.yaf.json',input:'private'}").getJSONObject(0));
        actions.put(new JSONObject().put("type","function_call_output").put("call_id","c15").put("output",result.toString()));
        check(AgentOrchestrator.unverifiedRuns(actions).size()==1);
        memory.validate(target->null,false);
        check(memory.entries.isEmpty());
        System.out.println("PASS project memory, provider loop, privacy, expiry, version and failure invalidation");
    }
}
