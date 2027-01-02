package local.yaf.studio;

import org.json.*;
import java.util.*;

/** Script the provider, including premature final answers. Exercise the real completion decision. */
public class CompletionChecks {
    static final String APP="{app:Notes,query:'',offset:'0'}";
    static final String BUILD="{app:Notes,apkSha256:'bad',changes:'[]'}";
    static final String SAMPLE="{program:'tools/a.js',filename:x,sample:'1',expected:'1'}";
    static final String WRITE="{path:'tools/a.js',text:'print(1)'}";
    static final String READ="{path:'notes.txt'}";
    static int errors;
    static void scenario(String label,String expected,String... actions)throws Exception{
        int[] step={0};
        AutonomyChecks.Test agent=new AutonomyChecks.Test(null,(m,h,t)->{
            int i=step[0];
            step[0]+=2;
            if(i>=actions.length)return AutonomyChecks.answer();
            return LoopChecks.call(i,actions[i],actions[i+1]);
        }){
            JSONArray schemas()throws Exception{
                return new JSONArray("[{tools:[{name:environment},{name:outcomes},{name:apk_palette},{name:apk_theme},{name:check_program},{name:read},{name:write},{name:run}]}]");
            }
            boolean verifyReceipt(String id,String tool){return id.equals("saved")&&tool.equals("apk_theme");}
            String invoke(String name,JSONObject a)throws Exception{
                events.add(name);
                if(name.equals("apk_theme")){
                    if(a.optString("apkSha256").equals("bad"))throw new Failure("build failed");
                    return "{signed:true,buildId:"+a.getString("apkSha256")+",parts:[base],edits:[background]}";
                }
                if(name.equals("check_program")){
                    if(Collections.frequency(events,name)==1)throw new Failure("sandbox stopped");
                    return "PASS • 1";
                }
                if(name.equals("run"))return "exit 0 • 1 мс";
                return "ok";
            }
        };
        agent.run(label);
        System.out.println(label+" -> "+agent.status);
        if(!expected.equals(agent.status))errors++;
    }
    public static void main(String[] args)throws Exception{
        JSONArray refused=AgentOrchestrator.initial("verify","");
        EvidenceChecks.step(refused,"read","restricted",false,"");
        refused.getJSONObject(refused.length()-1).put("output",new JSONObject()
            .put("ok",false).put("error","Result withheld by user; do not retry").toString());
        EvidenceChecks.step(refused,"read","public",true,"not a delivery");
        JSONObject[] summary={null};
        AutonomyChecks.Test resumed=new AutonomyChecks.Test(refused.toString(),(m,h,t)->AutonomyChecks.answer()){
            void remember(JSONObject value){summary[0]=value;}
        };
        resumed.run("verify");
        if(!"REVIEW".equals(resumed.status)||!resumed.events.isEmpty()||!"REVIEW".equals(summary[0].getString("state"))
            ||summary[0].toString().contains("restricted"))throw new AssertionError("withheld result on resume");
        System.out.println("PASS restored refusal followed by successful read, no replay, summary stays REVIEW");
        scenario("Собери изменённую копию Notes","REVIEW","apk_palette",APP);
        scenario("Сборка не удалась","REVIEW","apk_palette",APP,"apk_theme",BUILD,"read",READ);
        scenario("Напиши и протестируй tools/a.js","REVIEW","outcomes","{kinds:'program|test'}","write",WRITE,"run","{path:'b.js'}");
        scenario("Проверь tools/a.js","REVIEW","check_program",SAMPLE,"read",READ);
        scenario("Проверка восстановилась","COMPLETED","check_program",SAMPLE,"check_program",SAMPLE);
        scenario("Проверен нужный файл","COMPLETED","outcomes","{kinds:'program|test'}","write",WRITE,"run","{path:'tools/a.js'}");
        scenario("Устаревшая проверка","REVIEW","write",WRITE,"run","{path:'tools/a.js'}","patch","{path:'tools/a.js'}","run","{path:'b.js'}");
        scenario("Комплект удалён","REVIEW","apk_theme",BUILD.replace("bad","deleted"));
        scenario("Комплект подтверждён","COMPLETED","apk_theme",BUILD.replace("bad","saved"));
        scenario("Сборка исправлена","COMPLETED","apk_theme",BUILD,"apk_theme",BUILD.replace("bad","saved"));
        scenario("Только анализ","ANSWER","outcomes","{kinds:inspection}","apk_palette",APP);
        JSONArray history=AgentOrchestrator.initial("test","");
        EvidenceChecks.step(history,"run","a.js",false,"exit 1");
        history.put(new JSONObject().put("role","user").put("content","Теперь только прочитай b.txt"));
        EvidenceChecks.step(history,"read","b.txt",true,"text");
        if(!AgentOrchestrator.unverifiedRuns(history).isEmpty())throw new AssertionError("superseded run");
        EvidenceChecks.step(history,"run","a.js",true,"exit 0 • 1");
        JSONObject row=history.getJSONObject(history.length()-1);
        row.put("output",new JSONObject(row.getString("output")).put("projectDigest","original").toString());
        if(!new Delivery(history,(k,n)->false,path->"different").missing().contains("test"))
            throw new AssertionError("changed program");
        if(!new Delivery(history,(k,n)->false,path->"original").missing().isEmpty())
            throw new AssertionError("current program");
        if(errors!=0)throw new AssertionError("Wrong completion statuses: "+errors);
    }
}
