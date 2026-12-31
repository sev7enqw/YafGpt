package local.yaf.studio;

import org.json.JSONObject;

/** One instance per polling connection. All times are elapsedRealtime milliseconds. */
final class TelegramSession {
    enum Decision { IGNORE, PAIRED, EXPIRED, COMMAND, THROTTLED }
    private final long deadline;
    private String code;
    private long owner,offset,nextMessage;
    TelegramSession(String code,long now){
        if(code.isEmpty())throw new IllegalArgumentException();
        this.code=code;
        deadline=now+300000;
    }
    boolean expired(long now){return owner==0&&now>=deadline;}
    long offset(){return offset;}
    long owner(){return owner;}
    Decision receive(JSONObject update,long now)throws Exception{
        if(expired(now))return Decision.EXPIRED;
        long id=update.getLong("update_id");
        if(id<offset||id==Long.MAX_VALUE)return Decision.IGNORE;
        offset=id+1;
        JSONObject message=update.optJSONObject("message");
        if(message==null||!(message.opt("text") instanceof String))return Decision.IGNORE;
        JSONObject from=message.optJSONObject("from"),chat=message.optJSONObject("chat");
        if(from==null||chat==null||from.optBoolean("is_bot",false)||!"private".equals(chat.optString("type")))
            return Decision.IGNORE;
        long uid=from.optLong("id",0);
        if(uid<=0||uid!=chat.optLong("id",0))return Decision.IGNORE;
        String text=message.getString("text").trim();
        if(owner==0){
            if(!text.equals("/start "+code))return Decision.IGNORE;
            owner=uid;
            code="";
            return Decision.PAIRED;
        }
        if(uid!=owner||text.isEmpty()||text.startsWith("#")||text.startsWith("/start"))return Decision.IGNORE;
        if(now<nextMessage)return Decision.THROTTLED;
        nextMessage=now+1500;
        return Decision.COMMAND;
    }
}
