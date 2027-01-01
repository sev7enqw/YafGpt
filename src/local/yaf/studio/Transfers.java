package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.security.*;
import java.nio.file.*;
import java.net.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;

final class Transfers {
    static final long MAX=128L<<20;
    interface Progress {void update(long bytes,long expected)throws Exception;}
    interface Redirect {void check(String url)throws Exception;}
    static final class Problem extends IOException {Problem(String reason){super(reason);}}
    static String clean(String name){
        String s=name==null?"":name.replaceAll("[^\\p{L}\\p{N}._ -]","_").trim().replaceFirst("^\\.+","");
        if(s.length()>90)s=s.substring(0,66)+"_"+s.substring(s.length()-22);
        return s.isEmpty()?"file.bin":s;
    }
    static String save(Workspace w,InputStream in,String name,long length,Progress progress)throws Exception{
        if(in==null)throw new Problem("Нет доступа к файлу.");
        if(length>MAX)throw new Problem("Файл больше 128 МиБ.");
        File temp=File.createTempFile("transfer-",".tmp",w.root.getParent().toFile());
        try{
            long size=0;
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            try(OutputStream out=new DigestOutputStream(new FileOutputStream(temp),hash)){
                byte[] buf=new byte[65536];int n;
                while((n=in.read(buf))!=-1){
                    Workspace.check();size+=n;
                    if(size>MAX||temp.getUsableSpace()<16L*1024*1024)throw new Problem("Лимит 128 МиБ или недостаточно места.");
                    out.write(buf,0,n);progress.update(size,length);
                }
            }
            if(size==0||length>=0&&size!=length)throw new Problem("Получен пустой или неполный файл.");
            ExportStore.verify(()->{if(Thread.currentThread().isInterrupted())throw new InterruptedException();},new FileInputStream(temp),hash.digest());
            Workspace.check();
            String path="inbox/"+UUID.randomUUID().toString().substring(0,12)+"/"+clean(name);
            Path target=Workspace.safe(w.root,path);
            java.nio.file.Files.createDirectories(target.getParent());
            java.nio.file.Files.move(temp.toPath(),target);
            return path;
        }finally{temp.delete();}
    }
    static HttpUrl parse(String raw)throws Problem{
        if(raw.length()>4096||raw.matches("(?s).*[\\p{Cntrl}\\\\ ].*"))throw new Problem("Проверь ссылку.");
        HttpUrl u=HttpUrl.parse(raw);
        if(u==null||!u.isHttps()||u.port()!=443||!u.username().isEmpty()||!u.password().isEmpty()||u.fragment()!=null)
            throw new Problem("Нужна прямая HTTPS-ссылка без логина и пароля.");
        return u;
    }
    static boolean external(InetAddress ip){
        if(ip.isAnyLocalAddress()||ip.isSiteLocalAddress()||ip.isLinkLocalAddress()||ip.isLoopbackAddress()||ip.isMulticastAddress())return false;
        byte[] b=ip.getAddress();int a=b[0]&255,c=b[1]&255,d=b[2]&255;
        if(b.length==16)return (a&224)==32&&!(a==32&&(c==2||c==1&&(d<2||d==13&&(b[3]&255)==184)));
        return a>0&&a<224&&!(a==100&&c>=64&&c<128)&&!(a==192&&(c==0||c==88&&d==99))
            &&!(a==198&&(c==18||c==19||c==51&&d==100))&&!(a==203&&c==0&&d==113);
    }
    static final OkHttpClient client=new OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
        .dns(host->{
            List<InetAddress> addresses=Dns.SYSTEM.lookup(host);
            for(InetAddress address:addresses)if(!external(address))throw new UnknownHostException("Private address");
            return addresses;
        }).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(12,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS).callTimeout(3,TimeUnit.MINUTES).build();
    static String download(Workspace w,String raw,Progress progress,Redirect redirect)throws Exception{
        HttpUrl url=parse(raw);
        return fetch(client,w,url,progress,redirect);
    }
    static String fetch(OkHttpClient http,Workspace w,HttpUrl url,Progress progress,Redirect redirect)throws Exception{
        for(int hops=0;hops<=4;hops++){
            Workspace.check();
            Request request=new Request.Builder().url(url).header("Accept-Encoding","identity").header("User-Agent","YafGptStudio/0.16").build();
            try(Response r=http.newCall(request).execute()){
                if(r.isRedirect()){
                    String location=r.header("Location");
                    HttpUrl next=location==null?null:url.resolve(location);
                    if(next==null||hops==4)throw new Problem("Некорректное перенаправление.");
                    next=parse(next.toString());
                    if(!next.host().equals(url.host()))redirect.check(next.toString());
                    url=next;continue;
                }
                if(r.code()!=200||r.body()==null)throw new Problem("Сервер ответил HTTP "+r.code()+". Нужна доступная прямая ссылка.");
                if(r.header("Content-Type","").toLowerCase(Locale.ROOT).contains("html"))throw new Problem("Ссылка ведёт на веб-страницу. Нужна прямая ссылка на файл.");
                List<String> path=url.pathSegments();
                return save(w,r.body().byteStream(),path.get(path.size()-1),r.body().contentLength(),progress);
            }
        }
        throw new Problem("Слишком много перенаправлений.");
    }
}
