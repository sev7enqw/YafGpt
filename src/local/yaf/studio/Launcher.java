package local.yaf.studio;

import android.content.*;
import android.content.pm.*;
import java.util.*;

final class Launcher {
    static Intent main(){
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    }
    static Map<String,String> installed(Context c){
        PackageManager pm=c.getPackageManager();
        Map<String,String> entries=new TreeMap<>();
        for(ResolveInfo r:pm.queryIntentActivities(main(),0)){
            ActivityInfo info=r.activityInfo;
            if(info==null||!info.exported||!info.enabled)continue;
            String name=r.loadLabel(pm).toString();
            entries.putIfAbsent(info.packageName,Navigation.valid(name)?name:info.packageName);
        }
        return entries;
    }
    static String resolve(Context c,String name)throws Cloud.Issue{
        Map<String,String> apps=installed(c);
        String pkg=Navigation.match(apps,name);
        if(pkg==null)throw new Cloud.Issue("Несколько совпадений. Укажи идентификатор пакета из /apps.");
        if(pkg.isEmpty()&&name.equalsIgnoreCase("Галерея")){
            ResolveInfo r=c.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_APP_GALLERY),0);
            if(r!=null&&apps.containsKey(r.activityInfo.packageName))return r.activityInfo.packageName;
        }
        if(pkg.isEmpty())throw new Cloud.Issue("Нет доступного приложения с этим именем. Проверь /apps.");
        return pkg;
    }
    static String start(Desk desk,Engine engine,String pkg)throws Exception{
        engine.guard();
        if(desk!=Desk.visible||desk.isFinishing()||desk.isDestroyed())
            throw new Cloud.Issue("Studio свернута. Запуск остановлен.");
        if(engine.prefs.getInt("policy",1)==0)throw new Cloud.Issue("Только чтение.");
        Intent launch=desk.getPackageManager().getLaunchIntentForPackage(pkg);
        if(launch==null||launch.getComponent()==null||!pkg.equals(launch.getComponent().getPackageName()))
            throw new Cloud.Issue("Нет доступной точки запуска "+pkg);
        try{desk.startActivity(launch);}
        catch(SecurityException|ActivityNotFoundException ex){throw new Cloud.Issue("Android отклонил запуск "+pkg);}
        return "Запрос запуска передан Android • "+pkg+". Содержимое окна не проверено.";
    }
}
