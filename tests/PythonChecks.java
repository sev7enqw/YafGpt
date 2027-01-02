package local.yaf.studio;
import java.io.*;
import java.nio.charset.StandardCharsets;

class Sandbox {
    static native byte[] python(byte[] source);
    public static void main(String[] args)throws Exception{
        System.load(new File("out/libpythonstudio.so").getAbsolutePath());
        String code=args[0];
        if(code.equals("--stdin")){System.out.write(python(System.in.readAllBytes()));return;}
        LocalProgram.Result result=new LocalProgram.Result(python(code.getBytes(StandardCharsets.UTF_8)),0);
        if(result.code!=Integer.parseInt(args[1]) || (args.length>2&&!result.text.trim().equals(args[2])))
            throw new AssertionError(result.report().substring(0,Math.min(260,result.report().length())));
        System.out.println("PASS MicroPython "+result.code+" "+result.text.substring(0,Math.min(70,result.text.length())).trim());
    }
}

class PythonChecks {
    static LocalProgram.Result run(String code)throws Exception{
        Process p=new ProcessBuilder("java","-cp",System.getProperty("java.class.path"),"local.yaf.studio.Sandbox","--stdin").redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try(OutputStream out=p.getOutputStream()){out.write(code.getBytes(StandardCharsets.UTF_8));}
        byte[] result=p.getInputStream().readAllBytes();
        if(p.waitFor()!=0)throw new AssertionError();
        return new LocalProgram.Result(result,0);
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        Workspace w=new Workspace(new File(args[0]),"Python");
        System.out.println("PASS "+RuntimeProbe.report(true,run(RuntimeProbe.code(true))));
        String path="tools/total.yaf.json";
        w.write(path,java.nio.file.Files.readString(new File("examples/total.yaf.json").toPath()));
        YafTools t=new YafTools(w,path);
        check(t.python());
        t.register(PythonChecks::run);
        check(t.status().getBoolean("registered"));
        check(t.execute(new org.json.JSONObject("{values:'10, 2',factor:6}"),PythonChecks::run).text.trim().equals("72"));
        check(t.status().getInt("runs")==1);
        System.out.println("PASS registered Python form 42, invoke 72, receipt");
        String code="print(sum([int(x) for x in input.values()]))";
        String trial=LocalProgram.example("virtual.txt","41",code,true);
        check(run(trial).check("42").startsWith("MISMATCH"));
        check(run("pass").check("").startsWith("ERROR"));
        check(run("print('x ')").check("x").startsWith("MISMATCH"));
        check(run("print('x ')").check("x ").startsWith("PASS"));
        check(run(LocalProgram.example("virtual.txt","41",code.replace("]))","])+1)"),true)).check("42").startsWith("PASS"));
        check(run(LocalProgram.example("x","bad",code,true)).check("0").startsWith("ERROR"));
        System.out.println("PASS MicroPython example mismatch, repair, exception");
        w.write("tools/sum.py",code);w.write("a","11");w.write("b","31");
        LocalProgram.Result out=run(LocalProgram.prepare(w,"tools/sum.py","a|b","total.txt"));
        out.save(w,"total.txt");check(w.read("total.txt").trim().equals("42"));
        try{out.save(w,"total.txt");throw new AssertionError();}catch(IOException expected){}
        w.write("tools/negative.py",java.nio.file.Files.readString(new File("examples/negative.py").toPath()));
        w.write("one.pgm","P2\n# test\n2 1\n255\n0 55\n");
        w.write("two.pgm","P2\n2 1\n255\n100 255\n");
        LocalProgram.Result image=run(LocalProgram.prepare(w,"tools/negative.py","one.pgm|two.pgm","negative.pgm"));
        if(image.code!=0)throw new AssertionError(image.report());
        image.save(w,"negative.pgm");
        check(w.read("negative.pgm").trim().equals("P2\n2 2\n255\n255 200\n155 0"));
        java.nio.file.Files.copy(w.root.resolve("negative.pgm"),new File("out/negative.pgm").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        System.out.println("PASS reusable Python batch: two P2 images -> negative.pgm, checked four pixels");
        String attack="\"; print(666) #\n\\n Привет";
        String bound=VirtualDisk.bind("/shared/read.txt","print(input['/shared/read.txt'])",
            ignored->new ByteArrayInputStream(attack.getBytes(StandardCharsets.UTF_8)),true);
        LocalProgram.Result result=run(bound);
        check(result.code==0&&result.text.equals(attack+"\n"));
        check(YafKernel.inspect(w.root.resolve("tools/sum.py").toFile()).getString("runtime").equals("MicroPython"));
        System.out.println("PASS Python project files to verified total.txt, no overwrite, inert VFS text, runtime selection");
    }
}
