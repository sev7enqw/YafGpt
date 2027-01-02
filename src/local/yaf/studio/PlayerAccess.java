package local.yaf.studio;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.media.session.*;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import java.util.*;
import org.json.*;

/**
 * Android grants access to active media sessions via an enabled listener.
 * No notification callbacks, reads, storage or forwarding.
 */
public final class PlayerAccess extends NotificationListenerService {
    private static final String ENABLED="mediaSessionEnabled";
    private static String key(String project){return "allow/player/"+project;}
    private static ComponentName component(Context c){return new ComponentName(c,PlayerAccess.class);}
    static boolean granted(Context c){
        return c.getSharedPreferences("studio",0).getBoolean(ENABLED,false)&&
            c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(component(c));
    }
    private static void settings(Desk d){
        try{d.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
        catch(ActivityNotFoundException ex){d.toast("Открой системные настройки доступа к уведомлениям.");}
    }
    static void configure(Desk d){
        String project=d.prefs.getString("project","Studio");
        boolean enabled=d.prefs.getBoolean(ENABLED,false);
        String selected=d.prefs.getString(key(project),"").split(":",2)[0];
        String status=selected.isEmpty()?"Плеер не выбран":selected;
        AlertDialog.Builder b=new AlertDialog.Builder(d).setTitle("Медиасессии · "+project)
            .setMessage(status+"\n\nAndroid требует доступ к уведомлениям. Он может давать возможность читать и отклонять уведомления, включая личные сообщения. Studio не обрабатывает их содержимое.\n\nПосле выдачи доступа запусти воспроизведение и выбери здесь один плеер. В расширенном режиме агент сможет менять воспроизведение без повторного вопроса. В модель по согласованию передаются пакет, состояние и позиция, без названия записи.")
            .setNegativeButton("Закрыть",null);
        if(granted(d))b.setPositiveButton("Выбрать плеер",(dialog,i)->choose(d,project));
        else b.setPositiveButton("Настройки Android",(dialog,i)->{
            d.getPackageManager().setComponentEnabledSetting(component(d),PackageManager.COMPONENT_ENABLED_STATE_ENABLED,PackageManager.DONT_KILL_APP);
            d.prefs.edit().putBoolean(ENABLED,true).remove(key(project)).apply();
            settings(d);
        });
        if(enabled)b.setNeutralButton("Отключить",(dialog,i)->{
            SharedPreferences.Editor edit=d.prefs.edit().remove(ENABLED);
            for(String k:d.prefs.getAll().keySet())if(k.startsWith("allow/player/")||k.startsWith("allow/playerStatus/"))edit.remove(k);
            edit.apply();
            d.getPackageManager().setComponentEnabledSetting(component(d),PackageManager.COMPONENT_ENABLED_STATE_DISABLED,PackageManager.DONT_KILL_APP);
            d.toast("Управление отключено. Проверь отзыв системного доступа в настройках уведомлений.");
            settings(d);
        });
        b.show();
    }
    static boolean selected(Engine e,String pkg){
        if(e.remote||!e.job.work.isEmpty()||pkg.isEmpty())return false;
        try{
            return granted(e)&&identity(e,pkg).equals(e.prefs.getString(key(e.job.project),""));
        }catch(SecurityException|PackageManager.NameNotFoundException ex){return false;}
    }
    static boolean mayShare(Engine e,String pkg){
        return e.prefs.getInt("policy",1)==2&&e.prefs.getBoolean("allow/projectContext",false)&&
            e.prefs.getBoolean("allow/playerStatus/"+e.job.project,false)&&selected(e,pkg);
    }
    static void bind(Desk d,String project,String pin,boolean share){
        if(!project.equals(d.prefs.getString("project","Studio"))||!granted(d))return;
        d.prefs.edit().putString(key(project),pin).putBoolean("allow/playerStatus/"+project,share).apply();
        d.toast("Разрешено • "+pin.split(":",2)[0]);
    }
    static String identity(Context c,String pkg)throws PackageManager.NameNotFoundException{
        PackageInfo info=c.getPackageManager().getPackageInfo(pkg,0);
        return pkg+":"+info.applicationInfo.uid+":"+info.firstInstallTime+":"+info.lastUpdateTime;
    }
    private static List<MediaController> active(Context c){
        return c.getSystemService(MediaSessionManager.class).getActiveSessions(component(c));
    }
    private static boolean local(MediaController item){
        MediaController.PlaybackInfo info=item.getPlaybackInfo();
        return info!=null&&info.getPlaybackType()==MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL;
    }
    private static void choose(Desk d,String project){
        try{
            ArrayList<String> labels=new ArrayList<>(),pins=new ArrayList<>();
            for(MediaController item:active(d)){
                if(!local(item)||item.getPlaybackState()==null)continue;
                String pkg=item.getPackageName();
                try{
                    String pin=identity(d,pkg);
                    if(pins.contains(pin))continue;
                    pins.add(pin);labels.add(pkg);
                }catch(PackageManager.NameNotFoundException ignored){}
            }
            if(labels.isEmpty()){d.toast("Нет видимых локальных плееров. Сначала включи воспроизведение.");return;}
            new AlertDialog.Builder(d).setTitle("Разрешить управление одним плеером")
                .setItems(labels.toArray(new String[0]),(dialog,i)->{
                    if(!project.equals(d.prefs.getString("project","Studio"))||!granted(d))return;
                    String pin=pins.get(i);
                    if(d.prefs.getInt("policy",1)!=2||!d.prefs.getBoolean("allow/projectContext",false)){
                        bind(d,project,pin,false);return;
                    }
                    new AlertDialog.Builder(d).setTitle(labels.get(i))
                        .setMessage("В Auto можно передавать OpenAI пакет, состояние, позицию и команды этого плеера в ответ на обращения агента. Название трека и уведомления не передаются. Выбор действует до смены плеера или сброса доступа проекта.")
                        .setPositiveButton("Разрешить в Auto",(v,n)->bind(d,project,pin,true))
                        .setNeutralButton("Спрашивать",(v,n)->bind(d,project,pin,false))
                        .setNegativeButton("Отмена",null).show();
                }).show();
        }catch(SecurityException ex){d.toast("Android не разрешил доступ к медиасессиям.");}
    }
    private static MediaController find(Engine e)throws Exception{
        e.broker.scope();
        String pin=e.prefs.getString(key(e.job.project),"");
        if(!granted(e)||pin.isEmpty())throw new Cloud.Issue("Выбери плеер в настройках Studio → Медиасессии.");
        String pkg=pin.split(":",2)[0];
        if(!identity(e,pkg).equals(pin))throw new Cloud.Issue("Плеер обновлён. Выбери его заново.");
        MediaController match=null;
        for(MediaController item:active(e))if(pkg.equals(item.getPackageName())&&local(item)&&item.getPlaybackState()!=null){
            if(match!=null)throw new Cloud.Issue("У плеера несколько медиасессий. Управление остановлено.");
            match=item;
        }
        if(match==null)throw new Cloud.Issue("У выбранного плеера нет активной локальной медиасессии.");
        return match;
    }
    static String available(Engine e)throws InterruptedException{
        try{return find(e).getPackageName();}
        catch(InterruptedException stopped){throw stopped;}
        catch(Exception unavailable){return "";}
    }
    static Playback.State read(MediaController c)throws Cloud.Issue{
        PlaybackState s=c.getPlaybackState();
        if(s==null)throw new Cloud.Issue("Медиасессия закрылась.");
        long a=s.getActions();
        int flags=((a&PlaybackState.ACTION_PLAY)!=0?Playback.PLAY:0)|
            ((a&PlaybackState.ACTION_PAUSE)!=0?Playback.PAUSE:0)|
            ((a&PlaybackState.ACTION_SEEK_TO)!=0?Playback.SEEK:0);
        String state=s.getState()==PlaybackState.STATE_PLAYING?"playing":s.getState()==PlaybackState.STATE_PAUSED?"paused":"other";
        long[] ids=null;
        if((a&PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM)!=0){
            List<MediaSession.QueueItem> queue=c.getQueue();
            if(queue!=null&&queue.size()<=1000){
                ids=new long[queue.size()];
                for(int i=0;i<ids.length;i++)ids[i]=queue.get(i)==null?-1:queue.get(i).getQueueId();
            }
        }
        return new Playback.State(state,s.getPosition(),flags,s.getActiveQueueItemId(),ids);
    }
    static String invoke(Engine e,String pkg,String action)throws Exception{
        if(e.remote||!e.job.work.isEmpty())throw new Cloud.Issue("Только локальный проект.");
        try{
            MediaController target=find(e);
            boolean write=!action.isEmpty();
            Playback.State state;boolean sent=false;
            if(write){
                if(!target.getPackageName().equals(pkg))throw new Cloud.Issue("Запрошенный пакет не выбран владельцем.");
                Playback.Command cmd=new Playback.Command(action);
                e.broker.approve("Управление плеером",pkg+" • "+action,true,e.prefs.getInt("policy",1)!=2);
                int mode=e.prefs.getInt("policy",1);
                Playback.Verified checked=Playback.execute(cmd,new Playback.Port(){
                    MediaController current()throws Exception{
                        MediaController live=find(e);
                        if(mode==0||mode!=e.prefs.getInt("policy",1)||!target.getSessionToken().equals(live.getSessionToken()))
                            throw new Cloud.Issue("Изменилась сессия или режим доступа.");
                        return live;
                    }
                    public Playback.State read()throws Exception{return PlayerAccess.read(current());}
                    public void dispatch(int what,long ms)throws Exception{
                        MediaController live=current();
                        if(cmd.queue()){
                            Playback.State now=PlayerAccess.read(live);
                            if((what==Playback.NEXT?now.next:now.previous)!=ms)
                                throw new Cloud.Issue("Очередь уже изменилась.");
                        }
                        MediaController.TransportControls controls=live.getTransportControls();
                        e.store.begin(e.job.id,"playback "+pkg+" "+action);
                        e.guard();
                        if(what==Playback.PLAY)controls.play();
                        else if(what==Playback.PAUSE)controls.pause();
                        else if(cmd.queue())controls.skipToQueueItem(ms);
                        else controls.seekTo(ms);
                    }
                    public void waitForUpdate()throws Exception{Thread.sleep(150);e.guard();}
                });
                state=checked.state;sent=checked.sent;
            }else state=read(target);
            JSONArray controls=new JSONArray();
            if((state.capabilities&Playback.PLAY)!=0)controls.put("play");
            if((state.capabilities&Playback.PAUSE)!=0)controls.put("pause");
            if((state.capabilities&Playback.NEXT)!=0)controls.put("next");
            if((state.capabilities&Playback.PREVIOUS)!=0)controls.put("previous");
            if((state.capabilities&Playback.SEEK)!=0&&state.position>=0)controls.put("seek SECONDS");
            return new JSONObject().put("package",target.getPackageName()).put("state",state.state)
                .put("reportedPositionMs",state.position).put("controls",controls).put("sent",sent).put("verified",write)
                .put("verifiedCommand",action).toString();
        }catch(SecurityException|PackageManager.NameNotFoundException ex){throw new Cloud.Issue("Нет доступа к локальному плееру. Проверь подключение.");}
        catch(Cloud.Issue ex){throw ex;}
        catch(java.io.IOException ex){throw new Cloud.Issue(ex.getMessage());}
    }
}
