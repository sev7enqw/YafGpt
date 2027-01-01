package local.yaf.studio;

import java.io.*;
import java.util.*;
import okhttp3.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.jsoup.select.Elements;

/** Bounded, read-only HTML client. No JavaScript, form submission, browser cookies or Android UI. */
final class WebSession {
    static final int CAP=1024*1024, MAX_LINKS=250;
    static final String SEARCH="html.duckduckgo.com";
    final OkHttpClient client;
    final LinkedHashMap<String,Page> pages=new LinkedHashMap<>();
    int requests;
    WebSession(OkHttpClient client){this.client=client;}
    // Only words in the goal and public search modifiers may leave without a new grant.
    static boolean publicQuery(String goal,String query){
        String lower=goal.toLowerCase(Locale.ROOT);
        if(lower.matches("(?s).*(парол|секрет|токен|ключ доступа|password|token|bearer|api.key|@|https?://).*"))return false;
        if(!query.matches("[\\p{L}\\p{N} -]{2,120}"))return false;
        Set<String> words=new HashSet<>(Arrays.asList(lower.split("[^\\p{L}\\p{N}]+")));
        boolean topic=false;
        for(String word:query.toLowerCase(Locale.ROOT).split("[ -]+")){
            if(word.length()>30||word.matches(".*[0-9]{6,}.*"))return false;
            if(words.contains(word)){if(word.length()>=2)topic=true;continue;}
            if(!word.matches("official|site|download|file|free|public|domain|creative|commons|license|pdf|txt|jpg|png|mp4|video|image|photo|photos|images|footage|hd|stock|intro|preface|text|source|documentation|wiki|фото|видео|текст|источник|официальный|сайт|скачать|предисловие|бесплатно|лицензия|документация"))return false;
        }
        return topic;
    }
    static String shortText(String s,int limit){
        String plain=s.replaceAll("[\\p{Cntrl}\\p{Cf}]"," ").trim();
        return plain.length()<=limit?plain:plain.substring(0,limit)+"…";
    }
    static final class Link {
        final HttpUrl url;
        final String label,kind;
        Link(HttpUrl url,String label,String kind){this.kind=kind;this.url=url;this.label=shortText(label,100);}
        boolean matches(String q){
            return (label+" "+url.encodedPath()).toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT));
        }
    }
    static final class Page {
        final String key=UUID.randomUUID().toString().substring(0,8);
        final HttpUrl url;
        final boolean partial;
        final String title,text;
        final Map<String,Link> links=new LinkedHashMap<>();
        Page(HttpUrl url,boolean partial,String title,String text){
            this.url=url;this.partial=partial;this.title=shortText(title,200);
            this.text=shortText(text,100000);
        }
        String report(String query)throws IOException{
            if(query.length()>160)throw new Transfers.Problem("Слишком длинный фильтр.");
            StringBuilder result=new StringBuilder(title+"\n"+url+"\nСтраница "+key+(partial?" • прочитана часть":"")+"\n");
            int match=query.isEmpty()?0:text.toLowerCase(Locale.ROOT).indexOf(query.toLowerCase(Locale.ROOT));
            if(match>=0){
                int first=Math.max(0,match-350);
                result.append(text,first,Math.min(text.length(),first+2500)).append("\n");
            }
            int count=0;
            for(Map.Entry<String,Link> item:links.entrySet()){
                Link l=item.getValue();if(!l.matches(query))continue;
                if(++count>40||result.length()>9400){result.append("\nУточни фильтр для остальных ссылок.");break;}
                result.append("\n").append(item.getKey()).append("  ").append(l.label).append("  ").append(l.url);
            }
            if(count==0)result.append("\nПодходящих HTTPS-ссылок нет.");
            return result.toString();
        }
        String slice(String offset)throws IOException{
            if(!offset.matches("[0-9]{1,6}"))throw new Transfers.Problem("Укажи смещение от 0.");
            int start=Integer.parseInt(offset);
            if(start>=text.length())throw new Transfers.Problem("Текст закончился.");
            int end=Math.min(text.length(),start+6000);
            return url+"\n"+start+"–"+end+" / "+text.length()+(partial?" • доступна часть":"")+"\n"+text.substring(start,end);
        }
        String assets(String kind)throws IOException{
            if(!kind.matches("image|video|audio|document|all"))throw new Transfers.Problem("image, video, audio, document, all");
            StringBuilder out=new StringBuilder("Страница "+key+"\n");
            for(Map.Entry<String,Link> item:links.entrySet()){
                Link l=item.getValue();
                String path=l.url.encodedPath().toLowerCase(Locale.ROOT);
                String type=path.matches(".*\\.(png|jpe?g|gif|webp|avif)")?"image":
                    path.matches(".*\\.(mp4|mov|webm|m4v|ogv)")?"video":
                    path.matches(".*\\.(mp3|wav|ogg|m4a)")?"audio":
                    path.matches(".*\\.(pdf|txt|epub|docx|csv|zip)")?"document":l.kind;
                if(type.isEmpty()||!kind.equals("all")&&!kind.equals(type))continue;
                out.append(item.getKey()).append("  ").append(type).append("  ").append(l.label).append("  ").append(l.url).append("\n");
                if(out.length()>9500){out.append("Показана часть. Уточни через web_find.");break;}
            }
            return out.toString();
        }
        Link unique(String query)throws IOException{
            if(query.trim().isEmpty()||query.length()>160)throw new Transfers.Problem("Укажи название файла или расширение.");
            Link found=null;
            for(Link l:links.values())if(l.matches(query)){
                if(found!=null)throw new Transfers.Problem("Есть несколько совпадений. Уточни имя файла.\n"+report(query));
                found=l;
            }
            if(found==null)throw new Transfers.Problem("Не нашёл ссылку на файл.\n"+report(query));
            return found;
        }
    }
    static HttpUrl searchUrl(String q)throws IOException{
        if(q.trim().isEmpty()||q.length()>240||q.matches("(?s).*\\p{Cntrl}.*"))throw new Transfers.Problem("Запрос поиска • 1–240 символов.");
        return new HttpUrl.Builder().scheme("https").host(SEARCH).addPathSegment("html").addPathSegment("").addQueryParameter("q",q).build();
    }
    static HttpUrl link(HttpUrl base,String ref,boolean search)throws IOException{
        if(ref.isEmpty()||ref.startsWith("#"))return null;
        HttpUrl url=base.resolve(ref);
        if(url==null)return null;
        if(search&&(url.host().equals("duckduckgo.com")||url.host().equals(SEARCH))){
            String to=url.queryParameter("uddg");
            if(to==null)return null;
            url=HttpUrl.parse(to);
            if(url==null)return null;
        }
        url=url.newBuilder().fragment(null).build();
        if(url.equals(base)||url.toString().length()>900)return null;
        return Transfers.parse(url.toString());
    }
    Page parse(HttpUrl url,byte[] data,boolean truncated,boolean search)throws Exception{
        Document doc=Jsoup.parse(new ByteArrayInputStream(data),null,url.toString());
        doc.select("script,style,noscript,svg,iframe,form input,template,[hidden]").remove();
        String text=doc.body().text();
        Page page=new Page(url,truncated||text.length()>100000,doc.title(),text);
        Elements targets=doc.select(search?"a.result__a[href]":"a[href],video[src],audio[src],source[src],img[src]");
        Set<HttpUrl> seen=new HashSet<>();
        for(Element a:targets){
            Workspace.check();
            if(page.links.size()>=MAX_LINKS)break;
            if(a.hasAttr("href")&&a.attr("href").length()>2400)continue;
            HttpUrl next;
            try{next=link(url,a.attr(a.hasAttr("href")?"href":"src").trim(),search);}
            catch(Transfers.Problem invalid){continue;}
            if(next==null||!seen.add(next))continue;
            String label=a.text();
            if(label.isEmpty())label=a.hasAttr("alt")?a.attr("alt"):a.tagName();
            page.links.put(page.key+"-"+(page.links.size()+1),new Link(next,label,a.tagName().equals("img")?"image":a.tagName().matches("video|audio")?a.tagName():a.tagName().equals("source")&&a.parent()!=null&&a.parent().tagName().matches("video|audio")?a.parent().tagName():""));
        }
        if(search&&page.links.isEmpty())throw new Transfers.Problem("Поиск не вернул доступных ссылок. Возможны ограничения поисковика.");
        if(pages.size()>=4)pages.remove(pages.keySet().iterator().next());
        pages.put(page.key,page);
        return page;
    }
    Page open(HttpUrl url,boolean search,Transfers.Redirect authorize)throws Exception{
        if(++requests>20)throw new Transfers.Problem("Лимит чтения страниц для задачи.");
        for(int hops=0;hops<=4;hops++){
            Workspace.check();
            Request req=new Request.Builder().url(url).header("User-Agent","YafGptStudio/0.16.1").header("Accept","text/html,application/xhtml+xml,text/plain").build();
            try(Response r=client.newCall(req).execute()){
                if(r.isRedirect()){
                    String raw=r.header("Location");
                    HttpUrl next=raw==null?null:url.resolve(raw);
                    if(next==null||hops==4)throw new Transfers.Problem("Некорректное перенаправление.");
                    next=Transfers.parse(next.toString());
                    if(!url.host().equals(next.host()))authorize.check(next.toString());
                    url=next;continue;
                }
                if(r.code()!=200||r.body()==null)throw new Transfers.Problem("Сайт ответил HTTP "+r.code());
                String mime=r.header("Content-Type","").split(";",2)[0].trim().toLowerCase(Locale.ROOT);
                if(!mime.matches("text/(html|plain)|application/xhtml[+]xml"))throw new Transfers.Problem("Этот адрес возвращает файл. Используй download для скачивания.");
                InputStream in=r.body().byteStream();
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                int n;byte[] buf=new byte[16384];
                while(data.size()<CAP&&(n=in.read(buf,0,Math.min(buf.length,CAP-data.size())))!=-1){
                    Workspace.check();data.write(buf,0,n);
                }
                return parse(url,data.toByteArray(),data.size()==CAP,search);
            }
        }
        throw new Transfers.Problem("Лимит перенаправлений.");
    }
    boolean observed(HttpUrl url){
        for(Page page:pages.values())
            for(Link link:page.links.values())if(link.url.equals(url))return true;
        return false;
    }
    Page page(String id)throws Transfers.Problem{
        Page page=pages.get(id);
        if(page==null)throw new Transfers.Problem("Страница устарела. Снова открой URL.");
        return page;
    }
    Page source(String id)throws Transfers.Problem{return page(id.split("-",2)[0]);}
    Link lookup(String id)throws Transfers.Problem{
        Link link=source(id).links.get(id);
        if(link==null)throw new Transfers.Problem("Ссылка отсутствует в прочитанной странице.");
        return link;
    }
}
