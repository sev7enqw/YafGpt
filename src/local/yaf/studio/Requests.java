package local.yaf.studio;
import org.json.*;

final class Requests {
    static String stage(String url){
        if(url.equals(Cloud.API+"/models"))return "Каталог моделей";
        if(url.equals(Cloud.API+"/responses"))return "Запрос модели";
        if(url.equals(Cloud.AUTH+"/api/accounts/oauth/token"))return "Получение или обновление сессии";
        return url.startsWith(Cloud.AUTH)?"Авторизация":url.startsWith(Cloud.API)?"OpenAI":"Telegram";
    }
    static String problem(JSONObject obj){
        JSONObject error=obj.optJSONObject("error");
        String code=error==null?"":error.optString("code");
        String param=error==null?"":error.optString("param");
        String detail=code.matches("invalid_request_error|insufficient_quota|rate_limit_exceeded|model_not_found|unsupported_parameter|invalid_value|invalid_function_parameters")?" • "+code:"";
        // Never echo raw server messages, URLs, token responses or user content.
        for(String field:new String[]{"tools","input","model","reasoning","instructions","stream","store","scope","client_id","redirect_uri"})
            if(param.equals(field)||param.startsWith(field+"[")||param.startsWith(field+"."))return detail+" • поле "+field;
        return detail;
    }
    static JSONObject body(String model,String effort,JSONArray prompt,String instructions)throws JSONException{
        JSONObject body=new JSONObject().put("model",model).put("input",prompt)
            .put("instructions",instructions).put("stream",true).put("store",false);
        if(!effort.isEmpty())body.put("reasoning",new JSONObject().put("effort",effort));
        return body;
    }
}
