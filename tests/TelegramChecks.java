package local.yaf.studio;

import org.json.JSONObject;
import static local.yaf.studio.TelegramSession.Decision.*;

public class TelegramChecks {
    static JSONObject update(long id,long user,long chat,String type,String text)throws Exception{
        return new JSONObject().put("update_id",id).put("message",new JSONObject()
            .put("from",new JSONObject().put("id",user))
            .put("chat",new JSONObject().put("id",chat).put("type",type)).put("text",text));
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        TelegramSession link=new TelegramSession("test",100);
        String code="/start test";
        check(link.receive(update(1,1,1,"group",code),101)==IGNORE);
        check(link.receive(update(2,1,2,"private",code),102)==IGNORE);
        check(link.receive(update(3,1,1,"private","/start wrong"),103)==IGNORE);
        check(link.receive(update(4,1,1,"private",code),104)==PAIRED);
        check(link.receive(update(5,2,2,"private",code),105)==IGNORE&&link.owner()==1);
        check(link.receive(update(6,2,2,"private","/tree"),106)==IGNORE);
        check(link.receive(update(7,1,1,"private","#login"),107)==IGNORE);
        check(link.receive(update(8,1,1,"private","/tree"),108)==COMMAND);
        check(link.receive(update(9,1,1,"private","/pack"),109)==THROTTLED);
        check(link.receive(update(9,1,1,"private","/pack"),1800)==IGNORE&&link.offset()==10);
        check(link.receive(update(10,1,1,"private","/tree"),400000)==COMMAND);
        TelegramSession fresh=new TelegramSession("new",0);
        check(fresh.receive(update(1,1,1,"private",code),200)==IGNORE);
        check(fresh.receive(update(2,1,1,"private","/start new"),300000)==EXPIRED&&fresh.owner()==0);
        System.out.println("PASS Telegram session: 13 checks using synthetic updates");
    }
}
