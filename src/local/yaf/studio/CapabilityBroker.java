package local.yaf.studio;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class CapabilityBroker {
    final Engine e;
    final Set<String> task=new HashSet<>();
    CapabilityBroker(Engine e){this.e=e;}
    void scope()throws Exception{
        e.guard();
        if(!e.job.scope.equals(e.prefs.getString("tree","")) ||
           !e.job.project.equals(e.prefs.getString("project","Studio")))throw new Cloud.Issue("Рабочая область изменилась.");
    }
    boolean input(String tool,String path)throws Exception{
        scope();
        if(!e.job.work.isEmpty()||!AutoPolicy.input(e.prefs.getInt("policy",1),e.remote,
             e.prefs.getBoolean("allow/projectContext",false),e.job.scope,
             e.prefs.getString("allow/inputTree/"+e.job.project,""),tool,path))return false;
        for(android.content.UriPermission grant:e.getContentResolver().getPersistedUriPermissions())
            if(grant.isReadPermission()&&e.job.scope.equals(grant.getUri().toString()))return true;
        return false;
    }
    void approve(String op,String args,boolean write,boolean sensitive)throws Exception{
        scope();
        int mode=e.prefs.getInt("policy",1);
        if(mode==0 && write)throw new Cloud.Issue("Режим чтения запрещает запись.");
        String key="allow/v2/"+Cloud.enc(MessageDigest.getInstance("SHA-256").digest(
            (e.job.scope+"\0"+e.job.project+"\0"+op+"\0"+args).getBytes(StandardCharsets.UTF_8)));
        boolean strict=sensitive||e.remote;
        if(!strict&&(mode==2||mode==0||task.contains(key)||e.prefs.getLong(key,0)>System.currentTimeMillis()))return;
        String decision=e.waitFor((e.remote?"Telegram • ":"")+"#"+e.job.id+" • "+e.job.project+"\n"+op+"\n"+args,true,strict?"#once":op+" "+args);
        scope();
        if(!strict&&decision.equals("always"))e.prefs.edit().putLong(key,System.currentTimeMillis()+2592000000L).apply();
        else if(!strict&&decision.equals("task"))task.add(key);
        else if(!decision.equals("once"))throw new Cloud.Issue("Действие отклонено.");
    }
}
