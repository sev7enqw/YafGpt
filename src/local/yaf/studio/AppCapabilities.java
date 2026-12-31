package local.yaf.studio;

import android.content.*;
import java.util.concurrent.*;

final class AppCapabilities {
    static String discover(Context c){
        StringBuilder text=new StringBuilder("Приложения с видимым запуском");
        Launcher.installed(c).forEach((pkg,label)->text.append("\n").append(label).append(" • ").append(pkg));
        return text.toString();
    }
    static String deliver(Engine e,String label,String action,String text)throws Exception{
        if(e.remote||!e.job.work.isEmpty()||e.prefs.getInt("policy",1)==0)
            throw new Cloud.Issue("Просмотр через другое приложение недоступен в этом режиме.");
        String project=e.job.project;
        String raw=e.prefs.getString("lastUri/"+project,"");
        android.net.Uri uri=android.net.Uri.parse(raw);
        String mime=e.prefs.getString("lastMime/"+project,"");
        boolean file=text==null,share=action.equals("share_result");
        if(file&&(!"content".equals(uri.getScheme())||!AppFacts.viewable(mime)))
            throw new Cloud.Issue("Нет подходящего результата для передачи.");
        String pkg=AppReport.resolve(e,label);
        android.content.pm.PackageInfo before=e.getPackageManager().getPackageInfo(pkg,0);
        Intent intent=new Intent().setPackage(pkg);
        if(!file){
            if(text.trim().isEmpty()||text.length()>4000)throw new IllegalArgumentException();
            if(action.equals("search_app"))intent.setAction(Intent.ACTION_SEARCH).putExtra(android.app.SearchManager.QUERY,text);
            else intent.setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text);
        }else{
            if(share){
                intent.setAction(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri);
                intent.setClipData(ClipData.newRawUri("Studio",uri));
            }else intent.setAction(Intent.ACTION_VIEW).setDataAndType(uri,mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        if(!AppReport.accepts(e,pkg,intent))throw new Cloud.Issue("Приложение не поддерживает "+action);
        String display="";
        if(file){
        try(android.database.Cursor row=e.getContentResolver().query(uri,
                 new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(row!=null&&row.moveToFirst())display=row.getString(0);
        }
        try(android.os.ParcelFileDescriptor fd=e.getContentResolver().openFileDescriptor(uri,"r")){
            if(fd==null)throw new Cloud.Issue("Результат недоступен.");
        }
        }
        e.requestOpen=true;
        try{
            String prompt=file?"Передать файл? Приложение сможет сохранить копию.\n"+AppFacts.clean(display)+" • "+mime+"\n"+raw:
                (action.equals("search_app")?"Передать поисковый запрос?":"Передать текст в приложение?")+"\n"+text;
            String decision=e.waitFor("Получатель • "+pkg+"\n"+action+" • "+project+"\n"+prompt,true,pkg);
            if(!"launch".equals(decision))throw new Cloud.Issue("Передача отменена.");
        }finally{e.requestOpen=false;}
        e.broker.scope();
        Desk desk=Desk.visible;
        if(desk==null||file&&!raw.equals(e.prefs.getString("lastUri/"+project,"")))
            throw new Cloud.Issue("Изменился результат или Studio свернута.");
        e.store.begin(e.job.id,action+" • "+pkg);
        FutureTask<String> start=new FutureTask<>(()->{
            e.guard();
            android.content.pm.PackageInfo now=desk.getPackageManager().getPackageInfo(pkg,0);
            if(before.lastUpdateTime!=now.lastUpdateTime||before.firstInstallTime!=now.firstInstallTime||
                before.applicationInfo.uid!=now.applicationInfo.uid||Desk.visible!=desk||desk.isFinishing()||
                desk.isDestroyed()||e.prefs.getInt("policy",1)==0||!AppReport.accepts(desk,pkg,intent))
                throw new Cloud.Issue("Получатель или доступ изменился.");
            desk.startActivity(intent);
            return "Android принял запрос "+action+". Завершение внутри приложения не подтверждено.";
        });
        desk.runOnUiThread(start);
        try{return start.get(10,TimeUnit.SECONDS);}
        catch(ExecutionException ex){throw new Cloud.Issue("Не удалось подтвердить запуск просмотра.");}
        finally{start.cancel(false);}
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
