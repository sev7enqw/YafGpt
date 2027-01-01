package local.yaf.studio;

import java.io.*;
import java.util.Arrays;

/** Portable scalar profile. WAMR validates types and executable instructions. */
final class WasmProgram {
    static final int LIMIT=131072;
    static final int MAX_ARGS=16;

    static final class Call {
        final String path;
        final int[] args;
        Call(String text)throws IOException{
            int sep=text.indexOf(" -- ");
            if(sep<1||text.substring(sep+4).trim().isEmpty())
                throw new IOException("wasm N [N ...] -- FILE");
            path=text.substring(sep+4).trim();
            args=arguments(text.substring(0,sep));
        }
    }

    private static int[] arguments(String text)throws IOException{
        if(text.trim().isEmpty())throw new IOException("wasm N [N ...] -- FILE");
        String[] parts=text.split(" +");
        if(parts.length>MAX_ARGS)throw new IOException("WASM: максимум 16 аргументов");
        int[] values=new int[parts.length];
        for(int i=0;i<values.length;i++){
            try{
                if(!parts[i].matches("[+-]?[0-9]+"))throw new NumberFormatException();
                values[i]=Integer.parseInt(parts[i]);
            }catch(NumberFormatException ex){
                throw new IOException("WASM: нужен десятичный i32, позиция "+(i+1));
            }
        }
        return values;
    }
    private static final byte[] HEADER={0,97,115,109,1,0,0,0};
    static byte[] read(File file)throws IOException{
        long n=file.length();
        if(n<8||n>LIMIT)throw new IOException("WASM size");
        byte[] bytes=new byte[(int)n];
        try(DataInputStream in=new DataInputStream(new FileInputStream(file))){
            in.readFully(bytes);
            if(in.read()!=-1)throw new IOException("WASM changed");
        }
        check(bytes);
        return bytes;
    }
    private static int length(InputStream in)throws IOException{
        int result=0;
        for(int shift=0;shift<=14;shift+=7){
            int b=in.read();
            if(b<0)throw new EOFException();
            result|=(b&127)<<shift;
            if(b<128)return result;
        }
        throw new IOException("WASM length");
    }
    static void check(byte[] bytes)throws IOException{
        if(bytes.length<8||bytes.length>LIMIT||!Arrays.equals(HEADER,Arrays.copyOf(bytes,8)))
            throw new IOException("WASM header");
        ByteArrayInputStream in=new ByteArrayInputStream(bytes,8,bytes.length-8);
        int[] sections={1,3,7,10};
        int next=0;
        while(in.available()>0){
            int kind=in.read(),n=length(in);
            if(n>in.available())throw new EOFException();
            if(kind!=0&&(next==sections.length||kind!=sections[next++]))
                throw new IOException("WASM profile");
            if(kind==7){
                int before=in.available();
                if(length(in)!=1||length(in)!=3||in.read()!='r'||in.read()!='u'||in.read()!='n'||in.read()!=0)
                    throw new IOException("WASM export");
                length(in);
                if(before-in.available()!=n)throw new IOException("WASM export length");
            }else if(in.skip(n)!=n)throw new EOFException();
        }
        if(next!=sections.length)throw new IOException("WASM sections");
    }
}
