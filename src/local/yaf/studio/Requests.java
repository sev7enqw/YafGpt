package local.yaf.studio;
import org.json.*;

final class Requests {
    static String stage(String url){
        return url.startsWith(Cloud.AUTH)?"Авторизация":url.startsWith(Cloud.API)?"OpenAI":"Telegram";
    }
    static String problem(JSONObject obj){
        JSONObject error=obj.optJSONObject("error");
        String code=error==null?"":error.optString("code");
        return code.matches("invalid_request_error|insufficient_quota|rate_limit_exceeded|model_not_found")?" • "+code:"";
    }
    static JSONObject body(String model,String effort,JSONArray prompt,String instructions)throws JSONException{
        JSONObject body=new JSONObject().put("model",model).put("input",prompt)
            .put("instructions",instructions).put("stream",true).put("store",false);
        if(!effort.isEmpty())body.put("reasoning",new JSONObject().put("effort",effort));
        return body;
    }
}
