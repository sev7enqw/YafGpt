package local.yaf.studio;
import java.io.*;
import java.util.*;
import java.net.*;
import okhttp3.*;

public class WebChecks {
    static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        WebSession web=new WebSession(Transfers.client);
        HttpUrl url=Transfers.parse("https://example.org/docs/index.html");
        String html="<title>Documentation</title><script>hidden</script><p>sample</p><a href='../file.pdf#here'>Manual</a><a href='../file.pdf'>Duplicate</a><a href='other.pdf'>Second</a><a href='javascript:alert(1)'>Bad</a><a href='file:///test'>bad</a><a href='http://elsewhere.org'>bad</a>";
        WebSession.Page page=web.parse(url,html.getBytes("UTF-8"),false,false);
        check(page.links.size()==2&&!page.text.contains("hidden")&&page.report("manual").contains("file.pdf"));
        check(page.unique("manual").url.toString().equals("https://example.org/file.pdf"));
        check(web.lookup(page.key+"-1")==page.unique("Manual"));
        check(web.observed(page.unique("Manual").url));
        check(!web.observed(Transfers.parse("https://example.org/file.pdf?secret=1")));
        try{page.unique(".pdf");throw new AssertionError();}catch(Transfers.Problem wanted){}
        try{web.lookup(page.key+"-10");throw new AssertionError();}catch(Transfers.Problem wanted){}
        try{new WebSession(Transfers.client).lookup(page.key+"-1");throw new AssertionError();}catch(Transfers.Problem wanted){}
        check(WebSession.link(WebSession.searchUrl("hello"),"//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org%2Fabc",true).encodedPath().equals("/abc"));
        System.out.println("PASS HTML parsing, relative URLs, deduplication, ambiguous files, forged links, task isolation");
        check(WebSession.publicQuery("Скачай пару видео с горы Эльбрус","Эльбрус video mp4"));
        check(!WebSession.publicQuery("Скачай текст Эльбрус","Эльбрус privateFile"));
        check(!WebSession.publicQuery("мой пароль abc001","abc001"));
        check(!WebSession.publicQuery("Покажи видео горы","горы https://bad.test"));
        String media="<img src='/picture'><video><source src='https://cdn.example.org/1.mp4'></video><p>"+"a".repeat(6100)+"tail</p>";
        WebSession.Page gallery=web.parse(url,media.getBytes("UTF-8"),false,false);
        check(gallery.assets("image").contains("/picture")&&!gallery.assets("image").contains("1.mp4"));
        check(gallery.assets("video").contains("cdn.example.org/1.mp4")&&gallery.slice("6000").contains("tail"));
        try{gallery.slice("-1");throw new AssertionError();}catch(Transfers.Problem wanted){}
        System.out.println("PASS request vocabulary, private data excluded, media discovery and text pagination");
        if(args.length<2)return;
        OkHttpClient client=Transfers.client;
        String proxy=System.getenv("HTTPS_PROXY");
        if(proxy!=null&&!proxy.isEmpty()){
            URI u=new URI(proxy);
            client=client.newBuilder().proxy(new Proxy(Proxy.Type.HTTP,new InetSocketAddress(u.getHost(),u.getPort()))).build();
        }
        web=new WebSession(client);
        Transfers.Redirect deny=u->{throw new IOException("unexpected host change");};
        WebSession.Link pdf;
        if(args[1].equals("search")||args[1].equals("discover")){
            WebSession.Page results=web.open(WebSession.searchUrl("rfc 9110 http semantics"),true,deny);
            System.out.println("PASS live search, results="+results.links.size());
            if(args[1].equals("search"))return;
            String assets=results.assets("document");
            String id=java.util.Arrays.stream(assets.split("\n")).filter(line->line.contains(".pdf")).findFirst().orElseThrow().split(" ")[0];
            pdf=web.lookup(id);
            System.out.println("Found from search "+pdf.url);
        }else{
        WebSession.Page index=web.open(Transfers.parse("https://www.rfc-editor.org/info/rfc9110"),false,deny);
        pdf=index.unique("rfc9110.pdf");
        check(pdf.url.host().equals(index.url.host()));
        }
        Workspace w=new Workspace(new File(args[0]),"Web");
        String saved=Transfers.fetch(client,w,pdf.url,(n,t)->{},deny);
        File f=Workspace.safe(w.root,saved).toFile();
        try(DataInputStream in=new DataInputStream(new FileInputStream(f))){
            byte[] header=new byte[5];in.readFully(header);check(new String(header,"US-ASCII").equals("%PDF-"));
        }
        System.out.println("PASS live page  -> "+pdf.url+" -> verified PDF "+f.length()+" bytes");
    }
}
