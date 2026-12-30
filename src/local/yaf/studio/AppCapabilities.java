package local.yaf.studio;

import android.content.*;
import android.content.pm.*;
import java.util.*;

final class AppCapabilities {
    static String discover(Context c){
        PackageManager pm=c.getPackageManager();
        Set<String> entries=new TreeSet<>();
        for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            if(!info.activityInfo.exported)continue;
            String name=info.loadLabel(pm).toString();
            if(Navigation.valid(name))entries.add(name);
        }
        StringBuilder text=new StringBuilder("Видимый запуск после подтверждения");
        for(String label:entries)text.append("\n").append(label);
        return text.toString();
    }
    static String open(Engine e,String name)throws Exception{
        if(!Navigation.valid(name))throw new IllegalArgumentException();
        e.requestOpen=true;
        try{
            String answer=e.waitFor("Открыть на экране телефона? "+name,true,name);
            if(!answer.equals("launched"))throw new Cloud.Issue("Запуск не подтверждён.");
            return "Android принял запрос запуска. Содержимое окна недоступно.";
        }finally{e.requestOpen=false;}
    }
}
