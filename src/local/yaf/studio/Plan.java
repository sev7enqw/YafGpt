package local.yaf.studio;

import java.util.*;

final class Plan {
    final List<String[]> steps=new ArrayList<>();
    boolean video;
    Plan(String raw){
        String[] lines=raw.split("\n",-1);
        if(!lines[0].equals("/plan") || lines.length<3 || lines.length>7 || raw.length()>4000)
            throw new IllegalArgumentException();
        Set<String> seen=new HashSet<>();
        for(int i=1;i<lines.length;i++){
            String line=lines[i].trim();
            String[] step=Protocol.parse(line);
            if(!Protocol.write(step[0]) || !seen.add(Arrays.toString(step)))throw new IllegalArgumentException();
            if(step[1].contains("$prev") && (i==1 || step[0].equals("/note")))throw new IllegalArgumentException();
            for(String part:step[1].split("\\|"))
                if(part.contains("$prev")&&!part.trim().equals("$prev"))throw new IllegalArgumentException();
            video|=step[0].matches("/(join|mute)");
            steps.add(step);
        }
    }
}
