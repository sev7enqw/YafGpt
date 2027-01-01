package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.nio.file.*;

class Sandbox {
    static native byte[] wasmRows(byte[] source,int[] args,int rows);
    static byte[] hex(String s){return HexFormat.of().parseHex(s);}
    static void deny(byte[] b)throws Exception{
        try{WasmProgram.check(b);throw new AssertionError("accepted");}catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        System.load(new File("out/libyafwasm.so").getAbsolutePath());
        String prefix="0061736d010000000105016000017f030201000707010372756e0000";
        byte[] source=hex(prefix+"0a09010700410641076c0b");
        WasmProgram.check(source);
        int[] values={};
        String expected=null;
        if(args[0].equals("ok")){
            expected="42";
            for(String bad:new String[]{"6 7","1 -- ","1.5 -- a","-2147483649 -- a","2147483648 -- a","1 ".repeat(17)+"-- a"}){
                try{new WasmProgram.Call(bad);throw new AssertionError(bad);}catch(IOException ok){}
            }
            WasmProgram.Call call=new WasmProgram.Call("-2147483648  +2147483647 -- a b.wasm");
            if(!call.path.equals("a b.wasm")||!Arrays.equals(call.args,new int[]{Integer.MIN_VALUE,Integer.MAX_VALUE}))
                throw new AssertionError("parse");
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
        else if(args[0].equals("max")){
            source=hex(prefix.replace("0105016000017f","0115016010"+"7f".repeat(16)+"017f")+"0a06010400200f0b");
            values=new int[16];
            values[15]=Integer.MIN_VALUE;
            expected="-2147483648";
        }else if(args[0].equals("i64")){
            source=hex(prefix.replace("0105016000017f","01060160017e017f")+"0a0601040041010b");
            values=new int[]{1};
        }else if(args[0].equals("over"))values=new int[17];
        else{
            source=Files.readAllBytes(Paths.get("out/mul.wasm"));
            if(args[0].equals("mul")){
                values=new WasmProgram.Call("-6 7 -- mul.wasm").args;
                expected="-42";
            }
        }
        WasmProgram.check(source);
        LocalProgram.Result result=new LocalProgram.Result(wasmRows(source,values,1),0);
        if(expected!=null?result.code!=0||!result.text.equals(expected):result.code==0)throw new AssertionError(result.report());
        if(args[0].equals("loop")&&!result.text.contains("budget"))throw new AssertionError(result.report());
        System.out.println("PASS "+args[0]+" "+result.text);
    }
}
class JSONObjectTest {
    static void checkRuntime()throws Exception{
        if(!"WAMR".equals(YafKernel.inspect(new File("out/check.wasm")).getString("runtime")))throw new AssertionError();
    }
}
