package local.yaf.studio;

import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract.*;
import java.io.IOException;
import java.time.*;
import java.util.*;
import org.json.*;

final class CalendarAccess {
    static final String READ="android.permission.READ_CALENDAR",WRITE="android.permission.WRITE_CALENDAR";
    static String key(String project){return "allow/calendar/"+project;}
    static final class Target {
        final long id;
        final boolean writable;
        final String label,pin;
        Target(Cursor c)throws Exception{
            id=c.getLong(0);
            label=AppFacts.clean(c.getString(1))+" • "+AppFacts.clean(c.getString(2));
            writable=c.getInt(4)>=Calendars.CAL_ACCESS_CONTRIBUTOR;
            String identity=new JSONArray().put(id).put(c.getString(2)).put(c.getString(3)).put(c.getString(1)).toString();
            pin=Cloud.enc(java.security.MessageDigest.getInstance("SHA-256").digest(identity.getBytes("UTF-8")));
        }
    }
    static List<Target> targets(Context context)throws Exception{
        List<Target> result=new ArrayList<>();
        String[] cols={Calendars._ID,Calendars.CALENDAR_DISPLAY_NAME,Calendars.ACCOUNT_NAME,Calendars.ACCOUNT_TYPE,Calendars.CALENDAR_ACCESS_LEVEL};
        try(ProviderIO.Rows data=ProviderIO.query(context,Calendars.CONTENT_URI,cols,
            Calendars.VISIBLE+"=1 AND "+Calendars.SYNC_EVENTS+"=1 AND "+Calendars.CALENDAR_ACCESS_LEVEL+">="+Calendars.CAL_ACCESS_READ,null)){
            Cursor c=data.cursor;
            if(c==null)throw new IOException();
            while(c.moveToNext()&&result.size()<100)result.add(new Target(c));
        }
        return result;
    }
    static void configure(Desk d){
        String project=d.prefs.getString("project","Studio");
        new AlertDialog.Builder(d).setTitle("Календарь · "+project)
            .setMessage("Выбери один календарь. Агент получает интервалы занятости без названий. В Auto с разрешённым контекстом они передаются OpenAI. Каждую новую запись нужно подтвердить. Календарь может синхронизироваться с другими людьми. Отключение в Studio не отзывает системные права.")
            .setPositiveButton("Выбрать",(v,n)->{
                if(d.checkSelfPermission(READ)!=0)d.requestPermissions(new String[]{READ},74);
                else choose(d,project);
            })
            .setNeutralButton("Разрешить запись",(v,n)->{
                if(d.checkSelfPermission(WRITE)!=0||d.checkSelfPermission(READ)!=0)d.requestPermissions(new String[]{READ,WRITE},74);
                else choose(d,project);
            })
            .setNegativeButton("Отключить",(v,n)->{d.prefs.edit().remove(key(project)).apply();d.toast("Связь отключена");}).show();
    }
    static void choose(Desk d,String project){
        new Thread(()->{
            try{
                List<Target> list=targets(d);
                String[] labels=new String[list.size()];
                for(int i=0;i<list.size();i++)labels[i]=list.get(i).label;
                d.runOnUiThread(()->{
                    if(Desk.visible!=d||d.isFinishing()||d.isDestroyed())return;
                    if(list.isEmpty()){d.toast("Нет доступных видимых календарей");return;}
                    new AlertDialog.Builder(d).setTitle("Календарь для "+project).setItems(labels,(v,i)->{
                        if(!project.equals(d.prefs.getString("project","Studio"))||d.checkSelfPermission(READ)!=0)return;
                        d.prefs.edit().putString(key(project),list.get(i).pin).apply();
                        d.toast("Подключён • "+labels[i]);
                    }).show();
                });
            }catch(Exception ex){d.runOnUiThread(()->d.toast("Календарь недоступен"));}
        },"CalendarPicker").start();
    }
    static Target selected(Engine e)throws Exception{
        if(e.remote||!e.job.work.isEmpty()||e.checkSelfPermission(READ)!=0)return null;
        String pin=e.prefs.getString(key(e.job.project),"");
        if(!pin.isEmpty())for(Target item:targets(e))if(item.pin.equals(pin))return item;
        return null;
    }
    static boolean writable(Engine e,Target t){
        return t!=null&&t.writable&&e.checkSelfPermission(WRITE)==0&&e.prefs.getInt("policy",1)!=0;
    }
    static List<Agenda.Slot> slots(Engine e,Target t,Agenda.Slot range,ZoneId zone)throws Exception{
        Uri.Builder uri=Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(uri,range.start-86400000L);
        ContentUris.appendId(uri,range.end+86400000L);
        List<Agenda.Slot> rows=new ArrayList<>();
        try(ProviderIO.Rows data=ProviderIO.query(e,uri.build(),new String[]{Instances.BEGIN,Instances.END,Instances.ALL_DAY,Instances.STATUS,Instances.AVAILABILITY},
            Instances.CALENDAR_ID+"=?",new String[]{Long.toString(t.id)})){
            Cursor c=data.cursor;
            if(c==null||c.getCount()>1024)throw new IOException("Календарь недоступен или слишком много записей.");
            while(c.moveToNext()){
                e.guard();
                if(c.getInt(3)==Events.STATUS_CANCELED||c.getInt(4)==Events.AVAILABILITY_FREE)continue;
                if(c.isNull(0)||c.isNull(1))throw new IOException("Календарь не вернул время.");
                long a=c.getLong(0),b=c.getLong(1);
                if(c.getInt(2)!=0){
                    a=Instant.ofEpochMilli(a).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli();
                    b=Instant.ofEpochMilli(b).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli();
                }
                if(b>a)rows.add(new Agenda.Slot(a,b));
            }
        }
        return rows;
    }
    static String stamp(Engine e,Target t,long id,long start,long end,String title)throws Exception{
        String raw=new JSONArray().put(e.job.id).put(t.pin).put(id).put(start).put(end).put(title).toString();
        return Cloud.enc(java.security.MessageDigest.getInstance("SHA-256").digest(raw.getBytes("UTF-8")));
    }
    static boolean verify(Engine e,String token)throws InterruptedException{
        try{
            e.guard();
            if(!token.matches("[a-zA-Z0-9_-]{43}"))return false;
            long id=e.prefs.getLong("calendarReceipt/"+token,-1);
            if(id<=0)return false;
            Target t=selected(e);
            if(t==null)return false;
            try(ProviderIO.Rows data=ProviderIO.query(e,ContentUris.withAppendedId(Events.CONTENT_URI,id),
                    new String[]{Events.CALENDAR_ID,Events.DTSTART,Events.DTEND,Events.TITLE,Events.DELETED,Events.STATUS},null,null)){
                Cursor c=data.cursor;
                return c!=null&&c.moveToFirst()&&c.getLong(0)==t.id&&c.getInt(4)==0&&c.getInt(5)!=Events.STATUS_CANCELED&&
                    token.equals(stamp(e,t,id,c.getLong(1),c.getLong(2),c.getString(3)));
            }
        }catch(InterruptedException stopped){throw stopped;}
        catch(Exception unavailable){return false;}
    }
    static String invoke(Engine e,JSONObject args,boolean write)throws Exception{
        e.broker.scope();
        Target t=selected(e);
        if(t==null||write&&!writable(e,t))throw new Cloud.Issue("Подключи доступный календарь в настройках Studio и проверь права.");
        ZoneId zone=ZoneId.systemDefault();
        String from=args.getString("start"),to=args.getString("end");
        Agenda.Slot slot;
        try{slot=Agenda.window(from,to,zone,write);}
        catch(RuntimeException wrong){throw new Cloud.Issue("Нужны однозначные местные даты YYYY-MM-DDTHH:mm. Чтение до недели, событие до 24 ч.");}
        String title=write?args.getString("title"):"";
        if(write&&(title.trim().isEmpty()||title.length()>120||title.matches("(?s).*[\\p{C}\\p{Zl}\\p{Zp}].*")))throw new IllegalArgumentException();
        ContentResolver cr=e.getContentResolver();
        Agenda.Port port=new Agenda.Port(){
            public void guard()throws Exception{
                e.broker.scope();
                Target now=selected(e);
                if(now==null||!now.pin.equals(t.pin)||write&&!writable(e,now)||!zone.equals(ZoneId.systemDefault()))
                    throw new Cloud.Issue("Календарь, зона или доступ изменились.");
            }
            public List<Agenda.Slot> query(Agenda.Slot s)throws Exception{return slots(e,t,s,zone);}
            public void approve()throws Exception{
                e.broker.approve("Добавить событие в календарь? Возможна синхронизация.",t.label+"\n"+from+" — "+to+" • "+zone+"\n"+title,true,true);
            }
            public long insert()throws Exception{
                ContentValues fields=new ContentValues();
                fields.put(Events.CALENDAR_ID,t.id);fields.put(Events.DTSTART,slot.start);fields.put(Events.DTEND,slot.end);
                fields.put(Events.EVENT_TIMEZONE,zone.getId());fields.put(Events.TITLE,title);
                guard();
                try(ContentProviderClient provider=ProviderIO.connect(cr,Events.CONTENT_URI)){
                    guard();
                    e.store.begin(e.job.id,"calendar_add");
                    e.guard();
                    Uri uri=provider.insert(Events.CONTENT_URI,fields);
                    return uri==null?-1:ContentUris.parseId(uri);
                }
            }
            public boolean readBack(long id)throws Exception{
                try(ProviderIO.Rows data=ProviderIO.query(e,ContentUris.withAppendedId(Events.CONTENT_URI,id),
                    new String[]{Events.CALENDAR_ID,Events.DTSTART,Events.DTEND,Events.TITLE,Events.DELETED,Events.STATUS},null,null)){
                    Cursor c=data.cursor;
                    return c!=null&&c.moveToFirst()&&c.getLong(0)==t.id&&c.getLong(1)==slot.start&&c.getLong(2)==slot.end&&
                        title.equals(c.getString(3))&&c.getInt(4)==0&&c.getInt(5)!=Events.STATUS_CANCELED;
                }
            }
        };
        JSONObject out=new JSONObject().put("zone",zone.getId()).put("start",from).put("end",to);
        try{
            if(write){
                long id=Agenda.create(port,slot);
                String token=stamp(e,t,id,slot.start,slot.end,title);
                if(!e.prefs.edit().putLong("calendarReceipt/"+token,id).commit())
                    throw new Cloud.Issue("Запись создана, но подтверждение не сохранено. Не повторять.");
                e.receipt=token;
                return out.put("verified",true).put("scope","local calendar, sync unknown").toString();
            }
            e.broker.approve("Проверить занятость",from+" — "+to,false,false);
            port.guard();
            JSONArray busy=new JSONArray();
            for(Agenda.Slot s:Agenda.busy(slot,port.query(slot)))busy.put(new JSONArray()
                .put(Instant.ofEpochMilli(s.start).atZone(zone).toOffsetDateTime().toString())
                .put(Instant.ofEpochMilli(s.end).atZone(zone).toOffsetDateTime().toString()));
            port.guard();
            return out.put("busy",busy).put("scope","selected calendar only").toString();
        }catch(IOException ex){throw new Cloud.Issue(ex.getMessage());}
    }
}
