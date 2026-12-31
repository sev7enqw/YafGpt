package local.yaf.studio;

import java.io.*;
import java.util.zip.*;
import java.nio.file.Path;

public final class WorkspaceChecks {
    static int checks;
    static void ok(boolean b){if(!b)throw new AssertionError(checks);checks++;}
    interface Operation{void execute()throws Exception;}
    static void fails(Operation op)throws Exception{
        try{op.execute();}catch(IOException expected){checks++;return;}
        throw new AssertionError("Unexpected success "+checks);
    }
    static byte[] zip(String... names)throws Exception{
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(data)){
            for(String n:names){z.putNextEntry(new ZipEntry(n));z.write(49);z.closeEntry();}
        }
        return data.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        File base=new File(args[0]);
        Workspace local=new Workspace(base,"Studio");
        local.importText(new ByteArrayInputStream("привет".getBytes("UTF-8")),"docs/test.TXT");
        ok(local.names("txt").contains("docs/test.TXT"));
        ok(!local.names("missing").contains("docs"));
        ok(local.read("docs/test.TXT").equals("привет"));
        fails(()->local.importText(new ByteArrayInputStream(new byte[0]),"docs/test.TXT"));
        fails(()->local.importText(new ByteArrayInputStream(new byte[]{-1}),"bad"));
        fails(()->local.importText(new ByteArrayInputStream(new byte[Workspace.TEXT+1]),"big"));
        fails(()->local.importText(new ByteArrayInputStream(new byte[]{1}),"../escape"));
        ok(local.files().size()==1);
        Workspace w=new Workspace(base,"app");
        Workspace other=new Workspace(base,"other");
        for(String bad:new String[]{"../outside","/tmp/x","foo//a","a/b/..","a/./b","content://a","a\\b","C:/tmp","a\0b",""}){
            fails(()->w.write(bad,"x"));
        }
        java.nio.file.Files.createSymbolicLink(w.root.resolve("link"),other.root);
        fails(()->w.write("link/secret","x"));
        fails(()->w.unpack(new ByteArrayInputStream(zip("good.js","../oops")),"bad"));
        ok(!w.root.resolve("bad").toFile().exists());
        fails(()->w.unpack(new ByteArrayInputStream(zip("dir/file","dir")),"bad2"));
        fails(()->w.unpack(new ByteArrayInputStream(zip("x")),".."));
        fails(()->Workspace.copy(new ByteArrayInputStream(new byte[50]),new ByteArrayOutputStream(),49));
        w.unpack(new ByteArrayInputStream(zip("code/a.js","code/b.js")),"demo");
        ok(w.files().size()==2);
        fails(()->w.unpack(new ByteArrayInputStream(zip("x")),"demo"));
        w.write("demo/code/a.js","print(42);");
        ok(w.diff("demo/code/a.js").contains("-1\n+print(42);"));
        ok(w.search("42").contains("a.js:1"));
        ok(other.files().isEmpty());
        w.undo("demo/code/a.js");
        ok(w.read("demo/code/a.js").equals("1"));
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        w.pack(out);
        other.unpack(new ByteArrayInputStream(out.toByteArray()),"copy");
        ok(other.read("copy/demo/code/a.js").equals("1"));
        Thread.currentThread().interrupt();
        fails(()->w.write("demo/code/a.js","corrupt"));
        Thread.interrupted();
        ok(w.read("demo/code/a.js").equals("1"));
        w.write("patch.txt","aaa\nunique\nbb");
        fails(()->w.patch("patch.txt","aa","overlap"));
        fails(()->w.patch("patch.txt","","bad"));
        fails(()->w.patch("patch.txt","missing","bad"));
        w.patch("patch.txt","unique","line1\nline2");
        ok(w.diff("patch.txt").contains("-unique\n+line1\n+line2"));
        w.undo("patch.txt");
        ok(w.read("patch.txt").equals("aaa\nunique\nbb"));
        fails(()->LocalProgram.bind(w,"../../bad","print(1)"));
        fails(()->LocalProgram.bind(w,"patch.txt|patch.txt","print(1)"));
        fails(()->LocalProgram.bind(w,"patch.txt","x".repeat(131072)));
        System.out.println("Workspace PASS "+checks);
    }
}
