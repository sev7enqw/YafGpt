package local.yaf.studio;

import java.io.*;
import java.util.concurrent.TimeUnit;
import org.json.*;

final class ResponsesStream {
    static final int EVENT_LIMIT=2000000;
    static final int STREAM_LIMIT=16000000;
    static final class InterruptedStream extends EOFException {}
    static boolean available(JSONObject catalog,String requested)throws Exception{
        JSONArray models=catalog.getJSONArray(catalog.has("data")?"data":"models");
        for(int i=0;i<models.length();i++){
            JSONObject row=models.getJSONObject(i);
            if(row.has("visibility")&&!"list".equals(row.optString("visibility")))continue;
            if(requested.equals(row.optString("id"))||requested.equals(row.optString("slug")))return true;
        }
        return false;
    }
    static JSONArray read(Reader source,String model)throws Exception{
        long start=System.nanoTime();
        StringBuilder line=new StringBuilder(),event=new StringBuilder();
        char[] chunk=new char[8192];
        int total=0,n;
        boolean cr=false;
        while((n=source.read(chunk))!=-1){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            if(System.nanoTime()-start>TimeUnit.MINUTES.toNanos(10))throw new java.net.SocketTimeoutException();
            total+=n;
            if(total>STREAM_LIMIT)throw new AgentOrchestrator.Failure("Слишком длинный поток модели.");
            for(int i=0;i<n;i++){
                char c=chunk[i];
                if(cr&&c=='\n'){cr=false;continue;}
                cr=c=='\r';
                if(!cr&&c!='\n'){
                    if(line.length()+event.length()>=EVENT_LIMIT)throw new AgentOrchestrator.Failure("Слишком большой ответ.");
                    line.append(c);continue;
                }
                if(line.length()==0&&event.length()>0){
                    JSONArray result=dispatch(event.toString(),model);
                    if(result!=null)return result;
                    event.setLength(0);
                }else if(line.indexOf("data:")==0){
                    if(event.length()!=0)event.append('\n');
                    event.append(line,5,line.length());
                }
                line.setLength(0);
            }
        }
        throw new InterruptedStream();
    }
    static JSONArray dispatch(String event,String model)throws Exception{
        if("[DONE]".equals(event.trim()))throw new InterruptedStream();
        JSONObject row=new JSONObject(event);
        String type=row.optString("type");
        if("response.completed".equals(type)){
            JSONObject result=row.getJSONObject("response");
            String actual=result.getString("model");
            if(!actual.equals(model)&&!(actual.startsWith(model)&&actual.substring(model.length()).matches("-20[0-9]{2}-[0-9]{2}-[0-9]{2}")))
                throw new AgentOrchestrator.Failure("Ответ от другой модели. Выполнение остановлено.");
            if(!"completed".equals(result.getString("status")))throw new InterruptedStream();
            return result.getJSONArray("output");
        }
        if(type.matches("response.failed|error|response.incomplete")){
            JSONObject source=row.optJSONObject("response");
            if(source==null)source=row;
            JSONObject error=source.optJSONObject("error");
            String code=(error==null?source:error).optString("code");
            if(code.matches("rate_limit_exceeded|insufficient_quota"))
                throw new AgentOrchestrator.Failure("Лимит модели • "+code);
            throw new AgentOrchestrator.Failure("Запрос ИИ • "+type);
        }
        return null;
    }
}
