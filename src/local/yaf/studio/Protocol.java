package local.yaf.studio;

import java.util.Locale;
import java.time.*;

final class Protocol {
    static long captureTime(String value,String offset,ZoneId zone){
        if(value==null)return -1;
        try{
            java.time.format.DateTimeFormatter format=java.time.format.DateTimeFormatter
                .ofPattern("uuuu:MM:dd HH:mm:ss",Locale.ROOT)
                .withResolverStyle(java.time.format.ResolverStyle.STRICT);
            LocalDateTime local=LocalDateTime.parse(value.trim(),format);
            if(local.getYear()<1)return -1;
            ZoneId source=offset==null||offset.trim().isEmpty()?zone:ZoneOffset.of(offset.trim());
            return local.atZone(source).toInstant().toEpochMilli();
        }catch(DateTimeException invalid){return -1;}
    }
    static long[] month(String arg,ZoneId zone){
        try{
            YearMonth month=YearMonth.parse(arg);
            return new long[]{month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
                    month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()};
        }catch(DateTimeException ex){throw new IllegalArgumentException();}
    }
    static String[] parse(String raw) {
        String[] parts = raw.trim().split("\\s+", 2);
        String op = parts[0], arg = parts.length == 2 ? parts[1] : "";
        if (raw.length() > 4000 || !op.matches("/(list|status|help|find|photos|copy|jpg|mute|note|zip|join)")
                || arg.isEmpty() != op.matches("/(list|status|help)"))
            throw new IllegalArgumentException();
        if (!arg.isEmpty() && !op.equals("/note")) {
            String[] paths = arg.split("\\|",-1);
            if (paths.length > 32 || paths.length > 1 && !op.matches("/(zip|join)")
                    || op.equals("/join") && paths.length < 2) throw new IllegalArgumentException();
            for (String path : paths)
                for (String part : path.split("/",-1))
                    if (part.trim().isEmpty() || part.startsWith(".") || part.matches("(?s).*[\\\\\\p{Cntrl}].*"))
                        throw new IllegalArgumentException();
        }
        return new String[]{op,arg};
    }

    static boolean write(String op) { return !op.matches("/(list|status|help|find|photos)"); }
    static boolean allow(int mode,String op,boolean saved) {
        return mode == 2 || mode == 1 && saved || mode == 0 && !write(op);
    }
}

final class Navigation {
    static String target(String raw){
        String[] parts=raw.trim().split("\\s+",2);
        return parts.length==2&&parts[0].toLowerCase(Locale.ROOT).matches("открой|запусти|open|/open")
            &&valid(parts[1])?parts[1]:"";
    }
    static boolean direct(String raw,String name,boolean remote,int mode,boolean visible){
        return !remote&&mode==2&&visible&&!name.isEmpty()&&target(raw).equals(name);
    }
    static String normalized(String name){
        return java.text.Normalizer.normalize(name,java.text.Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT).replaceAll("[\\s_-]+","");
    }
    static String match(java.util.Map<String,String> apps,String name){
        if(apps.containsKey(name))return name;
        String key=normalized(name),found="";
        if(key.isEmpty())return "";
        if(key.matches("ютуб|ютюб|youtube")&&apps.containsKey("com.google.android.youtube"))
            return "com.google.android.youtube";
        for(String pkg:apps.keySet()){
            if(!normalized(apps.get(pkg)).equals(key))continue;
            if(!found.isEmpty())return null;
            found=pkg;
        }
        return found;
    }
    static String directDownload(String s){
        String[] parts=s.trim().split("\\s+",2);
        if(parts.length!=2||!parts[0].toLowerCase(Locale.ROOT).matches("скачай|загрузи|download|/download"))return "";
        return parts[1].matches("https://[^\\s]+")?"/download "+parts[1]:"";
    }
    static String webCommand(String s){
        String text=s.trim();
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?iu)^(?:скачай|загрузи) (\\S{1,100}) (?:со страницы|с сайта|с) (https://\\S+)$").matcher(text);
        if(m.matches())return "/web_get "+m.group(2)+"\n"+m.group(1);
        m=java.util.regex.Pattern.compile("(?iu)^(?:прочитай страницу|прочитай сайт|открой в фоне) (https://\\S+)$").matcher(text);
        return m.matches()?"/web_read "+m.group(1):"";
    }
    static String iconRequest(String input){
        if(input.length()>180||input.matches("(?s).*\\p{Cntrl}.*"))return "";
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(
            "(?iu)^(?:перекрась|кастомизируй|покрась) иконку (?:приложения )?(.{1,100}?) в (#[0-9a-f]{6}|красный|синий|зел[её]ный|белый|ч[её]рный|фиолетовый|оранжевый)(?: цвет)?[.!]?$").matcher(input);
        if(!m.matches())return "";
        String app=m.group(1).trim();
        if(!valid(app))return "";
        String color=m.group(2).toLowerCase(Locale.ROOT).replace('ё','е');
        switch(color){
            case "красный":color="#ff0000";break;
            case "синий":color="#0000ff";break;
            case "зеленый":color="#00a550";break;
            case "белый":color="#ffffff";break;
            case "черный":color="#000000";break;
            case "фиолетовый":color="#8000ff";break;
            case "оранжевый":color="#ff8000";break;
        }
        return "/apk_style "+app+"\nicon\n"+color;
    }
    static String route(String s) {
        String web=webCommand(s);
        if(!web.isEmpty())return web;
        if(s.toLowerCase(Locale.ROOT).startsWith("найди в интернете "))return "/web_search "+s.substring("найди в интернете ".length()).trim();
        String download=directDownload(s);
        if(!download.isEmpty())return download;
        String lower=s.trim().toLowerCase(Locale.ROOT);
        if (lower.matches("/gallery|открой галерею")) return "/open Галерея";
        if (lower.matches("покажи файлы|список файлов")) return "/list";
        String[] months="январь февраль март апрель май июнь июль август сентябрь октябрь ноябрь декабрь".split(" ");
        for(int i=0;i<12;i++){
            String phrase="найди фото за "+months[i];
            if(lower.equals(phrase)||lower.matches(phrase+" [0-9]{4}")){
                int year=lower.equals(phrase)?Year.now().getValue():Integer.parseInt(lower.substring(phrase.length()+1));
                return "/photos "+YearMonth.of(year,i+1);
            }
        }
        String[] verbs={"найди ","создай заметку ","скопируй ","убери звук из ","открой ","объедини видео "};
        String[] commands={"/find ","/note ","/copy ","/mute ","/open ","/join "};
        for(int i=0;i<verbs.length;i++)
            if(lower.startsWith(verbs[i])) return commands[i]+s.trim().substring(verbs[i].length());
        return s.trim();
    }
    static boolean valid(String name) { return name.matches("[^|\\p{Cntrl}]{1,100}"); }
}
