package local.yaf.studio;

import android.content.*;
import java.util.concurrent.*;

final class AppCapabilities {
    static String discover(Context c){
        StringBuilder text=new StringBuilder("Приложения с видимым запуском");
        Launcher.installed(c).forEach((pkg,label)->text.append("\n").append(label).append(" • ").append(pkg));
        return text.toString();
    }
    static String open(Engine e,String name)throws Exception{
        if(!Navigation.valid(name))throw new IllegalArgumentException();
        String pkg=Launcher.resolve(e,name);
        boolean direct=Navigation.direct(e.job.request,name,e.remote,e.prefs.getInt("policy",1),Desk.visible!=null);
        if(!direct){
            e.requestOpen=true;
            try{
                if(!"launch".equals(e.waitFor("Открыть на экране телефона?\n"+pkg,true,pkg)))
                    throw new Cloud.Issue("Запуск отменён.");
            }finally{e.requestOpen=false;}
        }
        e.broker.scope();
        Desk desk=Desk.visible;
        if(desk==null)throw new Cloud.Issue("Studio свернута. Запуск остановлен.");
        e.store.begin(e.job.id,"Открытие "+pkg);
        FutureTask<String> start=new FutureTask<>(()->Launcher.start(desk,e,pkg));
        desk.runOnUiThread(start);
        try{return start.get(10,TimeUnit.SECONDS);}
        catch(ExecutionException ex){
            if(ex.getCause() instanceof Cloud.Issue)throw (Cloud.Issue)ex.getCause();
            throw new Cloud.Issue("Запуск не подтверждён.");
        }finally{start.cancel(false);}
    }
}
