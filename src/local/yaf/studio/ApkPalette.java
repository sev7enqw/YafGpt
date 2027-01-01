package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Fixed-width edits to literal colors only. Offsets follow androidfw/ResourceTypes.h. */
final class ApkPalette {
    static final String TABLE="resources.arsc";
    static final class Color {
        final String name,mode;
        final int offset,original;
        Color(String name,String mode,int offset,int value){
            this.name=name;this.mode=mode;this.offset=offset;this.original=value;
        }
    }
    final byte[] data;
    final SortedMap<String,Integer> layouts=new TreeMap<>();
    final List<Color> colors=new ArrayList<>();
    private final Set<Integer> locations=new HashSet<>();
    private int budget=500000;
    private static void valid(boolean ok)throws IOException{
        if(!ok)throw new IOException("Повреждённая или неподдерживаемая таблица ресурсов");
    }
    private int u8(int p){return data[p]&255;}
    private int u16(int p){return u8(p)|(u8(p+1)<<8);}
    private int i32(int p){return u16(p)|(u16(p+2)<<16);}
    private int end(int p,int limit)throws IOException{
        valid(p>=0&&p<=limit-8&&u16(p+2)>=8);
        int size=i32(p+4);
        valid(size>=u16(p+2)&&size<=limit-p);
        return p+size;
    }
    private String string(int pool,int index,int limit)throws IOException{
        int stop=end(pool,limit),base=pool+u16(pool+2);
        valid(u16(pool)==1&&base>=pool+28&&index>=0&&index<i32(pool+8)&&index<(stop-base)/4);
        int start=i32(pool+20),delta=i32(base+index*4);
        valid(start>=28&&start<stop-pool&&delta>=0&&delta<stop-pool-start);
        int p=pool+start+delta;
        if((i32(pool+16)&256)!=0){
            p+=(u8(p)&128)!=0?2:1;
            valid(p<stop);
            int n=u8(p++);
            if(n>127){valid(p<stop);n=((n&127)<<8)|u8(p++);}
            valid(n<=512&&n<=stop-p);
            return new String(data,p,n,StandardCharsets.UTF_8);
        }
        valid(p<=stop-2);
        int n=u16(p);
        valid(n<=512&&n*2<=stop-p-2);
        return new String(data,p+2,n*2,StandardCharsets.UTF_16LE);
    }
    ApkPalette(byte[] bytes)throws IOException{
        data=bytes;
        int stop=end(0,data.length);
        valid(u16(0)==2&&stop==data.length&&u16(2)>=12);
        for(int p=u16(2);p<stop;){
            Workspace.check();
            int next=end(p,stop);
            if(u16(p)==0x200){
                valid(u16(p+2)>=284);
                if(i32(p+8)==0x7f){
                    int types=i32(p+268),keys=i32(p+276);
                    valid(types>=u16(p+2)&&types<next-p&&keys>=u16(p+2)&&keys<next-p);
                    for(int t=p+u16(p+2);t<next;){
                        Workspace.check();
                        int last=end(t,next);
                        if(u16(t)==0x201){
                            valid(u16(t+2)>=24);
                            String type=string(p+types,u8(t+8)-1,next);
                            if(type.equals("color")||type.equals("layout"))scan(t,last,p+keys,next,type.equals("layout"));
                        }
                        t=last;
                    }
                }
            }
            p=next;
        }
    }
    private void scan(int t,int stop,int keys,int limit,boolean layout)throws IOException{
        int flags=u8(t+9),count=i32(t+12),start=i32(t+16),map=t+u16(t+2);
        int stride=(flags&2)!=0?2:4;
        valid(flags<=2&&count>=0&&count<=budget&&start>=map-t&&start<=stop-t&&count<=(start-(map-t))/stride);
        budget-=count;
        int config=i32(t+20);
        valid(config>=4&&config<=u16(t+2)-20);
        int night=config>=32?u8(t+49)&48:0;
        String mode=night==32?"night":night==16?"day":"default";
        for(int i=0;i<count;i++){
            int at=map+i*stride,delta;
            if(flags==1)delta=u16(at+2)*4;
            else if(flags==2){if(u16(at)==65535)continue;delta=u16(at)*4;}
            else{delta=i32(at);if(delta==-1)continue;}
            valid(delta>=0&&(delta&3)==0&&delta<=stop-t-start-8);
            int e=t+start+delta,f=u16(e+2);
            if((f&1)!=0)continue;
            boolean compact=(f&8)!=0;
            int value=compact?e:e+u16(e);
            valid(compact||(value>=e+8&&value<=stop-8&&u16(value)==8));
            int kind=u8(value+3);
            if(layout?kind!=3:kind<28||kind>31)continue;
            String name=string(keys,compact?u16(e):i32(e+4),limit);
            if(!name.matches("[a-zA-Z0-9._]{1,160}"))continue;
            if(layout){
                int index=flags==1?u16(at):i;
                valid(index<=65535&&layouts.size()<30000);
                layouts.put(name,0x7f000000|(u8(t+8)<<16)|index);
                continue;
            }
            valid(colors.size()<30000);
            if(locations.add(value+4))colors.add(new Color(name,mode,value+4,i32(value+4)));
        }
    }
    static ApkPalette read(ZipFile zip)throws IOException{
        ZipEntry entry=zip.getEntry(TABLE);
        if(entry==null)throw new IOException("Нет таблицы ресурсов");
        byte[] bytes;
        try(InputStream in=zip.getInputStream(entry)){bytes=ApkResources.read(in,entry.getSize());}
        CRC32 crc=new CRC32();crc.update(bytes);
        valid(crc.getValue()==entry.getCrc());
        return new ApkPalette(bytes);
    }
    static String hex(int value){return String.format(Locale.ROOT,"#%08X",value);}
    JSONObject page(String query,int offset)throws Exception{
        valid(offset>=0&&query.length()<=160);
        String filter=query.toLowerCase(Locale.ROOT);
        int count=0;
        JSONArray list=new JSONArray();
        for(Color c:colors){
            if(!c.name.toLowerCase(Locale.ROOT).contains(filter))continue;
            if(count++>=offset&&list.length()<32)list.put(new JSONObject().put("name",c.name)
                .put("mode",c.mode).put("argb",hex(c.original)));
        }
        return new JSONObject().put("colors",list).put("matches",count)
            .put("next",offset<count-list.length()?offset+list.length():-1);
    }
    JSONArray apply(JSONArray changes)throws Exception{
        if(changes.length()<1||changes.length()>48)throw new IOException("Нужно от 1 до 48 цветов");
        Map<Integer,Integer> updates=new LinkedHashMap<>();
        JSONArray report=new JSONArray();
        for(int i=0;i<changes.length();i++){
            JSONObject row=changes.getJSONObject(i);
            String name=row.getString("name"),mode=row.getString("mode"),from=row.getString("from"),to=row.getString("to");
            if(row.length()!=4||!mode.matches("default|day|night")||!from.matches("#[a-fA-F0-9]{8}")||
                !to.matches("#[a-fA-F0-9]{6}"))throw new IOException("Проверь формат цветов и режим");
            int old=(int)Long.parseLong(from.substring(1),16);
            int replacement=(old&0xff000000)|Integer.parseInt(to.substring(1),16);
            if(old==replacement)throw new IOException("Цвет не изменился");
            int matches=0;
            for(Color c:colors)if(c.name.equals(name)&&c.mode.equals(mode)&&c.original==old){
                if(updates.put(c.offset,replacement)!=null)throw new IOException("Повтор цвета");
                matches++;
            }
            if(matches==0)throw new IOException("Нет такого цвета. Обнови палитру");
            report.put(new JSONObject().put("name",name).put("mode",mode).put("from",hex(old))
                .put("to",hex(replacement)).put("variants",matches));
        }
        for(Map.Entry<Integer,Integer> edit:updates.entrySet()){
            int pos=edit.getKey(),value=edit.getValue();
            // Normalize RGB4 / ARGB4 to full-width ARGB8 after editing.
            data[pos-1]=28;
            for(int i=0;i<4;i++)data[pos+i]=(byte)(value>>>(8*i));
        }
        ApkPalette check=new ApkPalette(data);
        valid(check.colors.size()==colors.size());
        for(Color c:check.colors)if(updates.containsKey(c.offset))valid(updates.remove(c.offset)==c.original);
        valid(updates.isEmpty());
        return report;
    }
}
