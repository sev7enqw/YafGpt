package local.yaf.studio;
import org.json.*;
import java.util.*;

public class DeliveryChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static class Loop extends AutonomyChecks.Test {
        Loop(String saved,Provider p){super(saved,p);}
        JSONArray schemas()throws Exception{return new JSONArray("[{tools:[{name:outcomes},{name:routes},{name:environment}]}]");}
        boolean verifyReceipt(String id,String name)throws InterruptedException{return "b1".equals(id)&&name.equals("apk_theme");}
        String invoke(String name,JSONObject args){
            events.add(name);
            if(name.equals("apk_theme"))return "{signed:true,buildId:b1,parts:[base],edits:[background]}";
            if(name.equals("download"))return "Скачано и проверено • inbox/example.jpg • 42 Б";
            if(name.equals("py"))return "exit 0 • 1 мс\n42";
            return name;
        }
    }
    static void checkFlow(String goal,String last,String arg,boolean success)throws Exception{
        int[] turns={0};
        Loop loop=new Loop(null,(m,h,t)->{
            int i=turns[0]++;
            switch(i){
                case 0:return LoopChecks.call(i,"outcomes",new JSONObject().put("kinds",goal).toString());
                case 1:return LoopChecks.call(i,"download","{}");
                case 2:return LoopChecks.call(i,"app_support","{}");
                case 3:return AutonomyChecks.answer();
                case 4:
                    check(h.getJSONObject(h.length()-1).getString("content").startsWith(Delivery.REVIEW));
                    return LoopChecks.call(i,last,arg);
                default:return AutonomyChecks.answer();
            }
        });
        String answer=loop.run("collect and process");
        check(loop.status.equals(success?"COMPLETED":"REVIEW"));
        check(success!=answer.contains("Не подтверждено"));
        check(turns[0]==6&&Collections.frequency(loop.events,"download")==1);
        Delivery saved=new Delivery(new JSONArray(loop.saved),loop::verifyReceipt);
        check(saved.reviewed&&!saved.review(last));
    }
    public static void main(String[] args)throws Exception{
        checkFlow("apk","apk_palette","{}",false);
        checkFlow("apk","apk_theme","{}",true);
        String full=String.join("|",Collections.nCopies(120,"3000-4000"));
        check(Delivery.cuts(full,120)[119][1]==4000);
        check(Delivery.cuts("0-250|400-1200",2)[1][0]==400);
        for(String bad:new String[]{"0-249","-1-2000","1-120002","bad","2-1","1-500|"}){
            try{Delivery.cuts(bad,1);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        try{Delivery.cuts(full+"|0-500",121);throw new AssertionError();}catch(IllegalArgumentException expected){}
        checkFlow("video|soundtrack","cut_movie","{audio:'inbox/track.wav'}",true);
        checkFlow("video|soundtrack","cut_movie","{audio:''}",false);
        checkFlow("pdf:2","pdf","{}",false);
        JSONArray batch=new JSONArray();
        EvidenceChecks.step(batch,"outcomes","",true,"");
        batch.getJSONObject(0).put("arguments","{kinds:'image:5|pdf'}");
        String receipt="Pictures/YafGpt/Yaf-11111111.png • 21 байт";
        EvidenceChecks.step(batch,"avatar","",true,receipt);
        EvidenceChecks.step(batch,"avatar","",true,receipt);
        EvidenceChecks.step(batch,"read","",true,"Pictures/YafGpt/Yaf-22222222.png • 21 байт");
        EvidenceChecks.step(batch,"avatar","",false,"Pictures/YafGpt/Yaf-33333333.png • 21 байт");
        Delivery one=new Delivery(new JSONArray(batch.toString()));
        check(one.missingLabels().equals("изображение (1/5), PDF"));
        for(int i=2;i<=4;i++)EvidenceChecks.step(batch,"jpg","",true,"Создан и открыт для проверки • Yaf-0000000"+i+".jpg");
        EvidenceChecks.step(batch,"avatar","",true,"Публикация недоступна. Сохранено внутри Studio • Yaf-55555555.png • 21 байт. Открой раздел «Проекты».");
        check(new Delivery(batch).missing().equals(Collections.singleton("pdf")));
        EvidenceChecks.step(batch,"pdf","",true,"Download/YafGpt/Yaf-66666666.pdf • 42 байт");
        check(new Delivery(new JSONArray(batch.toString())).missing().isEmpty());
        for(int n:new int[]{1,2,3,7,12})check(Delivery.movieSeconds(n)==10*n);
        for(int n:new int[]{0,13}){
            try{Delivery.movieSeconds(n);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        checkFlow("video|soundtrack","slideshow","{audio:'inbox/track.wav'}",true);
        checkFlow("video|soundtrack","slideshow","{audio:''}",false);
        checkFlow("pdf","pdf","{}",true);
        checkFlow("archive","pack","{}",true);
        checkFlow("video","read","{}",false);
        checkFlow("test","py","{}",true);
        int[] turns={0};
        Loop noPlan=new Loop(null,(m,h,t)->turns[0]++==0?LoopChecks.call(1,"download","{}"):AutonomyChecks.answer());
        noPlan.run("source and edit");
        check(turns[0]==3&&noPlan.events.size()==1&&noPlan.status.equals("REVIEW"));
        int[] goals={0};
        Loop download=new Loop(null,(m,h,t)->{
            switch(goals[0]++){
                case 0:return LoopChecks.call(1,"download","{}");
                case 1:return AutonomyChecks.answer();
                case 2:return LoopChecks.call(2,"outcomes","{kinds:'download'}");
                default:return AutonomyChecks.answer();
            }
        });
        download.run("download only");
        check(download.status.equals("COMPLETED")&&Collections.frequency(download.events,"download")==1);
        JSONArray history=new JSONArray(noPlan.saved);
        history.put(new JSONObject().put("role","user").put("content","stop"));
        check(!new Delivery(history).source);
        EvidenceChecks.step(history,"read","test",true,"Скачано и проверено • inbox/example.jpg");
        check(new Delivery(history).done.isEmpty());
        EvidenceChecks.step(history,"pdf","test",false,"result.pdf");
        check(new Delivery(history).done.isEmpty());
        JSONArray denied=new JSONArray();
        EvidenceChecks.step(denied,"download","",true,"Скачано и проверено • inbox/example.jpg");
        denied.put(new JSONObject().put("type","function_call").put("name","routes").put("call_id","deny"));
        denied.put(new JSONObject().put("type","function_call_output").put("call_id","deny")
            .put("output",new JSONObject().put("ok",false).put("error","Result withheld by user; do not retry").toString()));
        check(!new Delivery(denied).review("routes"));
        for(String bad:new String[]{"","pdf|pdf","image|exe","|text","text:2","image:0","image:100","image:2|image","pdf:2:3"}){
            try{Delivery.parse(bad);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        check(Delivery.duration("30",3)==30000);
        for(int i:new int[]{0,3,13}){
            try{Delivery.duration("2",i);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        check(Arrays.asList(Delivery.options("image/jpeg")).contains("slideshow"));
        check(Arrays.asList(Delivery.options("text/plain")).contains("apply_program"));
        check(Arrays.asList(Delivery.options("application/zip")).contains("unpack"));
        System.out.println("PASS scripted delivery: download -> app query -> premature finish -> repair, PDF/ZIP/test/video, missing audio, bounded retry, resume, spoofed result and steering");
    }
}
