package local.yaf.studio;
import java.io.*;
import java.util.*;
import org.json.*;

public final class ReadBench{
    static int turns,reads,restarts;
    static String saved;
    static Workspace w;
    static List<String> paths=new ArrayList<>();
    static boolean batch;
    static void check(boolean b){if(!b)throw new AssertionError();}
    static AgentOrchestrator loop(){
        return new AgentOrchestrator("fixture",saved,(model,h,tools)->{
            turns++;
            int sum=0,count=0;
            for(int i=0;i<h.length();i++){
                JSONObject row=h.getJSONObject(i);
                if(!row.optString("type").equals("function_call_output"))continue;
                JSONObject out=new JSONObject(row.getString("output"));
                check(out.getBoolean("ok")&&!out.getBoolean("truncated"));
                for(String line:out.getString("result").split("\n")){
                    if(line.startsWith("quantity=")){sum+=Integer.parseInt(line.substring(9));count++;}
                }
            }
            if(count==paths.size())return new JSONArray().put(new JSONObject().put("type","message").put("content",
                new JSONArray().put(new JSONObject().put("text","total="+sum))));
            String name=batch?"read_many":"read";
            JSONObject args=new JSONObject().put(batch?"paths":"path",batch?String.join("|",paths):paths.get(count));
            return new JSONArray().put(new JSONObject().put("type","function_call").put("name",name)
                .put("arguments",args.toString()).put("call_id","read"+turns));
        }){
            JSONArray schemas(){return new JSONArray();}
            void guard(){}
            void state(String s){}
            void record(String s){}
            boolean share(String name,String result){return true;}
            void save(String s){saved=s;}
            String invoke(String name,JSONObject a)throws Exception{
                reads++;
                if(name.equals("read"))return w.read(a.getString("path"));
                return (String)Workspace.class.getDeclaredMethod("readMany",String.class).invoke(w,a.getString("paths"));
            }
        };
    }
    public static void main(String[] args)throws Exception{
        batch=args[1].equals("batch");w=new Workspace(new File(args[0]),"Stock");
        for(int i=1;i<=24;i++){String path="part-"+i+".txt";paths.add(path);w.write(path,"quantity="+i);}
        String result;
        try{result=loop().run("sum 24 quantities");}
        catch(AgentOrchestrator.Failure limit){
            check(limit.getMessage().contains("Лимит ходов"));restarts++;
            result=loop().run("sum 24 quantities");
        }
        check(result.endsWith("total=300"));
        System.out.println(args[1]+" files=24 total=300 providerTurns="+turns+" readCalls="+reads+" resumes="+restarts);
        if(batch)check(turns==2&&reads==1);
        else check(turns==25&&reads==24);
    }
}
