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
        return "https://"+host(source)+"/w/api.php?action=query&list=search&srsearch="+
            URLEncoder.encode(query+filter,"UTF-8")+(article?"":"&srnamespace=6")+"&srlimit=5&format=json";
    }
    static String parse(String source,JSONObject obj)throws Exception{
        if(obj.has("error"))throw new IOException("Wikimedia search error");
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
        c.setRequestProperty("User-Agent","YafGptStudio/0.14 (https://github.com/sev7enqw/YafGpt)");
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
