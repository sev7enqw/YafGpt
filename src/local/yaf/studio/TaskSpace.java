package local.yaf.studio;

import java.io.*;
import java.util.*;

/** Private per-task files. No Android context, SAF handles or account data enter the executor. */
final class TaskSpace {
    static final long TTL=30*60*1000L;
    static final int TURNS=40;
    static boolean allows(String tool){
        return tool.matches("tree|grep|read|read_many|write|patch|diff|run|js|py|analyze|transform|ask");
    }
    static void validate(String key){
        if(!key.matches("[a-f0-9]{32}"))throw new IllegalArgumentException();
    }
    static Workspace open(File base,String key)throws IOException{
        validate(key);
        File home=new File(base,"jobs");
        if(!new File(new File(home,"projects"),key).isDirectory())throw new IOException("Missing task");
        return new Workspace(home,key);
    }
    static String create(File base,String project,String paths)throws IOException{
        Workspace source=new Workspace(base,project);
        Map<String,String> copies=new LinkedHashMap<>();
        if(!paths.trim().isEmpty()){
            for(String name:paths.split("\n",-1)){
                if(copies.size()>=8||copies.containsKey(name))throw new IOException("inputs");
                copies.put(name,source.read(name));
            }
        }
        String key=UUID.randomUUID().toString().replace("-","");
        Workspace target=new Workspace(new File(base,"jobs"),key);
        for(Map.Entry<String,String> item:copies.entrySet())target.write(item.getKey(),item.getValue());
        return key;
    }
    static boolean validGrant(long now,long deadline,boolean remote,int mode){
        return !remote&&mode==2&&deadline>now&&deadline-now<=TTL;
    }
    interface Runner {LocalProgram.Result run(String code)throws Exception;}
    interface Boundary {void check()throws Exception;}
    static String execute(Workspace w,String name,String path,String second,String third,
                          Runner runtime,Boundary beforeWrite)throws Exception{
        if(!allows(name))throw new IllegalArgumentException();
        Workspace.check();
        switch(name){
            case "tree":return w.search("");
            case "grep":return w.search(path);
            case "read":return w.read(path);
            case "read_many":return w.readMany(path);
            case "diff":return w.diff(path);
            case "write":beforeWrite.check();return w.write(path,second);
            case "patch":beforeWrite.check();return w.patch(path,second,third);
            case "py":
            case "js":return runtime.run(path).report();
            case "run":return runtime.run(w.read(path)).report();
            case "analyze":return runtime.run(LocalProgram.bind(w,path,second)).report();
            case "transform":
                if(Workspace.safe(w.root,second).toFile().exists())throw new IOException("exists");
                LocalProgram.Result result=runtime.run(LocalProgram.bind(w,path,third));
                if(result.code!=0)return result.report();
                beforeWrite.check();
                return result.save(w,second);
            default:throw new IllegalArgumentException();
        }
    }
    static ExportStore.Result<String> archive(File base,String project,Workspace w,ExportStore.Guard guard)throws Exception{
        if(!project.matches("[\\p{L}0-9_-]{1,48}"))throw new IllegalArgumentException();
        String name="Yaf-"+UUID.randomUUID().toString().substring(0,8)+".zip";
        File dir=new File(new File(base,"exports"),project);
        return ExportStore.save(dir,name,w::pack,guard,(file,hash)->null);
    }
}
