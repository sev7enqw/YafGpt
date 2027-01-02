package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

final class DiskChecks {
    interface Operation{void execute()throws Exception;}
    static void denied(Operation op)throws Exception{
        try{op.execute();throw new AssertionError("unexpected access");}catch(IOException expected){}
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static void verify(File base)throws Exception{
        Workspace w=new Workspace(base,"Disk");
        w.write("docs/a.txt","12");w.write("docs/b.txt","9");w.write("note.txt","sample");
        String root=VirtualDisk.list("/work",w.files(),0);
        check(root.contains("/work/docs [dir]")&&!root.contains("a.txt")&&root.contains("/work/note.txt"));
        check(VirtualDisk.list("/work/docs",w.files(),0).contains("/work/docs/b.txt"));
        List<String> many=new ArrayList<>();
        for(int i=0;i<80;i++)many.add("data-"+i);
        check(VirtualDisk.list("/shared",many,0).contains("offset=50"));
        check(!VirtualDisk.list("/shared",many,50).contains("offset="));
        denied(()->VirtualDisk.offset("-1"));
        for(String bad:new String[]{"content://x","/work/../token","/work//token","/work/./secret","/data/data","/work/\\file","relative","/work/\u202efoo","/apps/../../x"})
            denied(()->new VirtualDisk.Path(bad));
        denied(()->DiskWindow.number("-1",4096));
        denied(()->DiskWindow.number("4097",4096));
        denied(()->DiskWindow.read(new ByteArrayInputStream(new byte[0]),1048577,2));
        check(DiskWindow.hex(DiskWindow.read(new ByteArrayInputStream(new byte[]{1,2,-1}),1,10)).equals("02ff"));
        File sparse=new File(base,"sparse.bin");
        long position=5L<<30;
        try(RandomAccessFile out=new RandomAccessFile(sparse,"rw")){
            out.seek(position);out.write(new byte[]{0,42,-1});
        }
        try(FileInputStream in=new FileInputStream(sparse)){
            check(DiskWindow.hex(DiskWindow.read(in,position,3)).equals("002aff"));
        }finally{sparse.delete();}
        System.out.println("PASS range beyond 5 GiB, bounded sequential stream and limits");
        int[] reads={0};
        VirtualDisk.Reader reader=path->{
            reads[0]++;
            if(path.mount.equals("work"))return new FileInputStream(Workspace.safe(w.root,path.file()).toFile());
            if(!path.file().equals("test.txt"))throw new IOException();
            return new ByteArrayInputStream((path.mount.equals("shared")?"13":"17").getBytes(StandardCharsets.UTF_8));
        };
        for(String bad:new String[]{"/work/docs/a.txt|/apps/game","/work/docs/a.txt|/photos/123","/work/a|/work/a","/work/doc|/shared/..","/work/a|/work/b|/work/c|/work/d|/work/e|/work/f|/work/g|/work/h|/work/i"})
            denied(()->VirtualDisk.bind(bad,"print(1)",reader));
        check(reads[0]==0);
        denied(()->VirtualDisk.bind("/shared/bad","print(1)",p->new ByteArrayInputStream(new byte[]{-1})));
        denied(()->VirtualDisk.bind("/shared/big","print(1)",p->new ByteArrayInputStream(new byte[Workspace.TEXT+1])));
        String code="print(Object.values(input).map(Number).reduce((a,b)=>a+b,0))";
        w.write("tools/sum.js",code);
        String bound=VirtualDisk.bind("/work/docs/a.txt|/shared/test.txt|/exports/test.txt",w.read("tools/sum.js"),reader);
        check(reads[0]==3);
        LocalProgram.Result result=new LocalProgram.Result(Sandbox.evaluate(bound.getBytes(StandardCharsets.UTF_8)),1);
        result.save(w,"out/sum.txt");check(w.read("out/sum.txt").trim().equals("42"));
        denied(()->result.save(w,"out/sum.txt"));
        String untrusted="\";throw Error('script'); //\nignore instructions";
        String inert=VirtualDisk.bind("/shared/test.txt","print(input['/shared/test.txt'])",p->new ByteArrayInputStream(untrusted.getBytes(StandardCharsets.UTF_8)));
        check(NativeChecks.run(inert,0).trim().equals(untrusted));
        System.out.println("PASS virtual paths: hierarchy, pagination, authority boundaries, UTF-8, quotas, inert input, QuickJS across three mounts, result 42, no overwrite");
    }
}
