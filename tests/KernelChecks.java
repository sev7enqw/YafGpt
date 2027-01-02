package local.yaf.studio;
import java.io.*;
import org.json.*;
import java.nio.charset.StandardCharsets;

public class KernelChecks {
    interface Test{void run()throws Exception;}
    static void denied(Test t)throws Exception{
        try{t.run();throw new AssertionError("accepted");}catch(IOException ok){}
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        File home=new File(args[0]);
        System.load(new File(home,"libstudio.so").getAbsolutePath());
        Workspace w=new Workspace(home,"Yaf");
        check(YafKernel.normalize("/phone/photos","/").equals("/photos"));
        check(YafKernel.normalize("a b.js","/work").equals("/work/a b.js"));
        denied(()->YafKernel.normalize("../secret","/work"));
        denied(()->YafKernel.project("/apps/com.game"));
        check(YafKernel.shouldWait(false,4,50,false,2));
        check(YafKernel.shouldWait(false,0,15,false,0));
        check(!YafKernel.shouldWait(false,0,15,false,1));
        check(YafKernel.report("test",126,"","unsupported",System.nanoTime()).getString("state").equals("FAILED"));
        JSONObject elf=YafKernel.inspect(new File("/bin/ls"));
        check(elf.getString("format").equals("ELF")&&elf.getString("runtime").equals("none"));
        System.out.println("PASS nonexecuting ELF inspection "+elf);
        File pe=new File(home,"fixture.js");
        byte[] win=new byte[80];win[0]='M';win[1]='Z';win[60]=64;win[64]='P';win[65]='E';win[68]=100;win[69]=(byte)134;
        java.nio.file.Files.write(pe.toPath(),win);
        check(YafKernel.inspect(pe).getString("architecture").equals("x86_64")&&YafKernel.inspect(pe).getString("runtime").equals("none"));
        JSONObject apk=YafKernel.inspect(new File(args[1]));
        check(apk.getJSONObject("archive").getBoolean("androidManifest")&&apk.getJSONObject("archive").getInt("dexFiles")>0);
        System.out.println("PASS disguised PE rejected, APK directory inspected "+apk.getJSONObject("archive").getJSONArray("abis"));
        String path="test.txt";
        w.write(path,"first");w.write(path,"second");
        String id=Versions.list(w,path).get(0);
        check(Versions.read(w,path,id).equals("first"));
        String diff=w.diffFrom(path,Versions.read(w,path,id));
        check(diff.contains("-first")&&diff.contains("+second")&&w.read(path).equals("second"));
        java.nio.file.Path project=Versions.folder(w,path).getParent();
        denied(()->Versions.reserve(project,1,5));
        Versions.reserve(project,1,6);
        String future="9000000000000-"+Versions.digest("later");
        Workspace.atomic(Versions.folder(w,path).resolve(future),"later");
        String next=Versions.save(w,path,"newer");
        check(next.compareTo(future)>0&&next.equals(Versions.list(w,path).get(0)));
        System.out.println("PASS non-mutating version diff, quota boundary, clock rollback");
        w.write(path,Versions.read(w,path,id));check(w.read(path).equals("first"));
        denied(()->Versions.read(w,path,"../id"));
        denied(()->Versions.read(new Workspace(home,"Other"),path,id));
        for(int i=0;i<18;i++)w.write(path,"item "+i);
        check(Versions.list(w,path).size()==12);
        String last=Versions.list(w,path).get(0);
        Workspace.atomic(Versions.folder(w,path).resolve(last),"tampered");
        denied(()->Versions.read(w,path,last));
        System.out.println("PASS snapshots, restore, project separation, retention, corruption detected");
        String tool="tools/scale.yaf.json";
        JSONObject manifest=new JSONObject("{description:'Scale quantity',version:'1.0.0',runtime:'QuickJS',dependencies:[],permissions:[],fields:[{key:'number',type:'text'},{key:'factor',type:'slider'}],tests:[{input:{number:'6',factor:7},expected:'42'}],code:'print(Number(input.number) * input.factor)'}");
        w.write(tool,manifest.toString());
        YafTools t=new YafTools(w,tool);
        YafTools.Runner runner=code->new LocalProgram.Result(Sandbox.evaluate(code.getBytes(StandardCharsets.UTF_8)),0);
        check(new JSONObject(RuntimeProbe.report(false,runner.run(RuntimeProbe.code(false))))
            .getJSONObject("availableGlobals").getBoolean("JSON"));
        JSONObject data=new JSONObject("{number:'8',factor:9}");
        denied(()->t.execute(data,runner));
        t.register(runner);
        check(t.execute(data,runner).text.trim().equals("72"));
        check(new YafTools(w,tool).status().getInt("runs")==1);
        denied(()->t.execute(new JSONObject("{number:'1',factor:200}"),runner));
        denied(()->t.register(code->runner.run("print(0)")));
        denied(()->t.execute(data,runner));
        t.register(runner);
        check(t.execute(data,runner).text.trim().equals("72"));
        System.out.println("PASS JS capabilities, revoked failed registration, repaired tool");
        JSONObject nextManifest=new JSONObject(manifest.toString()).put("version","2.0.0");
        nextManifest.getJSONArray("tests").getJSONObject(0).put("expected","0");
        String bad=nextManifest.put("code","print(0)").toString();
        denied(()->new YafTools(w,tool,bad).upgrade(w,t.hash,bad,runner));
        check(w.read(tool).equals(manifest.toString()));
        check(new YafTools(w,tool).execute(data,runner).text.trim().equals("72"));
        String good=new JSONObject(manifest.toString()).put("version","2.0.0").toString();
        YafTools candidate=new YafTools(w,tool,good);
        denied(()->candidate.upgrade(w,"stale",good,runner));
        check(new JSONObject(candidate.upgrade(w,t.hash,good,runner)).getInt("regressionPassed")==1);
        check(new YafTools(w,tool).execute(data,runner).text.trim().equals("72"));
        w.undo(tool);
        check(new YafTools(w,tool).execute(data,runner).text.trim().equals("72"));
        System.out.println("PASS staged tool upgrade, reject regression and stale base, success, restore");
        w.write(tool,manifest.put("code","print(0)").toString());
        YafTools changed=new YafTools(w,tool);
        denied(()->changed.register(runner));denied(()->changed.execute(data,runner));
        w.write(tool,manifest.put("permissions",new JSONArray().put("network")).toString());
        denied(()->new YafTools(w,tool));
        System.out.println("PASS package: self-test 42, invoke 72, persisted receipt, bad slider, changed code, test failure, network denied");
    }
}
