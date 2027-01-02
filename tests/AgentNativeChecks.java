package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Script only model decisions. Exercise real loop, disk, JS engine and final verification. */
public class AgentNativeChecks {
    static Workspace w;
    static String saved,status;
    static List<String> operations=new ArrayList<>();
    static int step;
    static void check(boolean ok){if(!ok)throw new AssertionError(step+" "+operations);}
    static JSONArray call(String name,String... args)throws Exception{
        JSONObject fields=new JSONObject();
        for(int i=0;i<args.length;i+=2)fields.put(args[i],args[i+1]);
        return new JSONArray().put(new JSONObject().put("type","function_call").put("call_id","a"+step)
            .put("name",name).put("arguments",fields.toString()));
    }
    static AgentOrchestrator agent(){
        return new AgentOrchestrator("fixture",saved,(m,h,t)->{
            switch(++step){
                case 1:return call("milestones","steps","file calc.js\nrun calc.js");
                case 2:return call("write","path","calc.js","text","const n=6+7;if(n!==42)throw Error('wrong');print(n);");
                case 3:return call("run","path","calc.js");
                case 4:
                    check(!new JSONObject(h.getJSONObject(h.length()-1).getString("output")).getBoolean("ok"));
                    throw new java.net.SocketTimeoutException();
                case 5:break; // premature completion after restart
                case 6:
                    check(h.getJSONObject(h.length()-1).optString("content").startsWith(AgentChecklist.REVIEW));
                    return call("patch","path","calc.js","before","6+7","after","6*7");
                case 7:return call("run","path","calc.js");
                case 8:
                    check(new JSONObject(h.getJSONObject(h.length()-1).getString("output")).getString("result").trim().endsWith("42"));
                    break;
                default:throw new AssertionError("Unexpected action");
            }
            return new JSONArray("[{type:message,content:[{text:'done'}]}]");
        }){
            JSONArray schemas()throws Exception{return new JSONArray("[{tools:[{name:milestones},{name:write},{name:patch},{name:run}]}]");}
            void guard(){}
            void state(String s){}
            void record(String s){}
            void outcome(String s){status=s;}
            void save(String s){saved=s;}
            boolean trackProgress(){return true;}
            boolean share(String name,String result){return true;}
            String projectDigest(String key){
                try{return AgentChecklist.fingerprint(w,key);}catch(IOException missing){return null;}
            }
            String invoke(String name,JSONObject a)throws Exception{
                operations.add(name);
                String path=a.getString("path");
                switch(name){
                    case "write":return w.write(path,a.getString("text"));
                    case "patch":return w.patch(path,a.getString("before"),a.getString("after"));
                    case "run":return new LocalProgram.Result(Sandbox.evaluate(w.read(path).getBytes(StandardCharsets.UTF_8)),0).report();
                    default:throw new AssertionError(name);
                }
            }
        };
    }
    static void examples()throws Exception{
        String path="tools/double.js";
        step=0;
        saved=null;
        String code="print(Number(Object.values(input)[0])+2)";
        AgentOrchestrator loop=new AgentOrchestrator("fixture",null,(m,h,t)->{
            switch(++step){
                case 1:return call("write","path",path,"text",code);
                case 2:case 7:return call("check_program","program",path,"filename","x","sample","2","expected","4");
                case 3:case 5:return call("check_program","program",path,"filename","x","sample","0","expected","0");
                case 4:
                    JSONObject result=new JSONObject(h.getJSONObject(h.length()-1).getString("output"));
                    check(!result.getBoolean("ok")&&result.getString("result").contains("MISMATCH"));
                    return call("patch","path",path,"before","+2","after","*2");
                case 6:
                    check(AgentOrchestrator.unverifiedRuns(new JSONArray(saved)).size()==1);
                    break;
                case 8:check(AgentOrchestrator.unverifiedRuns(h).isEmpty());break;
                default:throw new AssertionError(step);
            }
            return new JSONArray("[{type:message,content:[{text:'done'}]}]");
        }){
            JSONArray schemas(){return new JSONArray();}
            void guard(){}
            void state(String s){}
            void record(String s){}
            void outcome(String s){status=s;}
            void save(String s){saved=s;}
            boolean share(String name,String result){return true;}
            String invoke(String name,JSONObject a)throws Exception{
                if(name.equals("write"))return w.write(path,a.getString("text"));
                if(name.equals("patch"))return w.patch(path,a.getString("before"),a.getString("after"));
                String js=LocalProgram.example(a.getString("filename"),a.getString("sample"),w.read(path),false);
                return new LocalProgram.Result(Sandbox.evaluate(js.getBytes(StandardCharsets.UTF_8)),0).check(a.getString("expected"));
            }
        };
        loop.run("double numbers");
        check(step==8&&status.equals("COMPLETED")&&!new File(w.root.toFile(),"x").exists());
        System.out.println("PASS QuickJS exit 0 mismatch -> patch -> pending old example -> repeat -> verified");
    }
    public static void main(String[] args)throws Exception{
        File home=new File(args[0]);
        System.load(new File(home,"libstudio.so").getAbsolutePath());
        w=new Workspace(home,"AgentNative");
        try{agent().run("calculate");throw new AssertionError();}catch(java.net.SocketTimeoutException ok){}
        check(operations.equals(Arrays.asList("write","run")));
        w=new Workspace(home,"AgentNative");
        agent().run("calculate");
        check(operations.equals(Arrays.asList("write","run","patch","run")));
        check(status.equals("COMPLETED")&&w.read("calc.js").contains("6*7"));
        examples();
        System.out.println("PASS milestones -> write -> failing QuickJS -> interrupted provider -> resume -> repair -> QuickJS 42, no write replay");
    }
}
