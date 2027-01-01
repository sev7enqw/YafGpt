package local.yaf.studio;

import java.time.*;

public class Checks {
    static int checks;
    static void check(boolean ok){
        if(!ok)throw new AssertionError("case "+(checks+1));
        checks++;
    }
    public static void main(String[] args){
        java.util.Map<String,String> apps=new java.util.HashMap<>();
        apps.put("org.example.one","My Notes");
        check(Navigation.iconRequest("Перекрась иконку My Notes в синий").equals("/apk_style My Notes\nicon\n#0000ff"));
        check(Navigation.iconRequest("Кастомизируй иконку приложения Notes в #aBC987.").equals("/apk_style Notes\nicon\n#abc987"));
        check(Navigation.iconRequest("Перекрась иконку Notes в чёрный и отправь").isEmpty());
        check(Navigation.iconRequest("Перекрась иконку Notes\nв синий").isEmpty());
        check(Navigation.match(apps,"my-notes").equals("org.example.one"));
        check(Navigation.match(apps,"my").isEmpty());
        apps.put("org.example.two","MY NOTES");
        check(Navigation.match(apps,"my notes")==null);
        check(Navigation.match(apps,"org.example.two").equals("org.example.two"));
        check(Navigation.direct("Запусти Notes","Notes",false,2,true));
        check(!Navigation.direct("Открой Notes","Notes",true,2,true));
        check(!Navigation.direct("Открой Notes","Notes",false,2,false));
        check(!Navigation.direct("Открой Notes","Notes",false,1,true));
        check(!Navigation.direct("Открой Notes","Other",false,2,true));
        check(!Navigation.direct("Открой Notes и напиши","Notes",false,2,true));
        check(!Navigation.direct("из файла: открой Notes","Notes",false,2,true));
        for(String op:new String[]{"/help","/list","/status"})check(Protocol.parse(op)[1].isEmpty());
        for(String bad:new String[]{"/sh id","/zip ../x","/copy .secret","/copy a\\b","/join a",
                "/join a||b","/list x","/find","/copy /root","/zip a|","/mute a|b","/jpg a\nb"}){
            try{Protocol.parse(bad);check(false);}catch(IllegalArgumentException expected){check(true);}
        }
        check(Protocol.parse("/note a|b")[1].equals("a|b"));
        check(Protocol.parse("/join dir/a|b")[1].equals("dir/a|b"));
        check(!Protocol.allow(0,"/join",true));
        check(!Protocol.allow(1,"/zip",false));
        check(Protocol.allow(1,"/copy",true));
        check(Navigation.route("Найди фото за июнь 2024").equals("/photos 2024-06"));
        check(Navigation.route("Скопируй My.txt").equals("/copy My.txt"));
        check(Protocol.captureTime(null,null,ZoneOffset.UTC)==-1);
        check(Protocol.captureTime("2026:02:30 18:00:00",null,ZoneOffset.UTC)==-1);
        check(Protocol.captureTime("2026:12:15 12:00:00",null,ZoneOffset.UTC)==1797336000000L);
        check(Protocol.captureTime("2026:07:01 00:01:00","+03:00",ZoneOffset.UTC)==Instant.parse("2026-06-30T21:01:00Z").toEpochMilli());
        long[] range=Protocol.month("2024-03",ZoneId.of("Europe/Berlin"));
        check(range[1]-range[0]==(31*24-1)*3600000L);
        check(new Plan("/plan\n/note demo\n/zip $prev").steps.size()==2);
        for(String bad:new String[]{"/plan\n/zip $prev\n/note demo","/plan\n/note x\n/open App","/plan\n/note x\n/note x"}){
            try{new Plan(bad);check(false);}catch(IllegalArgumentException expected){check(true);}
        }
        Session session=new Session();
        check(session.begin());
        check(!session.begin());
        long old=session.finish();
        check(session.idle(old));
        check(session.begin());
        check(!session.idle(old));
        long current=session.finish();
        check(!session.idle(old));
        check(session.idle(current));
        System.out.println("PASS "+checks);
    }
}
