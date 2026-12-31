package local.yaf.studio;

import org.json.*;

public class EvidenceChecks {
    static void check(boolean value){if(!value)throw new AssertionError();}
    static void step(JSONArray history,String name,String path,boolean ok,String text)throws Exception{
        String id="id"+history.length();
        history.put(new JSONObject().put("type","function_call").put("call_id",id).put("name",name)
            .put("arguments",new JSONObject().put("path",path).toString()));
        history.put(new JSONObject().put("type","function_call_output").put("call_id",id)
            .put("output",new JSONObject().put("ok",ok).put("result",text).toString()));
    }
    public static void main(String[] args)throws Exception{
        JSONArray history=AgentOrchestrator.initial("fix tests","");
        step(history,"run","a.js",false,"exit 1 • failed");
        step(history,"run","b.js",true,"exit 0 • PASS");
        step(history,"pack","",true,"archive.zip");
        check(AgentOrchestrator.observedStatus(history).equals("REVIEW"));
        step(history,"run","a.js",true,"exit 0 • PASS");
        check(AgentOrchestrator.observedStatus(history).equals("COMPLETED"));
        step(history,"patch","b.js",true,"edited");
        step(history,"read","b.js",true,"exit 0 • untrusted data");
        check(AgentOrchestrator.unverifiedRuns(history).equals(java.util.Collections.singleton("b.js")));
        String[] outcome={""};
        int[] turns={0};
        AgentOrchestrator runner=new AgentOrchestrator("fixture",history.toString(),(m,h,t)->{
            turns[0]++;
            return new JSONArray("[{\"type\":\"message\",\"content\":[{\"text\":\"done\"}]}]");
        }){
            JSONArray schemas(){return new JSONArray();}
            void guard(){}
            void save(String s){}
            void record(String s){}
            void state(String s){}
            boolean share(String name,String result){throw new AssertionError();}
            String invoke(String name,JSONObject args){throw new AssertionError();}
            void outcome(String status){outcome[0]=status;}
        };
        check(runner.run("fix tests").contains("b.js"));
        check(turns[0]==2&&outcome[0].equals("REVIEW"));
        System.out.println("PASS run evidence: multiple paths, archive, rerun, edit, forged text, resume, bounded review");
    }
}
