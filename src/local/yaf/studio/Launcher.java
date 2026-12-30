package local.yaf.studio;

import android.content.Intent;
import android.content.pm.*;

class Launcher {
    static void open(Desk desk,String name,Engine engine) {
        boolean ok=false;
        try {
            if(engine!=null && (engine!=Engine.live || !engine.requestOpen || !name.equals(Engine.draft))) return;
            Intent intent=new Intent(Intent.ACTION_MAIN);
            if("Галерея".equalsIgnoreCase(name)) intent.addCategory(Intent.CATEGORY_APP_GALLERY);
            else {
                PackageManager pm=desk.getPackageManager();
                intent.addCategory(Intent.CATEGORY_LAUNCHER);
                ActivityInfo match=null;
                for(ResolveInfo r:pm.queryIntentActivities(intent,0)){
                    if(name.equalsIgnoreCase(r.loadLabel(pm).toString())){
                        if(match!=null) throw new IllegalArgumentException();
                        match=r.activityInfo;
                    }
                }
                if(match==null) throw new IllegalArgumentException();
                intent.setClassName(match.packageName,match.name);
            }
            desk.startActivity(intent);
            ok=true;
        } catch(RuntimeException ex){desk.toast("Приложение не найдено или имя неоднозначно");}
        finally {if(engine!=null && engine.requestOpen)engine.response.offer(ok?"launched":"missing");}
    }
}
