package local.yaf.studio;

import java.io.*;
import java.util.*;
import org.json.*;

// No shell evaluation, expansion, environment inheritance, network or process launch.
final class YafKernel {
    static String normalize(String raw,String cwd)throws IOException{
        if(raw.isEmpty()||raw.length()>512)throw new IOException("path");
        String path=raw.startsWith("/")?raw:(cwd.equals("/")?"":cwd)+"/"+raw;
        String[] aliases={"workspace","tools","phone/gallery","phone/photos","phone/applications","phone/documents","phone/storage","output"};
        String[] targets={"work","work/tools","photos","photos","apps","shared","shared","exports"};
        for(int i=0;i<aliases.length;i++){
            String a="/"+aliases[i];
            if(path.equals(a)||path.startsWith(a+"/")){path="/"+targets[i]+path.substring(a.length());break;}
        }
        if(!path.equals("/")&&!path.equals("/phone"))new VirtualDisk.Path(path);
        return path;
    }
    static String project(String path)throws IOException{
        VirtualDisk.Path p=new VirtualDisk.Path(path);
        if(!p.mount.equals("work"))throw new IOException("Сначала создай рабочую копию через fs_stage.");
        return p.file();
    }
    static String arch(int machine){
        switch(machine){
            case 3:case 0x14c:return "x86";
            case 62:case 0x8664:return "x86_64";
            case 40:case 0x1c4:return "arm";
            case 183:case 0xaa64:return "arm64";
            case 243:return "riscv";
            default:return "unknown";
        }
    }
    static JSONObject inspect(File file)throws Exception{
        if(!file.isFile())throw new IOException("Файл не найден.");
        byte[] b=new byte[64];int n;
        String format="unknown",cpu="unknown",runtime="none";
        JSONObject details=new JSONObject();
        String name=file.getName().toLowerCase(Locale.ROOT);
        try(RandomAccessFile r=new RandomAccessFile(file,"r")){
            n=(int)Math.min(r.length(),b.length);r.readFully(b,0,n);
            if(n>=20&&b[0]==127&&b[1]=='E'&&b[2]=='L'&&b[3]=='F'){
                format="ELF";int m=(b[18]&255)|((b[19]&255)<<8);
                cpu=arch(b[5]==2?((m&255)<<8)|(m>>8):m);
                details.put("bits",b[4]==2?64:b[4]==1?32:0);
                if(cpu.equals("x86_64")){
                    try{
                        X64Guest.read(file);
                        runtime="YafX64";
                        details.put("profile","static ELF64 subset, virtual stdin/stdout/exit, no libc");
                    }catch(IOException unsupported){details.put("unsupported",true);}
                }
            }else if(n>=2&&b[0]=='M'&&b[1]=='Z'){
                format="MZ";
                if(n==64){
                    r.seek(60);long at=Integer.reverseBytes(r.readInt())&0xffffffffL;
                    if(at>=64&&at<=r.length()-6){
                        r.seek(at);if(r.readInt()==0x50450000){format="PE";cpu=arch(Short.reverseBytes(r.readShort())&65535);}
                    }
                }
            }else if(n>=4&&b[0]==0&&b[1]=='a'&&b[2]=='s'&&b[3]=='m'){
                format="WASM";
                try{WasmProgram.read(file);runtime="WAMR";details.put("profile","scalar run(0..16 i32) -> i32");}
                catch(IOException unsupported){details.put("unsupported",true);}
            }
            else if(n>=4&&b[0]=='P'&&b[1]=='K'){
                JSONObject info=ArchiveInfo.inspect(file);
                format=info.optBoolean("androidManifest")?"APK container":"ZIP";
                details.put("archive",info);
            }else if(n>=5&&new String(b,0,5,"US-ASCII").equals("%PDF-"))format="PDF";
            else if(n>=8&&(b[0]&255)==137&&b[1]=='P'&&b[2]=='N'&&b[3]=='G')format="PNG";
            else if(n>=3&&(b[0]&255)==255&&(b[1]&255)==216&&(b[2]&255)==255)format="JPEG";
            else if(n>=12&&b[4]=='f'&&b[5]=='t'&&b[6]=='y'&&b[7]=='p')format="ISO BMFF";
            else if(name.endsWith(".py")){Workspace.text(file.toPath());format="Python candidate";runtime="MicroPython";}
            else if(name.endsWith(".js")){
                Workspace.text(file.toPath());format="JavaScript candidate";runtime="QuickJS";
            }
        }
        return details.put("format",format).put("architecture",cpu).put("bytes",file.length())
            .put("runtime",runtime).put("dependenciesChecked",false).put("executed",false);
    }
    static String help(){
        return "selftest · pwd · cd DIR · ls [DIR] · find TEXT · slice OFFSET LENGTH FILE · cat FILE · grep TEXT · inspect FILE · run FILE.js · run FILE.wasm · run FILE.elf · stream FILE | grep TEXT | wc -l · wasm N [N ...] -- FILE · python FILE.py · env · tools · versions FILE · checkpoint FILE · history\\n"+
            "/work  /tools  /exports  /phone/gallery/YYYY-MM  /phone/applications  /phone/documents\\n"+
            "Фильтры через пробелы: cat log.txt | grep ERROR | sort | uniq | head 10. Также tail N, wc -l. Пробелы в пути допустимы. Нет системной оболочки или подстановок.";
    }
    static JSONObject report(String runtime,int exit,String out,String error,long start)throws JSONException{
        return new JSONObject().put("exitCode",exit).put("runtime",runtime)
            .put("state",exit==0?"COMPLETED":"FAILED").put("durationMs",(System.nanoTime()-start)/1000000)
            .put("stdout",out.substring(0,Math.min(8000,out.length()))).put("truncated",out.length()>8000)
            .put("stderr",error.substring(0,Math.min(error.length(),1200))).put("createdFiles",new JSONArray());
    }
    static int exit(String output){
        if(!output.startsWith("exit "))return 1;
        try{return Integer.parseInt(output.split(" ",3)[1]);}catch(RuntimeException invalid){return 1;}
    }
    static boolean shouldWait(boolean low,int thermal,int battery,boolean charging,int mode){
        return low||thermal>=4||(thermal>=3&&mode<2)||
            (!charging&&battery>=0&&battery<(mode==0?20:mode==1?10:5));
    }
}
