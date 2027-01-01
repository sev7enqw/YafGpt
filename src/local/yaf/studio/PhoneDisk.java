package local.yaf.studio;

import android.net.Uri;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

final class PhoneDisk {
    final Engine e;
    final Workspace w;
    final File exports;
    boolean projectOnly;
    final Map<String,Photos.Card> pictures=new LinkedHashMap<>();
    PhoneDisk(Engine engine,Workspace workspace){
        e=engine;w=workspace;
        exports=new File(new File(e.getFilesDir(),"exports"),e.job.project);
    }
    String roots(){
        boolean allowed=e.checkSelfPermission(Photos.permissions()[0])==0;
        boolean partial=android.os.Build.VERSION.SDK_INT>=34&&e.checkSelfPermission(Photos.PART)==0;
        return "/work • проект\n/exports • локальные результаты проекта\n/apps • публичные карточки приложений"+
            "\n/shared • "+(e.job.scope.isEmpty()?"папка не подключена":"папка SAF")+
            "\n/photos • "+(allowed?"фото по месяцам":partial?"только выбранные фото":"нет доступа");
    }
    InputStream open(VirtualDisk.Path path)throws Exception{
        e.broker.scope();
        String file=path.file();
        switch(path.mount){
            case "work":return new FileInputStream(Inbox.file(w,file));
            case "shared":{
                Uri uri=new Files(e).scan("/copy").get(file);
                if(uri==null)throw new Cloud.Issue("Имя отсутствует или неоднозначно.");
                return e.getContentResolver().openInputStream(uri);
            }
            case "exports":{
                if(file.contains("/")||!exports.isDirectory())throw new IOException("export");
                File f=Workspace.safe(exports.toPath(),file).toFile();
                if(!f.isFile())throw new IOException("export");
                return new FileInputStream(f);
            }
            case "photos":{
                Photos.Card card=pictures.get(file);
                if(card==null)throw new Cloud.Issue("Повтори fs_list для месяца в этой задаче.");
                return e.getContentResolver().openInputStream(card.uri);
            }
            default:throw new IOException("unavailable");
        }
    }
    String list(String raw,int offset)throws Exception{
        if(raw.equals("/"))return roots();
        VirtualDisk.Path path=new VirtualDisk.Path(raw);
        switch(path.mount){
            case "work":return VirtualDisk.list(raw,w.files(),offset);
            case "shared":return VirtualDisk.list(raw,new Files(e).scan("/copy").keySet(),offset);
            case "exports":{
                List<String> names=new ArrayList<>();
                File[] files=exports.listFiles();
                if(files!=null)for(File file:files)if(file.isFile()&&!file.getName().startsWith("."))names.add(file.getName());
                return VirtualDisk.list(raw,names,offset);
            }
            case "apps":{
                if(!path.relative.isEmpty())throw new IOException("mount");
                List<String> rows=new ArrayList<>();
                for(Map.Entry<String,String> app:Launcher.installed(e).entrySet())
                    rows.add("/apps/"+app.getKey()+" • "+AppFacts.clean(app.getValue()));
                return VirtualDisk.page(rows,offset);
            }
            case "photos":{
                if(path.relative.isEmpty())return roots()+"\nУкажи /photos/YYYY-MM";
                if(!path.relative.matches("[0-9]{4}-(0[1-9]|1[0-2])")||offset!=0)throw new IOException("month");
                pictures.clear();
                String status=Photos.find(e,path.relative);
                StringBuilder rows=new StringBuilder(status);
                for(Photos.Card card:Photos.results){
                    String key=path.relative+"/"+UUID.randomUUID();
                    pictures.put(key,card);
                    rows.append("\n/photos/").append(key).append(" • ").append(AppFacts.clean(card.label));
                }
                return rows.toString();
            }
            default:throw new IOException("mount");
        }
    }
    String stage(String raw,String id)throws Exception{
        VirtualDisk.Path p=new VirtualDisk.Path(raw);
        String file=p.file();
        if(p.mount.equals("work"))return Inbox.local(e,w,"file_info",file,"","");
        if(p.mount.equals("apps")){
            if(!Launcher.installed(e).containsKey(file))throw new Cloud.Issue("Пакет не виден в /apps.");
            String json=AppReport.snapshot(e,file).toString(2);
            String name="reports/"+UUID.randomUUID()+".json";
            e.broker.scope();e.store.begin(e.job.id,id);
            return w.write(name,json)+"\nСохранены только публичные сведения о пакете.";
        }
        try(InputStream in=open(p)){
            String name=file.substring(file.lastIndexOf('/')+1);
            if(p.mount.equals("photos")){
                String mime=e.getContentResolver().getType(pictures.get(file).uri);
                String ext=android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
                if(ext!=null)name+="."+ext;
            }
            e.store.begin(e.job.id,id);
            String copy=Transfers.save(w,in,name,-1,(n,total)->e.guard());
            return "Проверена копия • "+Inbox.local(e,w,"file_info",copy,"","");
        }
    }
    String invoke(String name,JSONObject args)throws Exception{
        if(e.remote||!e.job.work.isEmpty())throw new Cloud.Issue("Доступно только в локальном проекте.");
        e.broker.scope();
        String id=name+" • "+UUID.randomUUID();
        String raw=args.getString(name.equals("fs_run")?"paths":"path");
        if(name.equals("fs_send")){
            try{return new Files(e).send(this,raw,args.getString("name"),id);}
            catch(Cloud.Issue ex){throw ex;}
            catch(IOException ex){throw new Cloud.Issue("Проверь путь и имя нового файла без папок.");}
        }
        boolean write=!name.equals("fs_list");
        boolean local=name.equals("fs_list")&&(raw.equals("/")||raw.equals("/work")||raw.startsWith("/work/"));
        projectOnly=false;
        String detail=raw;
        if(name.equals("fs_stage")&&raw.startsWith("/photos/")){
            Photos.Card card=pictures.get(raw.substring("/photos/".length()));
            if(card==null)throw new Cloud.Issue("Запроси список фото заново.");
            detail=AppFacts.clean(card.label)+"\n"+raw;
        }
        try{
            String program=null,dest=null;
            if(name.equals("fs_run")){
                String codePath=new VirtualDisk.Path(args.getString("program")).file();
                VirtualDisk.Path output=new VirtualDisk.Path(args.getString("destination"));
                if(!args.getString("program").startsWith("/work/")||!LocalProgram.isProgram(codePath)||!output.mount.equals("work"))
                    throw new IOException("program");
                dest=output.file();
                if(Workspace.safe(w.root,dest).toFile().exists())throw new Cloud.Issue("Нужен новый выходной файл.");
                program=w.read(codePath);
                if(program.length()>30000)throw new IOException("program");
                detail=codePath+"\n"+raw+"\n→ /work/"+dest+"\n"+program;
                local=true;
                for(String path:raw.split("[|]",-1))if(!new VirtualDisk.Path(path).mount.equals("work"))local=false;
            }
            if(raw.length()>4104)throw new IOException("length");
            if(!local||e.prefs.getInt("policy",1)!=2)
                e.broker.approve("Виртуальная среда • "+name,detail,write,!local||name.equals("fs_run"));
            e.broker.scope();
            projectOnly=local;
            e.record("Инструмент • "+id);
            e.state("Рабочая среда • "+name);
            if(name.equals("fs_list"))return list(raw,VirtualDisk.offset(args.getString("offset")));
            if(name.equals("fs_stage"))return stage(raw,id);
            if(!name.equals("fs_run"))throw new IOException("tool");
            boolean py=args.getString("program").endsWith(".py");
            String runtime=py?"MicroPython":"QuickJS";
            LocalProgram.Result result=Sandbox.execute(e,VirtualDisk.bind(raw,program,this::open,py),py);
            e.broker.scope();
            e.record(runtime+" • exit "+result.code+" • "+result.millis+" мс");
            if(result.code!=0||result.text.isEmpty())throw new Cloud.Issue(runtime+" • exit "+result.code+" • нет готового файла.");
            e.store.begin(e.job.id,id);
            String report=result.save(w,dest);
            if(!result.text.equals(w.read(dest)))throw new Cloud.Issue("Результат не прошёл проверку.");
            return report+"\nПроверено чтением • /work/"+dest;
        }catch(Cloud.Issue ex){throw ex;}
        catch(Transfers.Problem ex){throw new Cloud.Issue(ex.getMessage());}
        catch(SecurityException ex){throw new Cloud.Issue("Проверь действующее разрешение Android.");}
        catch(IOException ex){e.guard();throw new Cloud.Issue("Проверь путь через fs_list, формат UTF-8 и размер данных.");}
    }
}
