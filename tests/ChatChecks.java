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
        Workspace w=new Workspace(new File(args[0]),"Batch");
        w.write("one","1");w.write("two","2");w.write("long","a".repeat(12001));
        check(w.readMany("one|two").equals("one [1]\n1\ntwo [1]\n2\n"));
        for(String bad:new String[]{"../one","one|one","one|","long","one|absent","/abs","one|".repeat(33)+"two"}){
            try{w.readMany(bad);check(false);}catch(IOException ok){}
        }
        System.out.println("PASS continuation bounds/order, local result exclusion and batch read boundaries");
    }
}
