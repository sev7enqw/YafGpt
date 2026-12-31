package local.yaf.studio;

import java.io.*;
import org.json.*;

public class StreamChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static JSONArray read(String s)throws Exception{
        return ResponsesStream.read(new StringReader(s),"selected");
    }
    static void error(String s,String message)throws Exception{
        try{read(s);throw new AssertionError();}
        catch(AgentOrchestrator.Failure ex){check(ex.getMessage().contains(message));}
    }
    static void pause(String s)throws Exception{
        try{read(s);throw new AssertionError();}
        catch(ResponsesStream.InterruptedStream expected){}
    }
    public static void main(String[] args)throws Exception{
        String done=": comment\r\nevent: response.completed\r\ndata: {\"type\":\"response.completed\",\r\ndata: \"response\":{\"status\":\"completed\",\"model\":\"selected\",\"output\":[1]}}\r\n\r\n";
        check(read(done).getInt(0)==1);
        check(read(done.replace("selected","selected-2026-03-01")).length()==1);
        error(done.replace("selected","selected-20-other"),"другой модели");
        error(done.replace("selected","other"),"другой модели");
        pause(done.trim());
        pause("data: [DONE]\n\n");
        pause("data: {\"type\":\"response.output_item.done\"}\n\n");
        error("data: {\"type\":\"response.failed\",\"response\":{\"error\":{\"code\":\"rate_limit_exceeded\"}}}\n\n","Лимит модели");
        error("data: {\"type\":\"response.incomplete\"}\n\n","response.incomplete");
        error("data: "+"x".repeat(2000001),"большой ответ");
        JSONObject catalog=new JSONObject("{\"data\":[{\"id\":\"selected\"},{\"id\":\"hidden\",\"visibility\":\"hide\"}]}");
        check(ResponsesStream.available(catalog,"selected"));
        check(!ResponsesStream.available(catalog,"other"));
        check(!ResponsesStream.available(catalog,"hidden"));
        check(ResponsesStream.available(new JSONObject("{\"models\":[{\"slug\":\"selected\",\"visibility\":\"list\"}]}"),"selected"));
        System.out.println("PASS Responses stream and catalog: 14 checks on synthetic events");
    }
}
