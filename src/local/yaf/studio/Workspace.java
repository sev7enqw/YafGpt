package local.yaf.studio;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

final class Workspace {
    final Path root,history;
    static final int TEXT=128*1024;
    static final long MAX=64L<<20;
    // Desktop CLI stages output in the selected directory on the same filesystem.
    Workspace(Path folder)throws IOException{
        root=folder.toRealPath();
        if(!java.nio.file.Files.isDirectory(root))throw new IOException("directory");
        history=root;
    }
    Workspace(File base,String project)throws IOException {
        if(!project.matches("[\\p{L}0-9_-]{1,48}"))throw new IllegalArgumentException();
        root=java.nio.file.Files.createDirectories(base.toPath().resolve("projects").resolve(project)).toRealPath();
        history=java.nio.file.Files.createDirectories(base.toPath().resolve("snapshots").resolve(project));
    }
    static void check()throws InterruptedIOException{
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    static Path safe(Path base,String name)throws IOException{
        if(name.length()>500 || name.contains("\\") || name.matches("(?s).*[\\p{Cntrl}:|].*"))throw new IOException("path");
        Path path=base;
        String[] parts=name.split("/",-1);
        if(parts.length>20)throw new IOException("depth");
        for(String part:parts){
            if(part.isEmpty()||part.equals(".")||part.equals(".."))throw new IOException("path");
            path=path.resolve(part);
            if(java.nio.file.Files.isSymbolicLink(path))throw new IOException("link");
        }
        if(!path.normalize().startsWith(base))throw new IOException("scope");
        return path;
    }
    static String text(Path file)throws IOException{
        if(java.nio.file.Files.size(file)>TEXT)throw new IOException("128 KiB");
        byte[] bytes=java.nio.file.Files.readAllBytes(file);
        String s=new String(bytes,StandardCharsets.UTF_8);
        if(s.indexOf(0)>=0 || !Arrays.equals(bytes,s.getBytes(StandardCharsets.UTF_8)))throw new IOException("utf8");
        return s;
    }
    String read(String name)throws IOException{return text(safe(root,name));}

    String patch(String name,String before,String after)throws IOException{
        if(before.isEmpty()||before.equals(after))throw new IOException("empty patch");
        String text=read(name);
        int start=text.indexOf(before);
        if(start<0)throw new IOException("text not found");
        if(text.indexOf(before,start+1)>=0)throw new IOException("ambiguous patch");
        return write(name,text.substring(0,start)+after+text.substring(start+before.length()));
    }

    String write(String name,String value)throws IOException{
        synchronized(Workspace.class){return writeLocked(name,value);}
    }
    private String writeLocked(String name,String value)throws IOException{
        Path file=safe(root,name);
        String before=file.toFile().exists()?text(file):null;
        if(value.equals(before))return "Без изменений";
        if(value.getBytes(StandardCharsets.UTF_8).length>TEXT || value.indexOf(0)>=0)throw new IOException("size");
        if(root.toFile().getUsableSpace()<2*MAX)throw new IOException("space");
        Path backup=safe(history,name);
        if(before!=null){Versions.save(this,name,before);atomic(backup,before);}
        check();
        atomic(file,value);
        try{
            if(!value.equals(read(name)))throw new IOException("verify");
        }catch(IOException failure){
            if(before!=null)atomic(file,before);
            else java.nio.file.Files.deleteIfExists(file);
            throw failure;
        }
        return "Записано • "+name+" • "+value.length()+" символов";
    }
    static void atomic(Path file,String text)throws IOException{
        java.nio.file.Files.createDirectories(file.getParent());
        Path tmp=java.nio.file.Files.createTempFile(file.getParent(),".save-",null);
        try{
            java.nio.file.Files.write(tmp,text.getBytes(StandardCharsets.UTF_8));
            java.nio.file.Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{java.nio.file.Files.deleteIfExists(tmp);}
    }
    String undo(String name)throws IOException{return write(name,text(safe(history,name)));}
    String diff(String name)throws IOException{
        return diffFrom(name,text(safe(history,name)));
    }
    String diffFrom(String name,String original)throws IOException{
        String[] old=original.split("\n",-1), now=read(name).split("\n",-1);
        int start=0,end=0;
        while(start<Math.min(old.length,now.length)&&old[start].equals(now[start])) start++;
        while(end<Math.min(old.length,now.length)-start && old[old.length-end-1].equals(now[now.length-end-1]))end++;
        StringBuilder b=new StringBuilder("--- "+name+"\n+++ "+name+"\n@@ -"+(start+1)+","+(old.length-start-end)+" +"+(start+1)+","+(now.length-start-end)+" @@\n");
        for(int i=start;i<old.length-end;i++)b.append('-').append(old[i]).append('\n');
        for(int i=start;i<now.length-end;i++)b.append('+').append(now[i]).append('\n');
        return b.toString();
    }
    List<String> files()throws IOException{
        List<String> names=new ArrayList<>();
        try(java.util.stream.Stream<Path> paths=java.nio.file.Files.walk(root)){
            Iterator<Path> it=paths.iterator();
            while(it.hasNext()){
                check();
                Path p=it.next();
                if(p.toFile().isFile())names.add(root.relativize(p).toString());
                if(names.size()>2048)throw new IOException("count");
            }
        }
        Collections.sort(names);
        return names;
    }
    String readMany(String paths)throws IOException{
        String[] parts=paths.split("\\|",-1);
        if(parts.length>32)throw new IOException("count");
        StringBuilder text=new StringBuilder();
        Set<String> seen=new HashSet<>();
        for(String path:parts){
            check();
            if(!seen.add(path))throw new IOException("duplicate");
            String data=read(path);
            text.append(path).append(" [").append(data.length()).append("]\n").append(data).append('\n');
            if(text.length()>12000)throw new IOException("too large");
        }
        return text.toString();
    }
    String names(String query)throws IOException{
        StringBuilder out=new StringBuilder();
        int count=0;
        for(String path:files()){
            if(path.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))&&++count<=60)
                out.append("\n").append(path);
        }
        return "Проект • найдено "+count+(count>60?" • первые 60":"")+out;
    }
    String importText(InputStream in,String dest)throws IOException{
        if(in==null||safe(root,dest).toFile().exists())throw new IOException("destination");
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        copy(in,data,TEXT);
        byte[] raw=data.toByteArray();
        String value=new String(raw,StandardCharsets.UTF_8);
        if(!Arrays.equals(raw,value.getBytes(StandardCharsets.UTF_8)))throw new IOException("utf8");
        check();
        return write(dest,value);
    }
    String search(String word)throws IOException{
        StringBuilder b=new StringBuilder();
        for(String name:files()){
            if(word.isEmpty())b.append(name).append('\n');
            else{
                String data;
                try{data=read(name);}catch(IOException binary){continue;}
                int line=0;
                for(String s:data.split("\n")){
                    line++;
                    if(s.contains(word))b.append(name).append(':').append(line).append(" ").append(s,0,Math.min(s.length(),240)).append('\n');
                    if(b.length()>8000)break;
                }
            }
            if(b.length()>8000)return b+"…";
        }
        return b.length()==0?"Нет результатов":b.toString();
    }
    static long copy(InputStream in,OutputStream out,long left)throws IOException{
        byte[] buf=new byte[32768];
        int n;
        while((n=in.read(buf))!=-1){
            check();
            if((left-=n)<0)throw new IOException("quota");
            out.write(buf,0,n);
        }
        return left;
    }
    void unpack(InputStream source,String folder)throws IOException{
        if(!folder.matches("[\\p{L}0-9_-]{1,48}"))throw new IOException("folder");
        Path target=safe(root,folder);
        if(target.toFile().exists())throw new IOException("exists");
        Path staging=java.nio.file.Files.createTempDirectory(root.getParent(),".import-");
        try(ZipInputStream zip=new ZipInputStream(source)){
            long left=MAX;
            int count=0,files=0;
            ZipEntry entry;
            while((entry=zip.getNextEntry())!=null){
                check();
                if(++count>1024)throw new IOException("count");
                String name=entry.getName();
                if(entry.isDirectory()){
                    safe(staging,name.substring(0,name.length()-1));
                    if(zip.read()!=-1)throw new IOException("directory");
                    continue;
                }
                Path dst=safe(staging,name);
                java.nio.file.Files.createDirectories(dst.getParent());
                try(OutputStream out=java.nio.file.Files.newOutputStream(dst,StandardOpenOption.CREATE_NEW)){
                    left=copy(zip,out,left);
                }
                files++;
            }
            if(files==0)throw new IOException("empty");
            check();
            java.nio.file.Files.move(staging,target,StandardCopyOption.ATOMIC_MOVE);
        }finally{
            if(staging.toFile().exists())try(java.util.stream.Stream<Path> paths=java.nio.file.Files.walk(staging)){
                paths.sorted(Comparator.reverseOrder()).forEach(p->p.toFile().delete());
            }
        }
    }
    void pack(OutputStream dest)throws IOException{
        List<String> names=files();
        if(names.isEmpty())throw new IOException("empty");
        long left=MAX;
        try(ZipOutputStream zip=new ZipOutputStream(dest)){
            for(String name:names){
                zip.putNextEntry(new ZipEntry(name));
                try(InputStream in=java.nio.file.Files.newInputStream(safe(root,name))){
                    left=copy(in,zip,left);
                }
                zip.closeEntry();
            }
        }
    }
}
