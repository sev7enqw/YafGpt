package local.yaf.studio;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static java.nio.file.Files.newInputStream;

/** Single pass over a project file. No commands, substitutions or regex from the data. */
final class StreamFilter {
    static final int LIMIT=16<<20, LINE=32768, WINDOW=65536;
    private static final class Stage {
        String op,arg="",previous;
        int n,window;
        long count,total;
        ArrayDeque<String> tail;
        Stage(String spec)throws IOException{
            String[] parts=spec.trim().split(" +",2);
            op=parts[0];
            if(parts.length==2)arg=parts[1];
            switch(op){
                case "grep":case "exclude":if(!arg.isEmpty()&&arg.length()<=256)return;break;
                case "wc":if(arg.equals("-l"))return;break;
                case "head":case "tail":case "column":
                    if(!arg.matches("[1-9][0-9]{0,2}|1000"))break;
                    n=Integer.parseInt(arg);
                    if(op.equals("tail"))tail=new ArrayDeque<>();
                    return;
                case "trim":case "lower":case "upper":case "uniq":case "sum":case "min":case "max":
                    if(arg.isEmpty())return;
            }
            throw new IOException("Unknown filter or argument: "+op);
        }
        String apply(String line)throws IOException{
            count++;
            switch(op){
                case "grep":return line.contains(arg)?line:null;
                case "exclude":return line.contains(arg)?null:line;
                case "trim":return line.trim();
                case "lower":return line.toLowerCase(Locale.ROOT);
                case "upper":return line.toUpperCase(Locale.ROOT);
                case "uniq":
                    if(line.equals(previous))return null;
                    previous=line;return line;
                case "head":return count<=n?line:null;
                case "tail":
                    if(tail.size()==n)window-=tail.removeFirst().length();
                    window+=line.length();
                    if(window>WINDOW)throw new IOException("tail window > 64 Ki characters");
                    tail.addLast(line);return null;
                case "column":
                    int start=0;
                    for(int i=1;i<n;i++){
                        int tab=line.indexOf('\t',start);
                        if(tab<0)throw new IOException("Missing TSV column at row "+count);
                        start=tab+1;
                    }
                    int end=line.indexOf('\t',start);
                    return line.substring(start,end<0?line.length():end);
                case "wc":return null;
                default:
                    try{
                        long x=Long.parseLong(line.trim());
                        if(op.equals("sum"))total=Math.addExact(total,x);
                        else if(count==1)total=x;
                        else total=op.equals("min")?Math.min(total,x):Math.max(total,x);
                    }catch(ArithmeticException|NumberFormatException ex){
                        throw new IOException("Expected signed 64-bit number, or overflow at row "+count);
                    }
                    return null;
            }
        }
    }
    private final Stage[] stages;
    private final StringBuilder output=new StringBuilder();
    private int written;

    private StreamFilter(String filters)throws IOException{
        if(filters.length()>1024||filters.matches("(?s).*\\p{Cntrl}.*"))throw new IOException("Invalid pipeline");
        String[] parts=filters.split(" +[|] +",-1);
        if(parts.length>8)throw new IOException("At most eight stages");
        stages=new Stage[parts.length];
        for(int i=0;i<parts.length;i++)stages[i]=new Stage(parts[i]);
    }
    private void emit(int index,String line)throws IOException{
        for(int i=index;i<stages.length;i++){
            line=stages[i].apply(line);
            if(line==null)return;
            if(line.length()>LINE)throw new IOException("Expanded line too long");
        }
        if(written++>0)output.append('\n');
        output.append(line);
        if(output.length()>Workspace.TEXT)throw new IOException("Use more selective filters");
    }
    private String finish()throws IOException{
        for(int i=0;i<stages.length;i++){
            Stage stage=stages[i];
            switch(stage.op){
                case "tail":for(String line:stage.tail)emit(i+1,line);break;
                case "wc":emit(i+1,Long.toString(stage.count));break;
                case "min":case "max":
                    if(stage.count==0)throw new IOException("No rows for min/max");
                    // fall through
                case "sum":emit(i+1,Long.toString(stage.total));break;
            }
        }
        String value=output.toString();
        if(value.getBytes(StandardCharsets.UTF_8).length>Workspace.TEXT)throw new IOException("Result > 128 KiB");
        return value;
    }
    static String run(Workspace w,String name,String filters)throws IOException{
        StreamFilter pipeline=new StreamFilter(filters);
        java.nio.file.Path path=Workspace.safe(w.root,name);
        long size=java.nio.file.Files.size(path);
        if(!path.toFile().isFile()||size>LIMIT)throw new IOException("Expected project file <= 16 MiB");
        Workspace.check();
        try(InputStream raw=newInputStream(path);
            Reader reader=new InputStreamReader(new FilterInputStream(raw){
                long bytes;
                public int read(byte[] b,int off,int len)throws IOException{
                    int n=super.read(b,off,len);
                    if(n>0&&((bytes+=n)>size)||n<0&&bytes!=size)throw new IOException("File size changed");
                    return n;
                }
            },StandardCharsets.UTF_8.newDecoder())){
            char[] buf=new char[8192];
            StringBuilder line=new StringBuilder();
            int len;
            while((len=reader.read(buf))!=-1){
                Workspace.check();
                for(int i=0;i<len;i++){
                    char ch=buf[i];
                    if(ch=='\n'){
                        int last=line.length()-1;
                        if(last>=0&&line.charAt(last)=='\r')line.setLength(last);
                        pipeline.emit(0,line.toString());
                        line.setLength(0);
                    }else{
                        if(ch==0||line.length()>=LINE)throw new IOException("NUL or line > 32768 characters");
                        line.append(ch);
                    }
                }
            }
            if(line.length()!=0)pipeline.emit(0,line.toString());
        }
        Workspace.check();
        return pipeline.finish();
    }
}
