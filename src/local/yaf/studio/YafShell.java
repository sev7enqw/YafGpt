package local.yaf.studio;

import android.os.*;
import android.app.ActivityManager;
import org.json.*;
import java.util.*;
import java.io.*;

final class YafShell {
    final ToolRegistry tools;
    final Engine e;
    final Workspace w;
    final String key;
    final boolean local;
    String cwd;
    YafShell(ToolRegistry tools){
        this.tools=tools;e=tools.e;w=tools.w;
        local=e.job.request.startsWith("/yaf ");
        key="yaf/"+e.job.project+"/";
        cwd=local?e.prefs.getString(key+"cwd","/work"):"/work";
    }
    JSONObject resources()throws JSONException{
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
        e.getSystemService(ActivityManager.class).getMemoryInfo(info);
        PowerManager power=e.getSystemService(PowerManager.class);
        BatteryManager bm=e.getSystemService(BatteryManager.class);
        int temp=power.getCurrentThermalStatus(),battery=bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        int mode=e.prefs.getInt("yafMode",1);
        boolean wait=YafKernel.shouldWait(info.lowMemory,temp,battery,bm.isCharging(),mode);
        return new JSONObject().put("cwd",cwd).put("api",Build.VERSION.SDK_INT)
            .put("abis",new JSONArray(Arrays.asList(Build.SUPPORTED_ABIS))).put("availableMiB",info.availMem>>20)
            .put("storageMiB",w.root.toFile().getUsableSpace()>>20).put("thermalStatus",temp)
            .put("batteryPercent",battery>=0&&battery<=100?battery:JSONObject.NULL).put("charging",bm.isCharging())
            .put("powerSave",power.isPowerSaveMode()).put("profile",new String[]{"eco","balanced","performance"}[mode])
            .put("deferCompute",wait).put("runtimes","Android native, isolated QuickJS, MicroPython, WAMR batch, YafX64 static ELF subset").put("guest","x86-64 subset, no Linux kernel").put("wasmRows",ComputeJob.ROWS).put("streamBytes",StreamFilter.LIMIT);
    }
    String execute(String command)throws Exception{
        if(e.remote||!e.job.work.isEmpty())throw new Cloud.Issue("Только локальный проект.");
        long start=System.nanoTime();
        e.broker.scope();
        String runtime="YafOS";
        try{
            if(command.length()>1024||command.matches("(?s).*\\p{Cntrl}.*"))throw new IOException("Одна строка до 1024 символов.");
            if(command.startsWith("stream ")){
                int sep=command.indexOf(" | ");
                if(sep<=7)return YafKernel.report(runtime,2,"","stream FILE | FILTER",start).toString();
                String file=YafKernel.project(YafKernel.normalize(command.substring(7,sep).trim(),cwd));
                if(resources().getBoolean("deferCompute"))
                    return YafKernel.report(runtime,75,"","Недостаточно ресурсов. Проверь env.",start).toString();
                e.broker.approve("Потоковое чтение",file,false,false);
                e.record("Инструмент • YafOS • "+UUID.randomUUID()+"\n$ "+command);
                try{
                    String value=StreamFilter.run(w,file,command.substring(sep+3));
                    return YafKernel.report("YafOS stream",0,value,"",start).toString();
                }catch(IOException invalid){
                    e.guard();
                    return YafKernel.report("YafOS stream",1,"","Проверь UTF-8, размер файла и фильтры.",start).toString();
                }
            }
            TextPipeline pipeline;
            try{pipeline=new TextPipeline(command);}
            catch(IllegalArgumentException ex){return YafKernel.report(runtime,2,"",ex.getMessage(),start).toString();}
            String[] parts=pipeline.command.split(" +",2);
            String op=parts[0],arg=parts.length==2?parts[1]:"";
            int[] wasmArgs=null;
            if(op.equals("wasm")){
                try{
                    WasmProgram.Call call=new WasmProgram.Call(arg);
                    wasmArgs=call.args;
                    arg=call.path;
                }catch(IOException ex){
                    return YafKernel.report("WAMR",2,"",ex.getMessage(),start).toString();
                }
                op="run";
            }
            String path=null,out="";
            if(local&&!op.equals("history")){
                String old=e.prefs.getString(key+"history","");
                String next=command+"\n"+old;
                e.prefs.edit().putString(key+"history",next.substring(0,Math.min(next.length(),5000))).apply();
            }
            e.record("Инструмент • YafOS • "+UUID.randomUUID()+"\n$ "+command);
            if(op.matches("cd|ls|cat|inspect|run|checkpoint|versions|python"))path=YafKernel.normalize(arg.isEmpty()?cwd:arg,cwd);
            switch(op){
                case "selftest":
                    if(!arg.isEmpty())throw new Cloud.Issue("selftest без параметров");
                    if(resources().getBoolean("deferCompute"))
                        return YafKernel.report(runtime,75,"","Недостаточно ресурсов. Проверь env.",start).toString();
                    try{
                        out=ComputeDiagnostics.run(job->{e.guard();return Sandbox.executeJob(e,job);});
                    }catch(IOException failure){throw new Cloud.Issue("Самопроверка • "+failure.getMessage());}
                    break;
                case "pwd":out=cwd;break;
                case "help":out=YafKernel.help();break;
                case "history":
                    if(!local)throw new Cloud.Issue("История доступна владельцу в терминале.");
                    out=e.prefs.getString(key+"history","");break;
                case "env":out=resources().toString();break;
                case "cd":
                case "ls":{
                    if(path.equals("/phone"))out="/phone/gallery\n/phone/applications\n/phone/documents";
                    else{
                        out=tools.invoke("fs_list",new JSONObject().put("path",path).put("offset","0"));
                        if(op.equals("cd")&&out.equals("Всего • 0")&&!path.matches("/work|/shared|/exports|/apps"))
                            throw new Cloud.Issue("Каталог пуст или недоступен.");
                    }
                    if(op.equals("cd")){
                        cwd=path;
                        if(local)e.prefs.edit().putString(key+"cwd",cwd).apply();
                        out=cwd;
                    }
                    break;
                }
                case "find":
                    out=tools.invoke("fs_find",new JSONObject().put("path",cwd).put("query",arg).put("offset","0"));break;
                case "slice":{
                    String[] fields=arg.split(" +",3);
                    if(fields.length!=3)throw new IOException("slice OFFSET LENGTH FILE");
                    out=tools.invoke("fs_read",new JSONObject().put("path",YafKernel.normalize(fields[2],cwd))
                        .put("offset",fields[0]).put("length",fields[1]));break;
                }
                case "cat":out=tools.invoke("read",new JSONObject().put("path",YafKernel.project(path)));break;
                case "grep":if(arg.isEmpty())throw new IOException("grep TEXT");
                    out=tools.invoke("grep",new JSONObject().put("text",arg));break;
                case "tools":out=tools.invoke("programs",new JSONObject());break;
                case "versions":
                case "checkpoint":
                    out=tools.invoke(op,new JSONObject().put("path",YafKernel.project(path)));break;
                case "inspect":
                case "python":
                case "run":{
                    String file=YafKernel.project(path);
                    e.broker.approve("Определить формат",file,false,false);
                    JSONObject info=YafKernel.inspect(Inbox.file(w,file));
                    if(op.equals("inspect")){out=info.toString();break;}
                    runtime=info.getString("runtime");
                    if((wasmArgs!=null&&!runtime.equals("WAMR"))||!runtime.matches("QuickJS|MicroPython|WAMR|YafX64")||(op.equals("python")&&!runtime.equals("MicroPython")))
                        return YafKernel.report("none",126,info.toString(),"Нет совместимого исполнителя. Файл не запускался.",start).toString();
                    if(resources().getBoolean("deferCompute"))
                        return YafKernel.report(runtime,75,"","Недостаточно ресурсов. Проверь env.",start).toString();
                    String report=tools.invoke("run",new JSONObject().put("path",file),wasmArgs);
                    int code=YafKernel.exit(report);
                    String text=report.substring(report.indexOf('\n')+1);
                    return YafKernel.report(runtime,code,code==0?pipeline.apply(text):"",code==0?"":text,start).toString();
                }
                default:return YafKernel.report(runtime,127,"","Нет такой команды. Список: help",start).toString();
            }
            return YafKernel.report(runtime,0,pipeline.apply(out),"",start).toString();
        }catch(InterruptedException ex){throw ex;}
        catch(Exception ex){
            e.guard();
            String msg=ex instanceof Cloud.Issue?ex.getMessage():"Проверь путь, права и формат файла.";
            return YafKernel.report(runtime,1,"",msg==null?"Ошибка":msg,start).toString();
        }
    }
}
