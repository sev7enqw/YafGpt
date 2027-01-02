package local.yaf.studio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Bind only explicitly selected UTF-8 documents as inert strings in an isolated runtime. */
final class LocalProgram {
    static final class Result {
        final int code;
        final long millis;
        final String text;
        Result(byte[] data,long millis)throws IOException{
            if(data==null||data.length<1||data.length>32768)throw new IOException("invalid output");
            code=data[0]&255;
            this.millis=millis;
            text=new String(data,1,data.length-1,StandardCharsets.UTF_8);
        }
        String report(){
            return "exit "+code+" • "+millis+" мс"+
                (code==124?" • время истекло":code==125?" • лимит вывода":"")+"\n"+text;
        }
        String check(String expected){
            if(code!=0)return "ERROR • "+report();
            if(text.isEmpty())return "ERROR • нет вывода print()";
            String actual=text.replace("\r\n","\n");
            if(actual.endsWith("\n"))actual=actual.substring(0,actual.length()-1);
            expected=expected.replace("\r\n","\n");
            if(actual.equals(expected))return "PASS • "+millis+" мс";
            int i=0;
            while(i<actual.length()&&i<expected.length()&&actual.charAt(i)==expected.charAt(i))i++;
            return "MISMATCH • exit 0 • позиция UTF-16 "+i+"\nОжидалось "+sample(expected,i)+"\nПолучено "+sample(actual,i);
        }
        private static String sample(String s,int offset){
            return literal(s.substring(Math.max(0,offset-40),Math.min(s.length(),offset+120)))+" • длина "+s.length();
        }
        String save(Workspace workspace,String path)throws IOException{
            if(code!=0||text.isEmpty())throw new IOException("no valid result");
            if(Workspace.safe(workspace.root,path).toFile().exists())throw new IOException("exists");
            return workspace.write(path,text);
        }
    }
    static boolean isProgram(String path){
        return path.matches("tools/[\\p{L}0-9_-]{1,60}\\.(js|py)");
    }
    static String catalog(Workspace w)throws IOException{
        StringBuilder out=new StringBuilder();
        for(String name:w.files()){
            if(!isProgram(name))continue;
            if(out.length()>3000){out.append("…");break;}
            out.append(name).append('\n');
        }
        return out.length()==0?"Утилит в tools/ пока нет.":out.toString();
    }
    static String prepare(Workspace w,String program,String inputs,String destination)throws IOException{
        if(!isProgram(program)||Workspace.safe(w.root,destination).toFile().exists())throw new IOException("path");
        return bind(w,inputs,w.read(program),program.endsWith(".py"));
    }
    static String literal(String text){
        StringBuilder out=new StringBuilder("\"");
        for(int i=0;i<text.length();i++){
            char ch=text.charAt(i);
            if(ch=='"'||ch=='\\')out.append('\\').append(ch);
            else if(ch<32||ch==0x2028||ch==0x2029)out.append("\\u").append(Integer.toHexString(ch+65536).substring(1));
            else out.append(ch);
        }
        return out.append('"').toString();
    }
    static String bind(Workspace workspace,String paths,String code)throws IOException{
        return bind(workspace,paths,code,false);
    }
    static String bind(Workspace workspace,String paths,String code,boolean py)throws IOException{
        return bindInputs(paths,code,py,workspace::read);
    }
    interface Input {String get(String name)throws IOException;}
    static String example(String name,String value,String code,boolean py)throws IOException{
        if(name.isEmpty()||name.contains("|")||name.length()>200||value.length()>8192)throw new IOException("example");
        return bindInputs(name,code,py,key->value);
    }
    static String bindInputs(String paths,String code,boolean py,Input input)throws IOException{
        String[] names=paths.split("\\|",-1);
        if(names.length>8||code.trim().isEmpty())throw new IOException("inputs");
        Set<String> seen=new HashSet<>();
        StringBuilder js=new StringBuilder(py?"input={}\ninput_paths=[]\n":"\"use strict\";const input=Object.create(null);\n");
        for(String name:names){
            if(!seen.add(name))throw new IOException("duplicate input");
            Workspace.check();
            if(py)js.append("input_paths.append(").append(LocalProgram.literal(name)).append(")\n");
            js.append("input[").append(literal(name)).append("]=")
                .append(literal(input.get(name))).append(";\n");
            if(js.length()>Workspace.TEXT)throw new IOException("128 KiB");
        }
        String program=js.append(py?"":"Object.freeze(input);\n").append(code).toString();
        if(program.getBytes(StandardCharsets.UTF_8).length>Workspace.TEXT)throw new IOException("128 KiB");
        return program;
    }
}
