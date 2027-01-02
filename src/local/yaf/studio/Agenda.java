package local.yaf.studio;

import java.io.IOException;
import java.time.*;
import java.util.*;

/** One calendar, local wall clock. Reject ambiguous time instead of choosing a DST offset. */
final class Agenda {
    static final class Slot {
        final long start,end;
        Slot(long start,long end){
            if(end<=start)throw new IllegalArgumentException();
            this.start=start;this.end=end;
        }
        boolean overlaps(Slot other){return start<other.end&&end>other.start;}
        boolean same(Slot other){return other!=null&&start==other.start&&end==other.end;}
    }
    static long instant(String text,ZoneId zone){
        if(!text.matches("20[0-9]{2}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}"))throw new IllegalArgumentException();
        LocalDateTime time=LocalDateTime.parse(text);
        List<ZoneOffset> offsets=zone.getRules().getValidOffsets(time);
        if(offsets.size()!=1)throw new IllegalArgumentException();
        return time.toInstant(offsets.get(0)).toEpochMilli();
    }
    static Slot window(String from,String to,ZoneId zone,boolean write){
        Slot slot=new Slot(instant(from,zone),instant(to,zone));
        if(slot.end-slot.start>(write?24:169)*3600000L)throw new IllegalArgumentException();
        return slot;
    }
    static List<Slot> busy(Slot range,List<Slot> rows)throws IOException{
        if(rows.size()>1024)throw new IOException("Слишком много событий. Сократи интервал.");
        rows.sort(Comparator.comparingLong(x->x.start));
        List<Slot> result=new ArrayList<>();
        for(Slot row:rows){
            if(!range.overlaps(row))continue;
            long a=Math.max(range.start,row.start),b=Math.min(range.end,row.end);
            if(!result.isEmpty()&&result.get(result.size()-1).end>=a){
                Slot last=result.remove(result.size()-1);
                a=last.start;b=Math.max(b,last.end);
            }
            result.add(new Slot(a,b));
        }
        if(result.size()>80)throw new IOException("Больше 80 интервалов. Сократи период.");
        return result;
    }
    interface Port {
        void guard()throws Exception;
        List<Slot> query(Slot slot)throws Exception;
        void approve()throws Exception;
        long insert()throws Exception;
        boolean readBack(long id)throws Exception;
    }
    static void free(Port port,Slot slot)throws Exception{
        port.guard();
        if(!busy(slot,port.query(slot)).isEmpty())throw new IOException("Интервал занят. Проверь расписание.");
    }
    static long create(Port port,Slot slot)throws Exception{
        free(port,slot);
        port.approve();
        free(port,slot);
        long id=port.insert();
        port.guard();
        if(id<=0||!port.readBack(id))throw new IOException("Запись не подтверждена. Не повторяй автоматически.");
        return id;
    }
}
