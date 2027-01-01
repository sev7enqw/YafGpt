package local.yaf.studio;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import okhttp3.*;

public class TransfersChecks {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        Workspace w=new Workspace(new File(args[0]),"Studio");
        for(String ip:new String[]{"127.0.0.1","0.0.0.0","10.0.0.1","172.16.0.1","192.168.10.3","169.254.169.254","::1","fc00::1","100.64.0.1","::ffff:127.0.0.1"})
            check(!Transfers.external(InetAddress.getByName(ip)));
        for(String url:new String[]{"http://example.org","https://user:pass@example.org","https://example.org:8080","file:///tmp/a"}){
            try{Transfers.parse(url);throw new AssertionError();}catch(Transfers.Problem wanted){}
        }
        check(Navigation.directDownload("скачай https://example.org/a.pdf").equals("/download https://example.org/a.pdf"));
        check(Navigation.directDownload("скачай https://example.org/a и обработай").isEmpty());
        byte[] text="Привет".getBytes("UTF-8");
        Transfers.Progress noop=(n,len)->{};
        String path=Transfers.save(w,new ByteArrayInputStream(text),"../a.txt",text.length,noop);
        check(path.startsWith("inbox/")&&!path.contains("..")&&w.read(path).equals("Привет"));
        check(!path.equals(Transfers.save(w,new ByteArrayInputStream(text),"../a.txt",-1,noop)));
        for(long bad:new long[]{0,text.length+1,Transfers.MAX+1}){
            try{Transfers.save(w,new ByteArrayInputStream(text),"b",bad,noop);throw new AssertionError();}catch(Transfers.Problem wanted){}
        }
        try{Transfers.save(w,new ByteArrayInputStream(text),"cancel",-1,(n,l)->{throw new InterruptedException();});throw new AssertionError();}
        catch(InterruptedException expected){}
        check(w.files().size()==2);
        OkHttpClient fake=Transfers.client.newBuilder().addInterceptor(chain->{
            String segment=chain.request().url().encodedPath();
            Response.Builder b=new Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                .body(ResponseBody.create(text,null)).message("test");
            if(segment.equals("/move"))return b.code(302).header("Location","https://example.com/doc.txt").build();
            if(segment.equals("/page"))return b.code(200).header("Content-Type","text/html").build();
            return b.code(segment.equals("/missing")?404:200).build();
        }).build();
        for(String p:new String[]{"page","missing"}){
            try{Transfers.fetch(fake,w,Transfers.parse("https://example.org/"+p),noop,u->{});throw new AssertionError();}catch(Transfers.Problem wanted){}
        }
        List<String> moved=new ArrayList<>();
        String name=Transfers.fetch(fake,w,Transfers.parse("https://example.org/move"),noop,moved::add);
        check(w.read(name).equals("Привет")&&moved.size()==1);
        System.out.println("PASS inbox UTF-8, duplicate names, quotas, cancellation, private addresses, redirects, HTML and 404");
        if(args.length>1){
            OkHttpClient client=Transfers.client;
            String proxy=System.getenv("HTTPS_PROXY");
            if(proxy!=null&&!proxy.isEmpty()){
                URI u=new URI(proxy);
                client=client.newBuilder().proxy(new Proxy(Proxy.Type.HTTP,new InetSocketAddress(u.getHost(),u.getPort()))).build();
            }
            String download=Transfers.fetch(client,w,Transfers.parse(args[1]),noop,u->{throw new IOException("unexpected host");});
            byte[] data=java.nio.file.Files.readAllBytes(Workspace.safe(w.root,download));
            check(data.length>100&&new String(data,0,5,"US-ASCII").equals("%PDF-"));
            System.out.println("PASS public PDF • "+data.length+" bytes • "+download);
        }
    }
}
