package local.yaf.studio;

import android.app.ActivityManager;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

final class AppReport {
    static String resolve(Context c,String label)throws Cloud.Issue{
        if(AppFacts.packageId(label)){
            try{return c.getPackageManager().getPackageInfo(label,0).packageName;}
            catch(PackageManager.NameNotFoundException ignored){}
        }
        if(!Navigation.valid(label))throw new Cloud.Issue("Укажи название или пакет.");
        return Launcher.resolve(c,label);
    }
    static boolean accepts(Context c,String pkg,Intent intent){
        if(!AppFacts.packageId(pkg))throw new IllegalArgumentException();
        for(ResolveInfo match:c.getPackageManager().queryIntentActivities(intent.setPackage(pkg),PackageManager.MATCH_DEFAULT_ONLY)){
            ActivityInfo info=match.activityInfo;
            if(info==null||!pkg.equals(info.packageName)||!info.enabled||!info.exported||!info.applicationInfo.enabled)continue;
            if(info.permission==null||c.checkSelfPermission(info.permission)==PackageManager.PERMISSION_GRANTED)return true;
        }
        return false;
    }
    // Query declared, currently visible receivers without passing any user data or launching an activity.
    static JSONObject candidates(Context c,String raw)throws JSONException{
        String mime=AppFacts.mime(raw);
        Uri sample=Uri.parse("content://"+c.getPackageName()+".exports/sample");
        JSONObject grouped=new JSONObject();
        String[] actions={Intent.ACTION_VIEW,Intent.ACTION_EDIT,Intent.ACTION_SEND,Intent.ACTION_SEND_MULTIPLE};
        PackageManager pm=c.getPackageManager();
        for(String action:actions){
            Intent query=new Intent(action);
            if(action.equals(Intent.ACTION_VIEW)||action.equals(Intent.ACTION_EDIT))query.setDataAndType(sample,mime);
            else query.setType(mime);
            Set<String> packages=new TreeSet<>();
            for(ResolveInfo match:pm.queryIntentActivities(query,PackageManager.MATCH_DEFAULT_ONLY)){
                ActivityInfo info=match.activityInfo;
                if(info==null||!info.enabled||!info.exported||!info.applicationInfo.enabled)continue;
                if(info.permission!=null&&c.checkSelfPermission(info.permission)!=PackageManager.PERMISSION_GRANTED)continue;
                if(AppFacts.packageId(info.packageName))packages.add(info.packageName);
                if(packages.size()==24)break;
            }
            grouped.put(action,new JSONArray(packages));
        }
        return new JSONObject().put("mime",mime).put("visibleHandlers",grouped)
            .put("scope","up to 24 visible packages per UI action, no launch, no transfer or background API implied");
    }
    static JSONObject handles(Context c,String pkg,String raw)throws JSONException{
        String mime=AppFacts.mime(raw);
        Uri placeholder=Uri.parse("content://"+c.getPackageName()+".exports/sample");
        return new JSONObject().put("package",pkg).put("mime",mime)
            .put("view",accepts(c,pkg,new Intent(Intent.ACTION_VIEW).setDataAndType(placeholder,mime)))
            .put("search",accepts(c,pkg,new Intent(Intent.ACTION_SEARCH)))
            .put("sendToApp",accepts(c,pkg,new Intent(Intent.ACTION_SEND).setType(mime)))
            .put("sendMultiple",accepts(c,pkg,new Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime)))
            .put("edit",accepts(c,pkg,new Intent(Intent.ACTION_EDIT).setDataAndType(placeholder,mime)))
            .put("evidence","PackageManager default matches only; no launch, access grant or file transfer");
    }
    static String describe(JSONObject data)throws JSONException{
        JSONObject device=data.getJSONObject("device");
        StringBuilder text=new StringBuilder(data.getString("package")).append("\nВерсия ")
            .append(data.getString("versionName")).append(" • ").append(data.getLong("versionCode"))
            .append(data.getBoolean("systemApp")?" • системное":"")
            .append(data.getBoolean("enabled")?"":" • отключено")
            .append("\nОбновлено ").append(data.getString("lastUpdate"))
            .append("\nAndroid API • минимум ").append(data.getInt("minimumApi")).append(", целевой ").append(data.getInt("targetApi"))
            .append("\n\nУстройство • API ").append(device.getInt("androidApi"))
            .append("\nДоступно ОЗУ ").append(device.getLong("availableRamMiB")).append(" из ")
            .append(device.getLong("totalRamMiB")).append(" МиБ")
            .append("\nСвободно на диске ").append(device.getLong("freeStorageMiB")).append(" МиБ");
        JSONArray signals=device.getJSONArray("signals");
        for(int i=0;i<signals.length();i++){
            switch(signals.getString(i)){
                case "system_low_memory":text.append("\n• Android сообщает о нехватке ОЗУ");break;
                case "storage_below_512_MiB":text.append("\n• На диске менее 512 МиБ");break;
                case "thermal_severe_or_higher":text.append("\n• Сильный нагрев по данным Android");break;
                case "power_save_enabled":text.append("\n• Включено энергосбережение");break;
            }
        }
        text.append("\nСнимок всего телефона. Причину сбоя приложения по нему установить нельзя.")
            .append("\n\nДоступные действия");
        JSONObject matches=data.getJSONObject("visibleIntentMatches");
        int count=0;
        for(Iterator<String> keys=matches.keys();keys.hasNext();){
            String key=keys.next();
            JSONArray ops=matches.getJSONArray(key);
            if(ops.length()==0)continue;
            count++;
            text.append("\n").append(key).append(" • ").append(ops.join(", ").replace("\"","")
                .replace("view","просмотр").replace("sendToApp","приём").replace("edit","редактирование"));
        }
        if(count==0)text.append("\nСовпадений для проверенных типов нет.");
        return text.append("\nПроверены фильтры Android. Файлы не отправлены.")
            .append("\n\nОтпечаток сертификата SHA-256\n").append(data.getJSONArray("currentSignerSha256").join("\n").replace("\"",""))
            .append("\nСравни с эталоном разработчика. Сам отпечаток не подтверждает подлинность.").toString();
    }
    static JSONObject snapshot(Context c,String pkg)throws Exception{
        if(!AppFacts.packageId(pkg))throw new IllegalArgumentException();
        PackageManager pm=c.getPackageManager();
        PackageInfo info;
        try{info=pm.getPackageInfo(pkg,PackageManager.GET_SIGNING_CERTIFICATES);}
        catch(PackageManager.NameNotFoundException ex){throw new Cloud.Issue("Пакет недоступен или скрыт Android.");}
        ApplicationInfo app=info.applicationInfo;
        if(app==null||!pkg.equals(info.packageName))throw new Cloud.Issue("Android не подтвердил пакет.");
        JSONArray signatures=new JSONArray();
        if(info.signingInfo!=null){
            for(Signature cert:info.signingInfo.getApkContentsSigners()){
                byte[] hash=MessageDigest.getInstance("SHA-256").digest(cert.toByteArray());
                StringBuilder hex=new StringBuilder();
                for(byte b:hash)hex.append(String.format(Locale.ROOT,"%02x",b&255));
                signatures.put(hex.toString());
            }
        }
        ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();
        c.getSystemService(ActivityManager.class).getMemoryInfo(mem);
        PowerManager power=c.getSystemService(PowerManager.class);
        JSONObject device=AppFacts.conditions(mem.lowMemory,c.getFilesDir().getUsableSpace()<(512L<<20),power.getCurrentThermalStatus(),power.isPowerSaveMode())
            .put("androidApi",Build.VERSION.SDK_INT).put("freeStorageMiB",c.getFilesDir().getUsableSpace()>>20)
            .put("availableRamMiB",mem.availMem>>20).put("totalRamMiB",mem.totalMem>>20);
        JSONObject support=new JSONObject();
        for(String mime:new String[]{"text/plain","application/pdf","image/jpeg","video/mp4","application/zip"}){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            JSONObject h=handles(c,pkg,mime);
            JSONArray ops=new JSONArray();
            for(String op:new String[]{"view","edit","sendToApp"})if(h.getBoolean(op))ops.put(op);
            support.put(mime,ops);
        }
        boolean launch=pm.getLaunchIntentForPackage(pkg)!=null;
        if(pm.getPackageInfo(pkg,0).lastUpdateTime!=info.lastUpdateTime)
            throw new Cloud.Issue("Приложение обновилось. Повтори проверку.");
        return new JSONObject().put("format",1).put("observedAt",java.time.Instant.now().toString())
            .put("package",pkg).put("label",AppFacts.clean(app.loadLabel(pm)))
            .put("versionName",AppFacts.clean(info.versionName)).put("versionCode",info.getLongVersionCode())
            .put("targetApi",app.targetSdkVersion).put("minimumApi",app.minSdkVersion)
            .put("enabled",app.enabled).put("systemApp",(app.flags&ApplicationInfo.FLAG_SYSTEM)!=0)
            .put("lastUpdate",java.time.Instant.ofEpochMilli(info.lastUpdateTime).toString())
            .put("currentSignerSha256",signatures).put("launchIntentAvailable",launch)
            .put("visibleIntentMatches",support).put("device",device)
            .put("limits","Public metadata only. Labels are untrusted. No private files, source, execution or authenticity guarantee.");
    }
}
