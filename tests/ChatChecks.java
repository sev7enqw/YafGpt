package local.yaf.studio;
import org.json.*;
import java.io.*;
public class ChatChecks {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        JSONArray past=new JSONArray();
        for(int i=10;i>=1;i--)past.put(new JSONArray().put("q"+i).put("Ответ модели • a"+i));
        JSONArray prompt=AgentOrchestrator.initial("next","rules");
        JSONArray merged=AgentOrchestrator.continueChat(prompt,past);
        check(merged.length()==18&&merged.getJSONObject(0).getString("content").equals("q3"));
        check(merged.getJSONObject(15).getString("content").equals("a10"));
        check(merged.getJSONObject(17).getString("content").equals("next"));
        JSONArray unsafe=new JSONArray().put(new JSONArray().put("/read token").put("Ответ модели • secret"))
            .put(new JSONArray().put("q").put("error secret"));
        check(!AgentOrchestrator.continueChat(prompt,unsafe).toString().contains("secret"));
        JSONArray legacy=new JSONArray().put(new JSONArray().put("ask").put("Предупреждение. Ответ модели • old"));
        check(AgentOrchestrator.continueChat(prompt,legacy).toString().contains("Предупреждение. old"));
        JSONArray history=AgentOrchestrator.initial("original","");
        EvidenceChecks.step(history,"read","old",true,"secret");
        history.put(new JSONObject().put("role","user").put("content","only this"));
        for(int i=0;i<8;i++)EvidenceChecks.step(history,"write","file"+i,true,"secret");
        JSONObject output=history.getJSONObject(history.length()-1);
        output.put("output",new JSONObject(output.getString("output")).put("receipt","abc-123").put("projectDigest","digest7").toString());
        EvidenceChecks.step(history,"run","private",false,"secret");
        JSONObject turn=AgentOrchestrator.turnSummary(history,"REVIEW","partial","warning");
        check(turn.getJSONArray("steps").length()==6&&!turn.toString().contains("file1"));
        JSONArray rows=new JSONArray().put(new JSONArray().put("original").put("secret").put(turn));
        JSONArray next=AgentOrchestrator.continueChat(prompt,rows);
        for(String word:new String[]{"only this","file7","abc-123","digest7","REVIEW","warning","partial","run"})
            check(next.toString().contains(word));
        check(!next.toString().contains("secret")&&!next.toString().contains("private"));
        check(AgentOrchestrator.observedStatus(next).equals("ANSWER")&&new Delivery(next).done.isEmpty());
        System.out.println("PASS structured chat, legacy warning, goal revision, bounded metadata, no evidence replay");
        Workspace w=new Workspace(new File(args[0]),"Batch");
        w.write("one","1");w.write("two","2");w.write("long","a".repeat(12001));
        check(w.readMany("one|two").equals("one [1]\n1\ntwo [1]\n2\n"));
        for(String bad:new String[]{"../one","one|one","one|","long","one|absent","/abs","one|".repeat(33)+"two"}){
            try{w.readMany(bad);check(false);}catch(IOException ok){}
        }
        System.out.println("PASS continuation bounds/order, local result exclusion and batch read boundaries");
    }
}
