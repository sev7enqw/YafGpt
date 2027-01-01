package local.yaf.studio;

import java.util.*;

/** Filters consume data only. No shell, expression evaluation or secondary tool calls. */
final class TextPipeline {
    final String command;
    private final String[] stages;
    TextPipeline(String line){
        stages=line.trim().split(" +[|](?: +|$)",-1);
        command=stages[0];
        if(stages.length==1)return;
        if(stages.length>9||!command.split(" ",2)[0].matches("cat|ls|grep|tools|versions|env|inspect|run|wasm|python"))
            throw new IllegalArgumentException("Для конвейера нужен источник и до 8 фильтров.");
        for(int i=1;i<stages.length;i++)
            if(!stages[i].matches("grep .+|sort|uniq|wc -l|(head|tail) ([1-9][0-9]{0,2}|1000)"))
                throw new IllegalArgumentException("Фильтры: grep TEXT, sort, uniq, wc -l, head N, tail N (1–1000).");
    }
    String apply(String data){
        if(stages.length==1)return data;
        if(data.length()>262144)throw new IllegalArgumentException("Вход конвейера больше 256 Ки символов.");
        List<String> lines=new ArrayList<>(Arrays.asList(data.split("\\r?\\n",-1)));
        if(lines.get(lines.size()-1).isEmpty())lines.remove(lines.size()-1);
        for(int i=1;i<stages.length;i++){
            String stage=stages[i];
            if(stage.equals("sort"))Collections.sort(lines);
            else if(stage.equals("uniq")){
                List<String> unique=new ArrayList<>();
                String previous=null;
                for(String line:lines){
                    if(!line.equals(previous))unique.add(line);
                    previous=line;
                }
                lines=unique;
            }else if(stage.equals("wc -l"))lines=new ArrayList<>(Collections.singletonList(String.valueOf(lines.size())));
            else if(stage.startsWith("grep ")){
                String text=stage.substring(5);
                lines.removeIf(s->!s.contains(text));
            }else{
                int n=Math.min(lines.size(),Integer.parseInt(stage.substring(5)));
                lines=new ArrayList<>(stage.startsWith("head")?lines.subList(0,n):lines.subList(lines.size()-n,lines.size()));
            }
        }
        return String.join("\n",lines);
    }
}
