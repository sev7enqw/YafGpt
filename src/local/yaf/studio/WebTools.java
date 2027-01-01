package local.yaf.studio;

import java.io.*;
import java.util.*;
import okhttp3.HttpUrl;

final class WebTools {
    final Engine e;
    final Workspace w;
    final WebSession web;
    WebTools(Engine e,Workspace w){
        this.e=e;this.w=w;web=new WebSession(e.webClient());
    }
    boolean auto(){return e.prefs.getInt("policy",1)==2&&!e.remote;}
    boolean explore(){
        return auto()&&e.prefs.getBoolean("allow/publicWeb",false)&&e.prefs.getBoolean("allow/projectContext",false);
    }
    void redirect(String url)throws Exception{
        e.broker.scope();
        if(!explore())approve(url);
        else e.record("Переход • "+Transfers.parse(url).host());
    }
    boolean requested(String value){
        for(String word:e.job.request.split("\\s+"))if(word.equals(value))return true;
        return false;
    }
    void approve(String url)throws Exception{
        e.broker.approve("Прочитать страницу в фоне?",url,false,true);
    }
    WebSession.Page load(HttpUrl url,boolean search,boolean approved)throws Exception{
        if(!approved)approve(url.toString());
        e.broker.scope();
        e.state((search?"Поиск":"Читаю")+" · "+url.host());
        WebSession.Page page=web.open(url,search,this::redirect);
        e.guard();
        WebPanel.remember(e,page);
        e.record("Страница • "+page.url.host()+" • ссылок "+page.links.size());
        return page;
    }
    String invoke(String name,String arg,String value)throws Exception{
        if(e.remote||!e.job.work.isEmpty())throw new Cloud.Issue("Веб доступен только на телефоне в обычном проекте.");
        e.broker.scope();
        if(ToolRegistry.mutates(name)&&e.prefs.getInt("policy",1)==0)throw new Cloud.Issue("Только чтение.");
        String id=UUID.randomUUID().toString();
        e.record("Инструмент • "+name+" • "+id);
        try{
            switch(name){
                case "web_search":{
                    HttpUrl url=WebSession.searchUrl(arg);
                    boolean explicit=e.job.request.equals("/web_search "+arg)||e.job.request.equalsIgnoreCase("найди в интернете "+arg);
                    if(!(auto()&&explicit||explore()&&WebSession.publicQuery(e.job.request,arg)))e.broker.approve("Искать через DuckDuckGo?",arg,false,true);
                    return load(url,true,true).report("");
                }
                case "web_read":case "web_get":{
                    HttpUrl url=Transfers.parse(arg);
                    WebSession.Page page=load(url,false,auto()&&requested(arg)||explore()&&web.observed(url));
                    if(name.equals("web_read"))return page.report("");
                    WebSession.Link link=page.unique(value);
                    boolean exact=e.job.request.equals("/web_get "+arg+"\n"+value);
                    return saveFile(page,link,exact);
                }
                case "web_assets":return web.page(arg).assets(value);
                case "web_slice":return web.page(arg).slice(value);
                case "web_find":return web.page(arg).report(value);
                case "web_follow":{
                    WebSession.Link link=web.lookup(arg);
                    return load(link.url,false,explore()||auto()&&web.source(arg).url.host().equals(link.url.host())).report("");
                }
                case "web_download":return saveFile(web.source(arg),web.lookup(arg),false);
                case "web_save":{
                    WebSession.Page page=web.page(arg);
                    if(!value.endsWith(".txt")||Workspace.safe(w.root,value).toFile().exists())
                        throw new Cloud.Issue("Нужен новый путь .txt внутри проекта.");
                    e.broker.approve("Сохранить текст страницы?",page.url.host()+" → "+value,true,false);
                    e.store.begin(e.job.id,name+" "+id);
                    String text=page.title+"\n"+page.url+"\n\n"+page.text;
                    int end=text.length();
                    while(text.substring(0,end).getBytes(java.nio.charset.StandardCharsets.UTF_8).length>Workspace.TEXT)
                        end=end*9/10;
                    return w.write(value,text.substring(0,end))+(page.partial||end<text.length()?" • сохранён фрагмент":"");
                }
                default:throw new IllegalArgumentException();
            }
        }catch(Cloud.Issue ex){throw ex;}
        catch(Transfers.Problem ex){throw new Cloud.Issue(ex.getMessage());}
        catch(IOException ex){e.guard();throw new Cloud.Issue("Не удалось прочитать страницу • "+ex.getClass().getSimpleName());}
    }
    String saveFile(WebSession.Page page,WebSession.Link link,boolean explicit)throws Exception{
        boolean intent=explicit||e.job.request.toLowerCase(Locale.ROOT).matches("(?s).*\\b(скачай|загрузи|скачать|download)\\b.*");
        boolean trusted=intent&&(explore()||page.url.host().equals(link.url.host())&&auto());
        e.record("Выбрана ссылка • "+link.label+" • "+link.url.host());
        return Inbox.download(e,w,link.url.toString(),trusted,trusted&&explore());
    }
}
