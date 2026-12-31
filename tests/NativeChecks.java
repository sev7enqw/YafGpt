package local.yaf.studio;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

final class Sandbox {
    static native byte[] evaluate(byte[] program);
    static native void cancel();
}
public class NativeChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static String run(String program,int expected){
        byte[] result=Sandbox.evaluate(program.getBytes(StandardCharsets.UTF_8));
        String text=new String(result,1,result.length-1,StandardCharsets.UTF_8);
        System.out.println("exit "+(result[0]&255)+" "+text.substring(0,Math.min(text.length(),80)).trim());
        check((result[0]&255)==expected);
        return text;
    }
    static void put(ZipOutputStream zip,String name,String contents)throws Exception{
        zip.putNextEntry(new ZipEntry(name));
        zip.write(contents.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
    public static void main(String[] args)throws Exception{
        File base=new File(args[0]);
        System.load(new File(base,"libstudio.so").getAbsolutePath());
        String code="function add(a,b){return a-b;}\nif(add(3,2)!==5)throw Error('wrong');\nprint('PASS',add(3,2));";
        ByteArrayOutputStream fixture=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(fixture)){
            put(zip,"main.js",code);
            put(zip,"README.md","Bug in addition");
        }
        Workspace w=new Workspace(base,"Before");
        w.unpack(new ByteArrayInputStream(fixture.toByteArray()),"demo");
        String path="demo/main.js";
        check(run(w.read(path),1).contains("wrong"));
        w.write(path,w.read(path).replace("a-b","a+b")+"\nif(add(-3,2)!==-1)throw Error('negative');");
        w.write("demo/README.md","Addition verified with positive and negative inputs.");
        String diff=w.diff(path);
        System.out.println(diff+w.diff("demo/README.md"));
        check(diff.contains("-function add(a,b){return a-b;}")&&diff.contains("+function add(a,b){return a+b;}"));
        check(run(w.read(path),0).contains("PASS 5"));
        ExportStore.Result<String> out=ExportStore.save(base,"Yaf-abcdef12.zip",w::pack,()->{},(file,hash)->null);
        Workspace clean=new Workspace(base,"After");
        try(InputStream in=new FileInputStream(out.local)){clean.unpack(in,"verified");}
        check(clean.files().size()==2&&clean.read("verified/demo/README.md").equals(w.read("demo/README.md")));
        check(run(clean.read("verified/"+path),0).contains("PASS 5"));
        run("print('x'.repeat(33000))",125);
        Thread stop=new Thread(()->{
            try{Thread.sleep(150);}catch(InterruptedException ex){throw new AssertionError(ex);}
            Sandbox.cancel();
        });
        stop.start();run("while(true){}",130);stop.join();
        run("while(true){}",124);
        run("if(typeof fetch!=='undefined'||typeof require!=='undefined'||typeof std!=='undefined')throw Error('unexpected API')",0);
        java.nio.file.Files.copy(out.local.toPath(),new File("out/verified-demo.zip").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        System.out.println("PASS host JNI + Workspace + ExportStore");
    }
}
