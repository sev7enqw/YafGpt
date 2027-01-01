package local.yaf.studio;

import java.io.*;
import java.net.ConnectException;
import org.json.*;

public class LoopChecks {
    static Workspace w;
    static String saved;
    static int writes;
    static boolean steering,web;
    static JSONArray call(int id,String name,String args)throws Exception{
        return new JSONArray().put(new JSONObject().put("type","function_call").put("call_id","c"+id)
            .put("name",name).put("arguments",args));
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static AgentOrchestrator loop(AgentOrchestrator.Provider provider){
        return new AgentOrchestrator("fixture",saved,provider){
            boolean updateGoal(JSONArray history,boolean finishing)throws Exception{
                if(!steering)return false;
                steering=false;
                history.put(new JSONObject().put("role","user").put("content","stop writing"));
                return true;
            }
            JSONArray schemas()throws Exception{return web?new JSONArray("[{tools:[{name:web_read}]}]"):new JSONArray();}
            void guard(){}
            void save(String s){saved=s;}
            void state(String s){}
            void record(String s){}
            boolean share(String name,String result){return !name.equals("read");}
            String invoke(String name,JSONObject a)throws Exception{
                switch(name){
                    case "write":writes++;return w.write(a.getString("path"),a.getString("text"));
                    case "read":return w.read(a.getString("path"));
                    case "diff":return w.diff(a.getString("path"));
                    default:throw new AssertionError();
                }
            }
        };
    }
    static JSONObject last(JSONArray h)throws Exception{
        return new JSONObject(h.getJSONObject(h.length()-1).getString("output"));
    }
    public static void main(String[] args)throws Exception{
        w=new Workspace(new File(args[0]),"Test");
        w.write("main.js","return a-b");
        w.write("private.txt","withheld-secret");
        String path="{\"path\":\"main.js\"}";
        try{
            loop((m,h,t)->{
                switch(h.length()){
                    case 1:return call(1,"write","{");
                    case 3:check(!last(h).getBoolean("ok"));return call(2,"write","{\"path\":\"main.js\",\"text\":\"return a+b\"}");
                    case 5:check(last(h).getBoolean("ok"));throw new ConnectException();
                    default:throw new AssertionError();
                }
            }).run("repair");
            throw new AssertionError();
        }catch(ConnectException expected){check(writes==1);}
        String result=loop((m,h,t)->{
            switch(h.length()){
                case 5:return call(3,"write","{\"text\":\"return a+b\",\"path\":\"main.js\"}");
                case 7:check(last(h).getString("error").contains("заблокирован"));return call(4,"diff",path);
                case 9:check(last(h).getString("result").contains("-return a-b\n+return a+b"));return call(5,"read","{\"path\":\"private.txt\"}");
                case 11:
                    check(!last(h).getBoolean("ok")&&!h.toString().contains("withheld-secret"));
                    return new JSONArray("[{\"type\":\"message\",\"content\":[{\"text\":\"done\"}]}]");
                default:throw new AssertionError();
            }
        }).run("repair");
        check(writes==1&&result.endsWith("done")&&w.read("main.js").equals("return a+b"));
        try{
            loop((m,h,t)->call(2,"write",path)).run("repair");
            throw new AssertionError();
        }catch(AgentOrchestrator.Failure expected){check(writes==1);}
        saved=null;
        String next=loop((m,h,t)->{
            if(h.length()==1){
                steering=true;
                return call(8,"write","{\"path\":\"other\",\"text\":\"obsolete\"}");
            }
            check(h.length()==2&&h.getJSONObject(1).getString("content").equals("stop writing"));
            return new JSONArray("[{\"type\":\"message\",\"content\":[{\"text\":\"stopped\"}]}]");
        }).run("write");
        check(next.endsWith("stopped")&&writes==1);
        JSONArray history=new JSONArray();
        for(int i=0;i<16;i++)history.put(new JSONObject().put("type","function_call_output")
            .put("call_id","id"+i).put("output",new JSONObject().put("result","a".repeat(10000)).toString()));
        AgentOrchestrator.compact(history);
        check(history.toString().length()<80000&&last(history).getString("result").length()==10000);
        check(new JSONObject(history.getJSONObject(0).getString("output")).getBoolean("truncated"));
        JSONArray start=AgentOrchestrator.initial("fix","test first");
        check(start.length()==2&&start.getJSONObject(0).getString("content").endsWith("test first"));
        check(AgentOrchestrator.observedStatus(start).equals("ANSWER"));
        start.put(new JSONObject().put("type","function_call_output").put("output","{\"ok\":false}"));
        check(AgentOrchestrator.observedStatus(start).equals("REVIEW"));
        start.put(new JSONObject().put("type","function_call_output").put("output","{\"ok\":true}"));
        check(AgentOrchestrator.observedStatus(start).equals("COMPLETED"));
        saved=null;web=true;
        int[] turns={0};
        String unverified=loop((m,h,t)->{
            turns[0]++;
            return new JSONArray("[{type:message,content:[{text:'готово'}]}]");
        }).run("Скачай отчёт с сайта");
        check(turns[0]==2&&unverified.startsWith("Скачивание не подтверждено"));
        JSONArray verified=call(90,"web_download","{}");
        verified.put(new JSONObject().put("type","function_call_output").put("call_id","c90")
            .put("output",new JSONObject().put("ok",true).put("result","Скачано и проверено • inbox/sample").toString()));
        check(AgentOrchestrator.verifiedDownload(verified));
        verified.getJSONObject(0).put("name","read");
        check(!AgentOrchestrator.verifiedDownload(verified));
        System.out.println("PASS single web retry, missing download evidence and unrelated output");
        System.out.println("PASS project instructions and observed statuses");
        System.out.println("PASS superseded call discarded, older results compacted");
        System.out.println("PASS scripted loop: malformed args, disconnect, resume, replay guard, diff, withheld data, duplicate call ID");
    }
}
