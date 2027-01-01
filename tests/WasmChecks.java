package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.nio.file.*;

class Sandbox {
    static native byte[] wasm(byte[] source);
    static byte[] hex(String s){return HexFormat.of().parseHex(s);}
    static void deny(byte[] b)throws Exception{
        try{WasmProgram.check(b);throw new AssertionError("accepted");}catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        System.load(new File("out/libyafwasm.so").getAbsolutePath());
        String prefix="0061736d010000000105016000017f030201000707010372756e0000";
        byte[] source=hex(prefix+"0a09010700410641076c0b");
        WasmProgram.check(source);
        if(args[0].equals("ok")){
            byte[] generated=Files.readAllBytes(Paths.get("out/check.wasm"));
            if(!Arrays.equals(source,generated))throw new AssertionError("fixture");
            JSONObjectTest.checkRuntime();
            deny(Arrays.copyOf(source,source.length-1));
            deny(hex(prefix+"0801000a09010700410641076c0b"));
            deny(hex(prefix.replace("03020100","02010003020100")+"0a09010700410641076c0b"));
            deny(hex(prefix.replace("72756e","626164")+"0a09010700410641076c0b"));
            deny(new byte[131073]);
        }else if(args[0].equals("loop"))source=hex(prefix+"0a0b01090003400c000b41000b");
        else if(args[0].equals("trap"))source=hex(prefix+"0a05010300000b");
        else if(args[0].equals("type"))source=hex(prefix.replace("017f03","017e03")+"0a0601040042010b");
        WasmProgram.check(source);
        LocalProgram.Result result=new LocalProgram.Result(wasm(source),0);
        if(args[0].equals("ok")?result.code!=0||!result.text.equals("42"):result.code==0)throw new AssertionError(result.report());
        if(args[0].equals("loop")&&!result.text.contains("budget"))throw new AssertionError(result.report());
        System.out.println("PASS "+args[0]+" "+result.text);
    }
}
class JSONObjectTest {
    static void checkRuntime()throws Exception{
        if(!"WAMR".equals(YafKernel.inspect(new File("out/check.wasm")).getString("runtime")))throw new AssertionError();
    }
}
