package local.yaf.studio;

import org.json.*;
import java.util.*;

public class AutonomyChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static JSONArray answer()throws Exception{return new JSONArray("[{type:message,content:[{text:'end'}]}]");}
    static JSONArray calls(int start,String... names)throws Exception{
        JSONArray list=new JSONArray();
        for(String name:names)list.put(LoopChecks.call(start++,name,"{}").getJSONObject(0));
        return list;
    }
    static class Test extends AgentOrchestrator {
        List<String> events=new ArrayList<>();
        String saved,status;
        int delays;
        Test(String checkpoint,Provider provider){super("fixture",checkpoint,provider);}
        int retryBudget(){return 3;}
        void retryDelay(int n){delays++;}
        void guard()throws InterruptedException{}
        void record(String s){}
        void state(String s){}
        void outcome(String s){status=s;}
        void save(String s){saved=s;}
        JSONArray schemas()throws Exception{return new JSONArray("[{tools:[{name:environment}]}]");}
        boolean share(String n,String s){return true;}
        String invoke(String name,JSONObject args)throws Exception{
            events.add(name);
            if(name.equals("broken"))throw new Failure("failed");
            return name;
        }
    }
    public static void main(String[] args)throws Exception{
        for(boolean granted:new boolean[]{false,true}){
            int[] n={0};
            Test vision=new Test(null,(m,h,t)->{
                int step=n[0]++;
                check(h.toString().contains("TEST_PIXELS")==(step==1&&granted));
                if(step==0)return LoopChecks.call(1,"view_image","{path:sample}");
                if(step==1&&granted){
                    JSONObject image=h.getJSONObject(h.length()-1).getJSONArray("content").getJSONObject(1);
                    check(image.getString("type").equals("input_image"));
                    return LoopChecks.call(2,"tree","{}");
                }
                return answer();
            }){
                String image;
                String imageForTurn(){return image;}
                void clearImage(){image=null;}
                boolean share(String name,String value){return granted;}
                String invoke(String name,JSONObject args){
                    if(name.equals("view_image"))image="data:image/png;base64,TEST_PIXELS";
                    return name;
                }
                void save(String s){check(!s.contains("TEST_PIXELS"));super.save(s);}
            };
            vision.run("visual task");
            check(vision.imageForTurn()==null);
        }
        List<String> notes=new ArrayList<>();
        int[] turns={0};
        Test chat=new Test(null,(m,h,t)->{
            switch(turns[0]++){
                case 0:return new JSONArray("[{type:message,phase:commentary,content:[{type:output_text,text:starting}]}]");
                case 1:return calls(0,"tree").put(new JSONObject("{type:message,content:[{text:checking}]}"));
                default:return answer().put(new JSONObject("{type:reasoning,summary:[{type:summary_text,text:internal}]}"));
            }
        }){void update(String msg){notes.add(msg);}};
        check(chat.run("test").endsWith("end")&&notes.equals(Arrays.asList("starting","checking")));
        int[] step={0};
        Test test=new Test(null,(m,h,t)->{
            switch(step[0]++){
                case 0:return calls(0,"tree","read","file_info");
                case 1:check(h.length()==7);return calls(3,"write");
                case 2:throw new java.net.ConnectException();
                case 3:throw new java.io.EOFException();
                case 4:check(h.length()==9);return calls(4,"broken");
                case 5:return answer();
                case 6:check(h.getJSONObject(h.length()-1).optString("role").equals("developer"));return calls(5,"diff");
                default:return answer();
            }
        });
        test.run("do work");
        check(test.events.equals(Arrays.asList("tree","read","file_info","write","broken","diff"))&&test.delays==2&&test.status.equals("COMPLETED"));
        Test bad=new Test(null,(m,h,t)->{
            if(h.length()==1)return calls(1,"write","read");
            check(LoopChecks.last(h).getBoolean("notDispatched"));
            throw new java.net.UnknownHostException();
        });
        try{bad.run("do work");throw new AssertionError();}
        catch(java.net.UnknownHostException expected){check(bad.events.isEmpty()&&bad.delays==3);}
        Test restored=new Test(bad.saved,(m,h,t)->h.length()==5?calls(3,"write"):answer());
        restored.run("continue");
        check(restored.events.equals(Collections.singletonList("write")));
        Test handoff=new Test(null,(m,h,t)->h.length()==1?calls(1,"share_text"):answer());
        check(handoff.run("publish").contains("не проверен")&&handoff.status.equals("REVIEW")&&handoff.events.size()==1);
        Test auth=new Test(null,(m,h,t)->{throw new AgentOrchestrator.Failure("401");});
        try{auth.run("test");throw new AssertionError();}catch(AgentOrchestrator.Failure expected){check(auth.delays==0);}
        Test stopped=new Test(null,(m,h,t)->{throw new java.net.ConnectException();}){
            void guard()throws InterruptedException{if(delays>0)throw new InterruptedException();}
        };
        try{stopped.run("cancel");throw new AssertionError();}catch(InterruptedException expected){check(stopped.delays==1);}
        System.out.println("PASS batch reads, grouped write refusal, restart, retry without repeat, cancellation, fallback, auth, UI handoff review");
    }
}
