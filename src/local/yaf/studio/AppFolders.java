package local.yaf.studio;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.widget.*;
import java.util.*;
import org.json.*;

/** One opaque capability per user-picked tree. Never interpret a model string as a provider URI. */
final class AppFolders {
    static final int PICK=157;
    static String prefix(String project){return "appFolder/"+project+"/";}
    static final int READ=Intent.FLAG_GRANT_READ_URI_PERMISSION, WRITE=Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    static final int MAX=12;
    final String id,project,label,pkg,pin,raw,key;
    final Uri uri;
    AppFolders(String project,String id,String raw)throws Exception{
        if(!id.matches("[0-9a-f]{16}"))throw new IllegalArgumentException();
        this.id=id;this.project=project;this.raw=raw;key=prefix(project)+id;
        JSONObject obj=new JSONObject(raw);
        uri=Uri.parse(obj.getString("tree"));
        label=obj.getString("label");pkg=obj.getString("package");pin=obj.getString("pin");
    }
    static String bind(Context c,SharedPreferences prefs,String project,Uri u,String label)throws Exception{
        if(!"content".equals(u.getScheme())||!DocumentsContract.isTreeUri(u)||u.getAuthority()==null||
            !label.matches("[\\p{L}\\p{N} _.-]{1,40}")||label.trim().isEmpty())throw new IllegalArgumentException();
        List<AppFolders> list=all(prefs,project);
        if(list.size()>=MAX)throw new IllegalArgumentException();
        for(AppFolders old:list)if(old.uri.equals(u)||old.label.equalsIgnoreCase(label))throw new IllegalArgumentException();
        ProviderInfo info=c.getPackageManager().resolveContentProvider(u.getAuthority(),0);
        if(info==null||!info.exported||info.packageName.equals(c.getPackageName()))throw new SecurityException();
        String id=UUID.randomUUID().toString().replace("-","").substring(0,16);
        String raw=new JSONObject().put("tree",u.toString()).put("label",label).put("package",info.packageName)
            .put("pin",PlayerAccess.identity(c,info.packageName)).toString();
        AppFolders f=new AppFolders(project,id,raw);
        if(f.access(c)==0)throw new SecurityException();
        prefs.edit().putString(f.key,raw).apply();
        return id;
    }
    static List<AppFolders> all(SharedPreferences prefs,String project){
        String prefix=prefix(project);
        List<AppFolders> list=new ArrayList<>();
        for(String k:prefs.getAll().keySet())if(k.startsWith(prefix)){
            try{list.add(new AppFolders(project,k.substring(prefix.length()),prefs.getString(k,"")));}
            catch(Exception ignored){}
        }
        list.sort(Comparator.comparing(f->f.label));
        return list;
    }
    static boolean held(SharedPreferences prefs,Uri u){
        if(u.toString().equals(prefs.getString("tree","")))return true;
        for(String k:prefs.getAll().keySet())if(k.startsWith("appFolder/")){
            try{if(u.toString().equals(new JSONObject(prefs.getString(k,"")).getString("tree")))return true;}
            catch(Exception ignored){}
        }
        return false;
    }
    static void release(Context c,SharedPreferences prefs,Uri target){
        if(held(prefs,target))return;
        for(UriPermission grant:c.getContentResolver().getPersistedUriPermissions())if(target.equals(grant.getUri()))try{
            c.getContentResolver().releasePersistableUriPermission(target,
                (grant.isReadPermission()?READ:0)|(grant.isWritePermission()?WRITE:0));
        }catch(SecurityException ignored){}
    }
    int access(Context c){
        try{
            ProviderInfo info=c.getPackageManager().resolveContentProvider(uri.getAuthority(),0);
            if(info==null||!pkg.equals(info.packageName)||!pin.equals(PlayerAccess.identity(c,pkg)))return 0;
            for(UriPermission g:c.getContentResolver().getPersistedUriPermissions())
                if(uri.equals(g.getUri())&&g.isReadPermission())return READ|(g.isWritePermission()?WRITE:0);
        }catch(Exception ignored){}
        return 0;
    }
    boolean auto(SharedPreferences prefs,boolean output){
        return prefs.getInt("policy",1)==2&&prefs.getBoolean("allow/projectContext",false)
            &&prefs.getBoolean("allow/"+key+(output?"/out":"/in"),false);
    }
    static void local(Engine e)throws Exception{
        if(e.remote||!e.job.work.isEmpty())throw new Cloud.Issue("Только локальный проект.");
        e.broker.scope();
    }
    void check(Engine e,boolean write,boolean automatic)throws Exception{
        local(e);
        if(!project.equals(e.job.project)||!raw.equals(e.prefs.getString(key,""))||
           (access(e)&(write?WRITE:READ))==0||write&&e.prefs.getInt("policy",1)==0||
           automatic&&!auto(e.prefs,write))throw new Cloud.Issue("Изменились приложение, проект или разрешения папки.");
    }
    static AppFolders get(Engine e,String id)throws Exception{
        local(e);
        for(AppFolders f:all(e.prefs,e.job.project))if(f.id.equals(id))return f;
        throw new Cloud.Issue("Папка не подключена в этом проекте. Проверь app_folders.");
    }
    static JSONArray catalog(Engine e,String pkg)throws Exception{
        local(e);
        JSONArray result=new JSONArray();
        for(AppFolders f:all(e.prefs,e.job.project)){
            if(pkg!=null&&!pkg.equals(f.pkg))continue;
            int a=f.access(e);
            boolean write=(a&WRITE)!=0&&e.prefs.getInt("policy",1)!=0;
            result.put(new JSONObject().put("folder",f.id).put("label",f.label).put("provider",f.pkg)
                .put("read",a!=0).put("write",write).put("autoRead",a!=0&&f.auto(e.prefs,false))
                .put("autoResult",write&&f.auto(e.prefs,true)));
        }
        return result;
    }
    static void show(Desk d){
        String project=d.prefs.getString("project","Studio");
        List<AppFolders> list=all(d.prefs,project);
        List<String> rows=new ArrayList<>();
        for(AppFolders f:list){
            int a=f.access(d);
            rows.add(f.label+" · "+(a==0?"нет доступа":a==READ?"чтение":"чтение и запись")+"\n"+f.pkg);
        }
        if(list.size()<MAX)rows.add("＋ Подключить папку приложения");
        new AlertDialog.Builder(d).setTitle("Папки приложений · "+project)
            .setItems(rows.toArray(new String[0]),(dialog,i)->{
                if(!project.equals(d.prefs.getString("project","Studio")))return;
                if(i<list.size()){list.get(i).settings(d);return;}
                if(d.locked())return;
                d.prefs.edit().putString("pendingFolderProject",project).apply();
                try{d.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                    .addFlags(READ|WRITE|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION),PICK);}
                catch(ActivityNotFoundException ex){d.toast("Системный выбор папки недоступен.");}
            }).setNegativeButton("Готово",null).show();
    }
    static void picked(Desk d,int result,Intent data){
        String project=d.prefs.getString("pendingFolderProject","");
        d.prefs.edit().remove("pendingFolderProject").apply();
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null||!project.equals(d.prefs.getString("project","Studio")))return;
        Uri u=data.getData();
        EditText name=new EditText(d);name.setSingleLine();name.setHint("Например, Рабочие документы");
        new AlertDialog.Builder(d).setTitle("Название для агента").setView(name)
            .setMessage("Название и пакет поставщика могут попасть в контекст OpenAI. Поставщик может синхронизировать файлы с облаком.")
            .setPositiveButton("Подключить",(dialog,i)->{
                if(d.locked()||!project.equals(d.prefs.getString("project","Studio")))return;
                try{
                    d.getContentResolver().takePersistableUriPermission(u,data.getFlags()&(READ|WRITE));
                    String id=bind(d,d.prefs,project,u,name.getText().toString().trim());
                    for(AppFolders f:all(d.prefs,project))if(f.id.equals(id))f.settings(d);
                }catch(Exception ex){release(d,d.prefs,u);d.toast("Проверь доступ, уникальность имени и папки. До 40 символов.");}
            }).setNegativeButton("Отмена",null).show();
    }
    void settings(Desk d){
        LinearLayout box=new LinearLayout(d);box.setOrientation(LinearLayout.VERTICAL);
        boolean active=d.prefs.getInt("policy",1)==2&&d.prefs.getBoolean("allow/projectContext",false);
        CheckBox read=new CheckBox(d),write=new CheckBox(d);
        read.setText("Auto · поиск и импорт копий в проект");write.setText("Auto · новые файлы из результата задачи");
        read.setEnabled(active&&access(d)!=0);write.setEnabled(active&&(access(d)&WRITE)!=0);
        read.setChecked(read.isEnabled()&&auto(d.prefs,false));write.setChecked(write.isEnabled()&&auto(d.prefs,true));
        box.addView(read);box.addView(write);
        new AlertDialog.Builder(d).setTitle(label).setMessage(pkg+"\n"+uri.getAuthority()+" · "+AppFacts.clean(DocumentsContract.getTreeDocumentId(uri))+
            "\nВ Auto с контекстом имена и копии доступны OpenAI. Вывод разрешает передачу готового результата в эту папку, включая облачные хранилища. Отключение не удаляет копии.")
            .setView(box).setPositiveButton("Сохранить",(dialog,i)->{
                if(!raw.equals(d.prefs.getString(key,""))||!project.equals(d.prefs.getString("project","Studio")))return;
                d.prefs.edit().putBoolean("allow/"+key+"/in",read.isChecked()).putBoolean("allow/"+key+"/out",write.isChecked()).apply();
            }).setNeutralButton("Отключить",(dialog,i)->{
                d.prefs.edit().remove(key).remove("allow/"+key+"/in").remove("allow/"+key+"/out").apply();
                release(d,d.prefs,uri);d.toast("Связь отключена");
            }).setNegativeButton("Отмена",null).show();
    }
}
