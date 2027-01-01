package local.yaf.studio;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class X64Checks {
    static int checks;
    static byte[] read(String file)throws Exception{return X64Guest.read(new File("out/x64/"+file));}
    static void run(byte[] file,String input,int code,String expected)throws Exception{
        byte[] result=X64Guest.execute(file,input.getBytes(StandardCharsets.UTF_8));
        String text=new String(result,1,result.length-1,StandardCharsets.UTF_8);
        if((result[0]&255)!=code||expected!=null&&!text.equals(expected))throw new AssertionError(text+" status "+result[0]);
        checks++;
    }
    static byte[] program(String hex)throws Exception{
        byte[] image=read("hello");
        System.arraycopy(HexFormat.of().parseHex(hex),0,image,4096,hex.length()/2);
        return image;
    }
    public static void main(String[] args)throws Exception{
        byte[] upper=read("upper"),hello=read("hello");
        run(hello,"",0,"Hello from YafOS x86-64!\n");
        run(upper,"",0,"");
        run(upper,"A9! xyz Привет 🐧",0,"A9! XYZ Привет 🐧");
        run(upper,"a".repeat(32767),0,"A".repeat(32767));
        Random rng=new Random(4096);
        for(int i=0;i<1000;i++){
            StringBuilder b=new StringBuilder();
            int len=rng.nextInt(512);
            for(int j=0;j<len;j++)b.append((char)(32+rng.nextInt(95)));
            run(upper,b.toString(),0,b.toString().toUpperCase(Locale.ROOT));
        }
        run(program("ebfe"),"",124,null);
        run(program("b8270000000f05"),"",126,null);
        run(program("bf07000000b83c0000000f05"),"",7,null);
        run(program("c7050000000000000000"),"",126,null);
        run(program("488b000f05"),"",126,null);
        run(program("c3"),"",126,null);
        run(program("0f0b"),"",126,null);
        run(new byte[8],"",126,null);
        for(int pos:new int[]{0,4,5,6,16,18,20,26,32,52,54,56,64,68}){
            byte[] copy=hello.clone();copy[pos]=(byte)255;run(copy,"",126,null);
        }
        for(int i=0;i<100;i++)run(Arrays.copyOf(hello,i),"",126,null);
        System.out.println("PASS x86-64 "+checks+" checks");
    }
}
