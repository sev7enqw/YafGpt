package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

class Sandbox {
    static native byte[] wasmRows(byte[] source,int[] args,int rows);
    static native byte[] wasm(byte[] source,int[] args); // unmodified 0.19.7 library for comparison only
    static void check(boolean value){if(!value)throw new AssertionError();}
    interface Test{void run()throws Exception;}
    static void reject(Test t)throws Exception{
        try{t.run();throw new AssertionError("unexpected success");}catch(IOException expected){}
    }
    static String execute(ComputeJob job)throws Exception{
        return ComputeJob.verified(job,new LocalProgram.Result(wasmRows(job.program,job.args,job.rows),0));
    }
    static void stream(Workspace w)throws Exception{
        String name="large.tsv";
        Path path=w.root.resolve(name);
        byte[] line=("match\t3\t"+"x".repeat(55)+"\n").getBytes(StandardCharsets.UTF_8);
        check(line.length==64);
        try(OutputStream s=new BufferedOutputStream(new FileOutputStream(path.toFile()))){
            for(int i=0;i<262144;i++)s.write(line);
        }
        check(Files.size(path)==StreamFilter.LIMIT);
        reject(()->w.read(name));
        check(StreamFilter.run(w,name,"grep match | column 2 | sum").equals("786432"));
        check(StreamFilter.run(w,name,"wc -l").equals("262144"));
        check(StreamFilter.run(w,name,"tail 10 | head 3 | wc -l").equals("3"));
        Files.write(path,new byte[1],StandardOpenOption.APPEND);
        reject(()->StreamFilter.run(w,name,"wc -l"));
        w.write("s"," A\r\n a\r\nb\nB\nc");
        check(StreamFilter.run(w,"s","trim | lower | uniq | exclude c | upper").equals("A\nB"));
        check(StreamFilter.run(w,"s","grep z | wc -l").equals("0"));
        w.write("n","3\n-2\n0\n");
        check(StreamFilter.run(w,"n","min").equals("-2"));
        check(StreamFilter.run(w,"n","max").equals("3"));
        w.write("overflow","9223372036854775807\n1");
        reject(()->StreamFilter.run(w,"overflow","sum"));
        for(String bad:new String[]{"","head 0","tail 1001","column 0","column 2","wc -w","sum","grep","run x","trim | ".repeat(8)+"trim"})
            reject(()->StreamFilter.run(w,"s",bad));
        reject(()->StreamFilter.run(w,"../s","trim"));
        for(byte[] b:new byte[][]{{-1},{0},"x".repeat(32769).getBytes(StandardCharsets.UTF_8)}){
            Files.write(path,b);
            reject(()->StreamFilter.run(w,name,"wc -l"));
        }
        Thread.currentThread().interrupt();
        try{reject(()->StreamFilter.run(w,"s","trim"));}finally{Thread.interrupted();}
        System.out.println("PASS stream: 16777216 bytes, 262144 rows, sum 786432, old read rejected, quota+1 rejected");
    }
    static void table(Workspace w,byte[] mul)throws Exception{
        StringBuilder text=new StringBuilder(),expected=new StringBuilder();
        for(int i=0;i<1024;i++){
            text.append(i).append(", -7\r\n");
            if(i!=0)expected.append('\n');
            expected.append(i*-7);
        }
        Files.write(w.root.resolve("mul.wasm"),mul);
        w.write("in",text.toString());
        ComputeJob job=ComputeJob.prepare(w,"mul.wasm","in");
        check(job.rows==1024);
        String result=execute(job);
        check(result.equals(expected.toString()));
        ComputeJob.publish(w,"out/data.txt",result);
        check(w.read("out/data.txt").equals(result));
        reject(()->ComputeJob.publish(w,"out/data.txt","new"));
        reject(()->ComputeJob.publish(w,"../outside","new"));
        reject(()->ComputeJob.verified(job,new LocalProgram.Result(new byte[]{0,48},0)));
        for(String bad:new String[]{"","1,\n","1,2\n3","1,2\n\n","1 2\n".repeat(1025),"1 ".repeat(17),"2147483648","-2147483649","2.5","3,,1"})
            reject(()->ComputeJob.table(mul,bad));
        for(int n:new int[]{-1,0,3,1025,Integer.MAX_VALUE})
            check(wasmRows(mul,new int[]{1,2},n)[0]!=0);
        // Signed division, a trap in the middle must discard every earlier result.
        byte[] div=mul.clone();div[div.length-2]=0x6d;
        ComputeJob trap=ComputeJob.table(div,"12 2\n100 0\n3 1");
        LocalProgram.Result failed=new LocalProgram.Result(wasmRows(div,trap.args,trap.rows),0);
        check(failed.code!=0&&failed.text.endsWith("row 2")&&!failed.text.startsWith("6"));
        reject(()->ComputeJob.verified(trap,failed));
        System.out.println("PASS WASM: 1024 rows, 1024 matching outputs, verified file, no partial output after trap");
        int[] values={Integer.MIN_VALUE,-123456789,-257,-1,0,1,7,256,123456789,Integer.MAX_VALUE};
        // 10 x 10 x 10 cases, (a*b)+c with i32 wraparound. Compare to Java.
        byte[] madd=HexFormat.of().parseHex("0061736d0100000001080160037f7f7f017f030201000707010372756e00000a0c010a00200020016c20026a0b");
        text.setLength(0);expected.setLength(0);
        for(int a:values)for(int b:values)for(int c:values){
            text.append(a).append('\t').append(b).append('\t').append(c).append('\n');
            if(expected.length()>0)expected.append('\n');
            expected.append(a*b+c);
        }
        check(execute(ComputeJob.table(madd,text.toString())).equals(expected.toString()));
        System.out.println("PASS 10 x 10 x 10 signed multiply-add matrix with wraparound");
        AtomicInteger winners=new AtomicInteger();
        ExecutorService pool=Executors.newFixedThreadPool(8);
        for(int i=0;i<32;i++){
            String value="winner"+i;
            pool.submit(()->{try{ComputeJob.publish(w,"one.txt",value);winners.incrementAndGet();}catch(IOException conflict){}});
        }
        pool.shutdown();check(pool.awaitTermination(15,TimeUnit.SECONDS));
        check(winners.get()==1&&w.read("one.txt").startsWith("winner"));
        System.out.println("PASS 32 writers, one verified result");
    }
    public static void main(String[] args)throws Exception{
        byte[] mul=Files.readAllBytes(Paths.get("out/mul.wasm"));
        if(args[0].equals("before")||args[0].equals("after")){
            boolean before=args[0].equals("before");
            System.load(new File(args[1]).getAbsolutePath());
            int[] flat=new int[2048];
            int[][] pairs=new int[1024][2];
            StringBuilder oracle=new StringBuilder();
            for(int i=0;i<1024;i++){
                flat[i*2]=pairs[i][0]=i;flat[i*2+1]=pairs[i][1]=7;
                if(i>0)oracle.append('\n');
                oracle.append(i*7);
            }
            long[] times=new long[11];
            for(int pass=-3;pass<times.length;pass++){
                long start=System.nanoTime();
                byte[][] bytes=new byte[before?1024:1][];
                if(before)for(int i=0;i<1024;i++)bytes[i]=wasm(mul,pairs[i]);
                else bytes[0]=wasmRows(mul,flat,1024);
                long elapsed=System.nanoTime()-start;
                if(pass>=0)times[pass]=elapsed;
                StringJoiner joined=new StringJoiner("\n");
                for(byte[] row:bytes){check(row[0]==0);joined.add(new LocalProgram.Result(row,0).text);}
                check(joined.toString().equals(oracle.toString()));
            }
            Arrays.sort(times);
            System.out.println(args[0]+" median_ns="+times[5]+" sorted_ns="+Arrays.toString(times));
            return;
        }
        System.load(new File("out/libyafwasm.so").getAbsolutePath());
        Workspace w=new Workspace(new File(args[0]),"Compute");
        String report=ComputeDiagnostics.run(job->new LocalProgram.Result(job.kind==4?
            wasmRows(job.program,job.args,job.rows):X64Guest.execute(job.program,job.stdin),0));
        check(report.contains("1024 из 1024")&&report.contains("stdin = stdout"));
        System.out.println("PASS offline selftest");
        table(w,mul);
        stream(w);
    }
}
