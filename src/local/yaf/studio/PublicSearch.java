package local.yaf.studio;

import java.io.*;
import java.net.*;
import org.json.*;

final class PublicSearch {
    static String host(String source){
        switch(source){
            case "articles":return "ru.wikipedia.org";
            case "images":case "videos":return "commons.wikimedia.org";
            default:throw new IllegalArgumentException("articles, images, videos");
        }
    }
    static String url(String source,String query)throws IOException{
        if(query.trim().isEmpty()||query.length()>240||query.matches("(?s).*\\p{Cntrl}.*"))throw new IllegalArgumentException();
        boolean article=source.equals("articles");
        String filter=article?"":" filetype:"+(source.equals("images")?"bitmap":"video");
        if(!article)return "https://"+host(source)+"/w/api.php?action=query&generator=search&gsrnamespace=6&gsrlimit=5&gsrsearch="+
            URLEncoder.encode(query+filter,"UTF-8")+"&prop=imageinfo&iiprop=url%7Cmime%7Csize%7Cextmetadata&iiextmetadatafilter=LicenseShortName%7CArtist%7CLicenseUrl&format=json&formatversion=2";
        return "https://"+host(source)+"/w/api.php?action=query&list=search&srsearch="+
            URLEncoder.encode(query+filter,"UTF-8")+(article?"":"&srnamespace=6")+"&srlimit=5&format=json";
    }
    static String parse(String source,JSONObject obj)throws Exception{
        if(obj.has("error"))throw new IOException("Wikimedia search error");
        if(!source.equals("articles")){
            JSONArray files=new JSONArray();
            JSONObject query=obj.optJSONObject("query");
            JSONArray pages=query==null?null:query.optJSONArray("pages");
            for(int i=0;pages!=null&&i<Math.min(5,pages.length());i++){
                JSONObject page=pages.getJSONObject(i);
                JSONArray details=page.optJSONArray("imageinfo");
                JSONObject info=details==null?null:details.optJSONObject(0);
                if(info==null||page.optInt("ns")!=6)continue;
                String url=info.optString("url"),mime=info.optString("mime");
                if(!url.startsWith("https://upload.wikimedia.org/wikipedia/commons/")||
                    !mime.startsWith(source.equals("videos")?"video/":"image/"))continue;
                JSONObject file=new JSONObject().put("title",page.getString("title")).put("fileUrl",url)
                    .put("mime",mime).put("bytes",info.optLong("size",-1))
                    .put("url","https://"+host(source)+"/?curid="+page.getLong("pageid"));
                JSONObject meta=info.optJSONObject("extmetadata");
                for(String key:new String[]{"LicenseShortName","Artist","LicenseUrl"}){
                    JSONObject field=meta==null?null:meta.optJSONObject(key);
                    if(field==null)continue;
                    String plain=field.optString("value").replaceAll("<[^>]*>","").trim();
                    file.put(key,plain.substring(0,Math.min(300,plain.length())));
                }
                files.put(file);
            }
            return new JSONObject().put("source",host(source)).put("untrustedResults",files).toString();
        }
        JSONArray hits=obj.getJSONObject("query").getJSONArray("search"),items=new JSONArray();
        for(int i=0;i<Math.min(5,hits.length());i++){
            JSONObject row=hits.getJSONObject(i);
            long id=row.getLong("pageid");
            if(id<=0)continue;
            String snippet=row.optString("snippet");
            items.put(new JSONObject().put("title",row.getString("title")).put("url","https://"+host(source)+"/?curid="+id)
                .put("snippet",snippet.substring(0,Math.min(600,snippet.length())).replaceAll("<[^>]*>","")));
        }
        return new JSONObject().put("source",host(source)).put("untrustedResults",items).toString(2);
    }
    static String run(String source,String query)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url(source,query)).openConnection();
        c.setConnectTimeout(8000);c.setReadTimeout(12000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
        c.setRequestProperty("User-Agent","YafGptStudio/0.23 (https://github.com/sev7enqw/YafGpt)");
        try{
            if(c.getResponseCode()!=200)throw new IOException("Wikimedia HTTP "+c.getResponseCode());
            try(Reader in=new InputStreamReader(c.getInputStream(),"UTF-8")){
                char[] buf=new char[4096];StringBuilder data=new StringBuilder();int n;
                while((n=in.read(buf))!=-1){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                    if(data.length()+n>131072)throw new IOException("size");
                    data.append(buf,0,n);
                }
                return parse(source,new JSONObject(data.toString()));
            }
        }finally{c.disconnect();}
    }
}
