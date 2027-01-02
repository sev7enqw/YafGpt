package local.yaf.studio;

import java.io.*;
import java.util.*;

final class DiskWindow {
    static long number(String raw,long max)throws IOException{
        if(!raw.matches("0|[1-9][0-9]{0,17}"))throw new IOException("decimal");
        long n=Long.parseLong(raw);
        if(n>max)throw new IOException("limit");
        return n;
    }
    static byte[] read(InputStream input,long offset,int count)throws IOException{
        if(input==null||offset<0||count<1||count>4096)throw new IOException("range");
        boolean positioned=false;
        if(offset>0&&input instanceof FileInputStream){
            try{
                java.nio.channels.FileChannel channel=((FileInputStream)input).getChannel();
                long start=channel.position();
                if(start<=Long.MAX_VALUE-offset){
                    channel.position(start+offset);
                    positioned=true;
                }
            }catch(IOException pipe){/* Some providers only supply sequential streams. */}
        }
        byte[] buffer=new byte[count];
        if(!positioned){
            if(offset>1048576)throw new IOException("nonseekable");
            while(offset>0){
                Workspace.check();
                int n=input.read(buffer,0,(int)Math.min(offset,count));
                if(n<=0)throw new IOException("short stream");
                offset-=n;
            }
        }
        int used=0;
        while(used<count){
            Workspace.check();
            int n=input.read(buffer,used,count-used);
            if(n<0)break;
            if(n==0)throw new IOException("stalled");
            used+=n;
        }
        return Arrays.copyOf(buffer,used);
    }
    static String hex(byte[] data){
        String digits="0123456789abcdef";
        StringBuilder out=new StringBuilder(data.length*2);
        for(byte b:data)out.append(digits.charAt((b&255)>>>4)).append(digits.charAt(b&15));
        return out.toString();
    }
}
