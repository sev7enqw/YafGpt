package local.yaf.studio;

import android.net.Uri;
import android.provider.MediaStore;
import android.os.Environment;
import java.io.*;
import java.util.*;

final class Inbox {
    static File file(Workspace w,String name)throws Exception{
        File f=Workspace.safe(w.root,name).toFile();
        if(!f.isFile())throw new Cloud.Issue("Файл проекта не найден.");
        return f;
    }
    static String mime(File f){
        if(f.getName().toLowerCase(Locale.ROOT).endsWith(".apk"))return "application/vnd.android.package-archive";
        String type=java.net.URLConnection.guessContentTypeFromName(f.getName().toLowerCase(Locale.ROOT));
        return type==null?"application/octet-stream":type;
    }
    static String download(Engine e,Workspace w,String link)throws Exception{
        return download(e,w,link,false);
    }
    static String download(Engine e,Workspace w,String link,boolean observed)throws Exception{
        return download(e,w,link,observed,false);
    }
    static String download(Engine e,Workspace w,String link,boolean observed,boolean redirects)throws Exception{
        int mode=e.prefs.getInt("policy",1);
        if(e.remote||mode==0)throw new Cloud.Issue("Загрузка доступна локально в режиме записи.");
        try{
            Transfers.parse(link);
            e.broker.scope();
            boolean direct=observed||e.job.request.equals("/download "+link);
            if(!direct||mode!=2)e.broker.approve("Скачать в проект и Загрузки?",link,true,!direct);
            e.record("Инструмент • download • "+UUID.randomUUID());
            e.state("Подключаюсь к серверу");
            e.store.begin(e.job.id,"download");
            long[] last={0};
            String path=Transfers.fetch(e.webClient(),w,Transfers.parse(link),(n,total)->{
                e.guard();
                long now=android.os.SystemClock.elapsedRealtime();
                if(now-last[0]>=700||n==total){
                    last[0]=now;
                    e.state("Скачано • "+n/1024+" КиБ"+(total>0?" из "+total/1024:""));
                }
            },url->{e.broker.scope();if(!redirects||e.prefs.getInt("policy",1)!=2||!e.prefs.getBoolean("allow/publicWeb",false))e.broker.approve("Перейти на другой сайт?",url,true,true);else e.record("Переход • "+Transfers.parse(url).host());});
            File f=file(w,path);
            String result="Скачано и проверено • "+path+" • "+f.length()+" Б"+
                "\nПуть для следующих шагов • "+path+" • "+mime(f)+" • "+String.join(", ",Delivery.options(mime(f)));
            e.record(result);
            e.guard();
            try{
                java.security.MessageDigest hash=java.security.MessageDigest.getInstance("SHA-256");
                try(InputStream in=new FileInputStream(f)){
                    byte[] buf=new byte[65536];int n;
                    while((n=in.read(buf))!=-1){e.guard();hash.update(buf,0,n);}
                }
                String folder=Environment.DIRECTORY_DOWNLOADS+"/YafGpt";
                Uri uri=Artifacts.publishCopy(e,e.getContentResolver(),MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    folder,f.getName(),mime(f),f,hash.digest());
                Artifacts.remember(e,uri,mime(f));
                e.prefs.edit().putString("download/"+e.job.id,uri.toString()).putString("downloadType/"+e.job.id,mime(f)).apply();
                return result+"\nКопия • "+folder;
            }catch(InterruptedException ex){throw ex;}
            catch(Exception ex){return result+"\nКопия в Загрузках не подтверждена. Файл в проекте.";}
        }catch(Transfers.Problem ex){throw new Cloud.Issue(ex.getMessage());}
        catch(Cloud.Issue ex){throw ex;}
        catch(IOException ex){e.guard();throw new Cloud.Issue("Файл не получен. Проверь доступность сервера и ссылку • "+ex.getClass().getSimpleName());}
    }
    static String export(Engine e,Workspace w,String path)throws Exception{
        File f=file(w,path);
        if(f.length()==0||f.length()>Transfers.MAX)throw new Cloud.Issue("Нужен непустой файл до 128 МиБ.");
        java.security.MessageDigest hash=java.security.MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(f)){
            byte[] buf=new byte[65536];int n;
            while((n=in.read(buf))!=-1){e.guard();hash.update(buf,0,n);}
        }
        e.broker.scope();
        Uri uri=Artifacts.publishCopy(e,e.getContentResolver(),MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            Environment.DIRECTORY_DOWNLOADS+"/YafGpt",Transfers.clean(f.getName()),mime(f),f,hash.digest());
        Artifacts.remember(e,uri,mime(f));
        return "Сохранено и проверено • Download/YafGpt • "+path+" • "+f.length()+" Б";
    }
    static String routes(Engine e,Workspace w,String raw)throws Exception{
        String[] paths=raw.split("[|]",-1);
        if(paths.length>12)throw new Cloud.Issue("Максимум 12 файлов.");
        org.json.JSONArray rows=new org.json.JSONArray();
        for(String path:paths){
            e.guard();
            File f=file(w,path);
            String type=mime(f);
            if(type.equals("application/octet-stream")){
                try(InputStream in=new BufferedInputStream(new FileInputStream(f))){
                    String detected=java.net.URLConnection.guessContentTypeFromStream(in);
                    if(detected!=null)type=detected;
                }
            }
            org.json.JSONArray local=new org.json.JSONArray();
            for(String op:Delivery.options(type)){
                if(e.prefs.getInt("policy",1)!=0||!ToolRegistry.mutates(op))local.put(op);
            }
            rows.put(new org.json.JSONObject().put("path",path).put("bytes",f.length()).put("mimeHint",type)
                .put("localCandidates",local).put("discoverUI","handlers("+type+")"));
        }
        return new org.json.JSONObject().put("files",rows).put("status","Candidates only. Validate inputs before use. UI handlers do not imply background control.").toString();
    }
    static String local(Engine e,Workspace w,String tool,String path,String second,String third)throws Exception{
        if(tool.equals("movie")){
            String[] paths=path.split("[|]",-1);
            Delivery.movieSeconds(paths.length);
            List<Uri> uris=new ArrayList<>();
            for(String p:paths)uris.add(Uri.fromFile(file(w,p.trim())));
            e.foreground(true);
            return Movie.render(e,uris,second,third);
        }
        if(tool.equals("file_info")&&path.contains("|")){
            String[] names=path.split("[|]",-1);
            if(names.length>8)throw new IllegalArgumentException();
            StringBuilder result=new StringBuilder();
            for(String p:names){
                File part=file(w,p);
                result.append(p).append(" • ").append(part.length()).append(" Б • ").append(mime(part)).append("\n");
            }
            return result.toString();
        }
        File f=file(w,path);
        if(tool.equals("archive_info"))return ArchiveInfo.inspect(f).toString(2);
        if(tool.equals("unpack")){
            try(InputStream in=new FileInputStream(f)){w.unpack(in,second);}
            return "Извлечено в "+second;
        }
        return path+" • "+f.length()+" Б • "+mime(f);
    }
}
