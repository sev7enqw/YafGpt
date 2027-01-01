package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

// Virtual names are never passed to the OS as absolute paths.
final class VirtualDisk {
    static final class Path {
        final String mount,relative;
        Path(String raw)throws IOException{
            if(!raw.startsWith("/")||raw.length()>512||raw.matches("(?s).*[\\p{Cntrl}\\p{Cf}:|\\\\].*"))
                throw new IOException("invalid path");
            String[] parts=raw.substring(1).split("/",-1);
            if(parts.length>21||!parts[0].matches("work|shared|exports|apps|photos"))throw new IOException("mount");
            for(String part:parts)if(part.isEmpty()||part.equals(".")||part.equals(".."))throw new IOException("segment");
            mount=parts[0];
            relative=parts.length==1?"":raw.substring(mount.length()+2);
        }
        String file()throws IOException{
            if(relative.isEmpty())throw new IOException("file expected");
            return relative;
        }
    }
    static int offset(String raw)throws IOException{
        if(!raw.matches("0|[1-9][0-9]{0,3}"))throw new IOException("offset");
        return Integer.parseInt(raw);
    }
    static String list(String directory,Collection<String> files,int start)throws IOException{
        Path p=new Path(directory);
        String prefix=p.relative.isEmpty()?"":p.relative+"/";
        TreeSet<String> children=new TreeSet<>();
        for(String file:files){
            Workspace.check();
            if(!file.startsWith(prefix)||file.length()==prefix.length())continue;
            String rest=file.substring(prefix.length());
            int slash=rest.indexOf('/');
            String item=directory+"/"+(slash<0?rest:rest.substring(0,slash));
            try{new Path(item);}catch(IOException invalid){continue;}
            children.add(item+(slash<0?"":" [dir]"));
        }
        return page(children,start);
    }
    static String page(Collection<String> items,int start)throws IOException{
        if(start<0||start>items.size())throw new IOException("offset");
        StringBuilder out=new StringBuilder();int i=0,n=0;
        for(String s:items){
            if(i++<start)continue;
            if(n>=50||out.length()+s.length()>9500)break;
            out.append(s).append('\n');n++;
        }
        return out+"Всего • "+items.size()+(start+n<items.size()?" • offset="+(start+n):"");
    }
    interface Reader { InputStream open(Path path)throws Exception; }
    // Materialize only the requested documents before the isolated process starts.
    static String bind(String paths,String code,Reader reader)throws Exception{
        return bind(paths,code,reader,false);
    }
    static String bind(String paths,String code,Reader reader,boolean py)throws Exception{
        String[] parts=paths.split("\\|",-1);
        if(parts.length>8||code.trim().isEmpty())throw new IOException("inputs");
        Set<String> seen=new LinkedHashSet<>();
        for(String name:parts){
            Path p=new Path(name);p.file();
            if(!p.mount.matches("shared|work|exports")||!seen.add(name))throw new IOException("source");
        }
        StringBuilder js=new StringBuilder(py?"input={}\ninput_paths=[]\n":"\"use strict\";const input=Object.create(null);\n");
        int left=Workspace.TEXT;
        for(String name:seen){
            Workspace.check();
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            try(InputStream in=reader.open(new Path(name))){
                if(in==null)throw new IOException("unavailable");
                left=(int)Workspace.copy(in,buf,left);
            }
            byte[] data=buf.toByteArray();
            String text=new String(data,StandardCharsets.UTF_8);
            if(text.indexOf(0)>=0||!Arrays.equals(data,text.getBytes(StandardCharsets.UTF_8)))throw new IOException("UTF-8");
            if(py)js.append("input_paths.append(").append(LocalProgram.literal(name)).append(")\n");
            js.append("input[").append(LocalProgram.literal(name)).append("]=")
                .append(LocalProgram.literal(text)).append(";\n");
            if(js.length()>Workspace.TEXT)throw new IOException("limit");
        }
        String program=js.append(py?"":"Object.freeze(input);\n").append(code).toString();
        if(program.getBytes(StandardCharsets.UTF_8).length>Workspace.TEXT)throw new IOException("limit");
        return program;
    }
}
