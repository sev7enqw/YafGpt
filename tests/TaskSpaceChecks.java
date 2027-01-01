package local.yaf.studio;

import java.io.*;
import org.json.*;

public class TaskSpaceChecks {
    static Workspace space;
    static String saved,status;
    static int calls,writes,runs;
    static void check(boolean b){if(!b)throw new AssertionError("step "+calls);}
    static JSONArray call(int n,String name,String... args)throws Exception{
        JSONObject fields=new JSONObject();
        for(int i=0;i<args.length;i+=2)fields.put(args[i],args[i+1]);
        return new JSONArray().put(new JSONObject().put("type","function_call").put("call_id","a"+n)
            .put("name",name).put("arguments",fields.toString()));
    }
    static AgentOrchestrator agent(){
        return new AgentOrchestrator("fixture",saved,(m,h,t)->{
            int n=++calls;
            JSONObject last=n==1?new JSONObject():new JSONObject(h.getJSONObject(h.length()-1).getString("output"));
            String result=last.optString("result");
            check(!h.toString().contains("PRIVATE_MARKER"));
            switch(n){
                case 1:return call(n,"tree");
                case 2:check(result.contains("verify.js")&&!result.contains("secret"));return call(n,"run","path","verify.js");
                case 3:check(!last.getBoolean("ok")&&result.startsWith("exit 1 "));return call(n,"read","path","verify.js");
                case 4:check(result.contains("a-b"));return call(n,"patch","path","verify.js","before","a-b","after","a+b");
                case 5:throw new java.net.ConnectException("fixture");
                case 6:check(last.getBoolean("ok"));return call(n,"diff","path","verify.js");
                case 7:check(result.contains("+function")&&result.contains("-function"));return call(n,"run","path","verify.js");
                case 8:check(result.startsWith("exit 0 "));return call(n,"transform","paths","values.txt","destination","out/total.txt",
                    "code","print(input['values.txt'].split(',').map(Number).reduce((a,b)=>a+b));");
                case 9:return call(n,"read","path","out/total.txt");
                case 10:check(result.trim().equals("42"));return call(n,"read","path","../secret");
                case 11:check(!last.getBoolean("ok"));return call(n,"open","label","demo");
                case 12:check(!last.getBoolean("ok"));return call(n,"js","code","print(typeof fetch)");
                case 13:check(result.contains("undefined"));return call(n,"grep","text","print");
                default:
                    if(n<24)return call(n,"tree");
                    return new JSONArray("[{\"type\":\"message\",\"content\":[{\"text\":\"finished\"}]}]");
            }
        }){
            boolean privateTask(){return true;}
            int turnLimit(){return TaskSpace.TURNS;}
            JSONArray schemas(){return new JSONArray();}
            void guard(){}
            void state(String s){}
            void record(String s){}
            void save(String s){saved=s;}
            void outcome(String s){status=s;}
            boolean share(String name,String result){return TaskSpace.allows(name);}
            String invoke(String name,JSONObject a)throws Exception{
                return TaskSpace.execute(space,name,a.optString("path",a.optString("paths",a.optString("code",a.optString("text")))),
                    a.optString("before",a.optString("destination")),a.optString("after",a.optString("code")),
                    program->{
                        runs++;
                        return new LocalProgram.Result(Sandbox.evaluate(program.getBytes("UTF-8")),1);
                    },()->writes++);
            }
        };
    }
    public static void main(String[] args)throws Exception{
        File base=new File(args[0]);
        System.load(new File(base,"libstudio.so").getAbsolutePath());
        Workspace project=new Workspace(base,"Initial");
        project.write("verify.js","function add(a,b){return a-b;}\nif(add(3,4)!==7)throw Error('wrong');print('PASS');");
        project.write("values.txt","7,14,21");
        project.write("secret","PRIVATE_MARKER");
        String key=TaskSpace.create(base,"Initial","verify.js\nvalues.txt");
        space=TaskSpace.open(base,key);
        try{agent().run("verify");throw new AssertionError();}catch(java.net.ConnectException expected){}
        check(writes==1);
        space=TaskSpace.open(base,key);
        String report=agent().run("verify");
        check(report.endsWith("finished")&&report.contains("Записано файлов • 2")&&report.contains("exit 0 у 2 из 3"));
        System.out.println(report);
        check(writes==2&&runs==4&&status.equals("COMPLETED"));
        check(project.read("verify.js").contains("a-b")&&project.files().size()==3);
        check(TaskSpace.open(base,TaskSpace.create(base,"Initial","")).files().isEmpty());
        for(String bad:new String[]{"../secret","content://a","values.txt\nvalues.txt"}){
            try{TaskSpace.create(base,"Initial",bad);throw new AssertionError();}catch(IOException expected){}
        }
        for(String op:new String[]{"compute","filter","open","apps","environment","list","import_text","pack","photos","undo","scene","movie","shell"})check(!TaskSpace.allows(op));
        check(TaskSpace.validGrant(1,2,false,2)&&!TaskSpace.validGrant(2,2,false,2));
        check(!TaskSpace.validGrant(1,2,true,2)&&!TaskSpace.validGrant(1,2,false,0)&&!TaskSpace.validGrant(1,2,false,1));
        ExportStore.Result<String> zip=TaskSpace.archive(base,"Initial",space,()->{});
        Workspace restored=new Workspace(base,"Restored");
        try(InputStream input=new FileInputStream(zip.local)){restored.unpack(input,"done");}
        check(restored.read("done/out/total.txt").trim().equals("42")&&restored.files().size()==3);
        java.nio.file.Files.copy(zip.local.toPath(),new File("out/task-space.zip").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        System.out.println("PASS task: scripted provider, native QuickJS, exit 1, patch, offline, resume, diff, exit 0, transform 42, scope, archive, original intact");
    }
}
