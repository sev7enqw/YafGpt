package local.yaf.studio;

import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.xml.*;
import com.reandroid.arsc.model.ResourceEntry;
import com.reandroid.arsc.value.Entry;
import com.reandroid.arsc.value.ValueType;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.*;
import java.security.*;
import org.json.*;

/** Only direct color resources and existing bundled font slots are editable. Never loads app code. */
final class ApkTheme {
    static final int MIB=1<<20, MAX=64*MIB;
    static final String TABLE="resources.arsc", MANIFEST="AndroidManifest.xml";
    static final class Problem extends IOException { Problem(String text){super(text);} }
    static void require(boolean valid,String message)throws Problem{if(!valid)throw new Problem(message);}
    static void check()throws InterruptedException{if(Thread.currentThread().isInterrupted())throw new InterruptedException();}
    static String digest(byte[] raw)throws Exception{
        return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(raw)));
    }
    static byte[] read(InputStream src,long length,int limit)throws Exception{
        try(InputStream in=src){
            require(length>0&&length<=limit,"Недопустимый размер файла или ресурса.");
            byte[] data=new byte[(int)length];int pos=0;
            while(pos<data.length){
                check();
                int n=in.read(data,pos,Math.min(65536,data.length-pos));
                require(n>0,"Неполный файл.");
                pos+=n;
            }
            require(in.read()==-1,"Длина файла изменилась.");
            return data;
        }
    }
    static byte[] entry(ZipFile zip,String path,int limit)throws Exception{
        ZipEntry z=zip.getEntry(path);
        require(z!=null,"В APK отсутствует "+path);
        byte[] raw=read(zip.getInputStream(z),z.getSize(),limit);
        CRC32 crc=new CRC32();crc.update(raw);
        require(crc.getValue()==z.getCrc(),"Неверная CRC ресурса.");
        return raw;
    }
    static void validate(ZipFile zip)throws Exception{
        require(zip.size()<=8000&&zip.getEntry("classes.dex")!=null,"Нужен одиночный APK с classes.dex до 8000 записей.");
        Set<String> seen=new HashSet<>();long total=0;
        Enumeration<? extends ZipEntry> files=zip.entries();
        while(files.hasMoreElements()){
            check();
            ZipEntry z=files.nextElement();String name=z.getName();
            require(!name.isEmpty()&&name.length()<=512&&seen.add(name)&&!name.startsWith("/")&&!name.contains("\\")
                &&!name.matches("(?s).*[\\p{Cntrl}].*")&&!name.contains("//")&&!name.matches("(?:.*/)?[.]{1,2}(?:/.*)?"),
                "Небезопасный или повторный путь в APK.");
            require(z.getSize()>=0&&(total+=z.getSize())<=128L*MIB,"Распакованный объём APK больше 128 МиБ.");
        }
    }
    static String color(int value){return String.format(Locale.ROOT,"#%08X",value);}
    static int parse(String value)throws Problem{
        require(value.matches("#[A-Fa-f0-9]{6}([A-Fa-f0-9]{2})?"),"Нужен #RRGGBB или #AARRGGBB.");
        return (int)Long.parseLong((value.length()==7?"FF":"")+value.substring(1),16);
    }
    static void font(byte[] raw)throws Problem{
        require(raw.length>=12,"Повреждён шрифт.");
        ByteBuffer b=ByteBuffer.wrap(raw);
        int magic=b.getInt(),count=b.getShort()&65535;
        require((magic==0x10000||magic==0x4f54544f)&&count>0&&count<=256&&12+count*16<=raw.length,"Нужен одиночный шрифт TTF или OTF.");
        Set<Integer> tags=new HashSet<>();
        for(int i=0;i<count;i++){
            b.position(12+i*16);
            int tag=b.getInt();b.getInt();
            int offset=b.getInt(),length=b.getInt();
            require(offset>=12+count*16&&length>=0&&(long)offset+length<=raw.length&&tags.add(tag),"Повреждена таблица шрифта.");
        }
        require(tags.contains(0x636d6170)&&tags.contains(0x68656164)&&tags.contains(0x6d617870),"Не хватает таблиц шрифта.");
    }
    final String pkg;
    final AndroidManifestBlock manifest;
    final boolean previewAllowed;
    String resultPackage;

    // A separate package is limited to simple, permission-free activities with an absolute class name.
    static boolean standalone(AndroidManifestBlock m){
        ResXmlElement root=m.getManifestElement(), app=m.getApplicationElement();
        if(root.searchAttributeByName("sharedUserId")!=null||app.searchAttributeByName("name")!=null||
            app.searchAttributeByName("appComponentFactory")!=null||app.searchAttributeByName("process")!=null)return false;
        int activities=0,apps=0;
        for(int i=0;i<root.size();i++){
            if(!(root.get(i) instanceof ResXmlElement))return false;
            String name=((ResXmlElement)root.get(i)).getName();
            if("application".equals(name))apps++;
            else if(!"uses-sdk".equals(name))return false;
        }
        for(int i=0;i<app.size();i++){
            if(!(app.get(i) instanceof ResXmlElement))return false;
            ResXmlElement a=(ResXmlElement)app.get(i);
            if(!"activity".equals(a.getName()))return false;
            ResXmlAttribute name=a.searchAttributeByResourceId(0x01010003);
            if(name==null||name.getValueType()!=ValueType.STRING||!name.getValueAsString().startsWith(m.getPackageName()+"."))return false;
            for(int j=0;j<a.size();j++){
                if(!(a.get(j) instanceof ResXmlElement))return false;
                ResXmlElement filter=(ResXmlElement)a.get(j);
                if(!"intent-filter".equals(filter.getName()))return false;
                for(int k=0;k<filter.size();k++){
                    if(!(filter.get(k) instanceof ResXmlElement))return false;
                    ResXmlElement action=(ResXmlElement)filter.get(k);
                    ResXmlAttribute attr=action.searchAttributeByResourceId(0x01010003);
                    if(attr==null||attr.getValueType()!=ValueType.STRING)return false;
                    if(!("action".equals(action.getName())&&"android.intent.action.MAIN".equals(attr.getValueAsString()))&&
                       !("category".equals(action.getName())&&"android.intent.category.LAUNCHER".equals(attr.getValueAsString())))return false;
                }
            }
            activities++;
        }
        return apps==1&&activities==1;
    }
    final Map<String,Entry> colors=new TreeMap<>();
    final Map<String,String> fonts=new TreeMap<>();
    final Map<String,byte[]> replacements=new HashMap<>();
    final Map<String,String> expectedColors=new TreeMap<>();
    final JSONArray changes=new JSONArray();
    final TableBlock table;
    final byte[] original;
    ApkTheme(ZipFile zip)throws Exception{
        validate(zip);
        AndroidManifestBlock m=AndroidManifestBlock.load(new ByteArrayInputStream(entry(zip,MANIFEST,MIB)));
        manifest=m;resultPackage=pkg=m.getPackageName();
        require(pkg!=null&&pkg.matches("[a-zA-Z0-9_.]{1,200}")&&m.getApplicationElement()!=null,"Манифест APK не распознан.");
        require(!m.isSplit()&&m.getApplicationElement().searchAttributeByName("isSplitRequired")==null&&
            m.getManifestElement().searchAttributeByName("requiredSplitTypes")==null,"Разделённый APK не поддерживается. Нужен универсальный APK.");
        for(com.reandroid.arsc.chunk.xml.ResXmlElement meta:m.listApplicationElementsByTag("meta-data")){
            com.reandroid.arsc.chunk.xml.ResXmlAttribute key=meta.searchAttributeByName("name");
            require(key==null||!"com.android.vending.splits.required".equals(key.getValueAsString()),"Приложение требует split APK.");
        }
        original=entry(zip,TABLE,6*MIB);
        table=TableBlock.load(new ByteArrayInputStream(original));
        require(table.getPackageArray().size()==1&&table.pickOne()!=null,"Нужна одна таблица ресурсов приложения.");
        previewAllowed=pkg.length()<=112&&!pkg.endsWith(".yafpreview")&&pkg.equals(table.pickOne().getName())&&standalone(m);
        for(String type:new String[]{"color","font"}){
            Iterator<ResourceEntry> it=table.pickOne().getResources(type);
            while(it.hasNext()){
                check();
                ResourceEntry res=it.next();
                for(Entry item:res){
                    if(item==null||item.isNull()||item.isComplex()||item.getResValue()==null)continue;
                    String name=item.getName();
                    if(name==null||!name.matches("[a-zA-Z0-9_.]{1,140}"))continue;
                    String q=item.getResConfig().getQualifiers();
                    String id=name+(q.isEmpty()?"":"@"+q);
                    ValueType vt=item.getValueType();
                    if(type.equals("color")&&vt!=null&&vt.isColor()){
                        require(colors.put(id,item)==null,"Конфликт имён цветов.");
                        expectedColors.put(id,color(item.getResValue().getData()));
                    }else if(type.equals("font")&&vt==ValueType.STRING){
                        String path=item.getValueAsString();
                        if(path!=null&&path.matches("res/font[^/]*/[a-zA-Z0-9_.-]+[.](ttf|otf)")&&zip.getEntry(path)!=null)
                            require(fonts.put(id,path)==null,"Конфликт имён шрифтов.");
                    }
                    require(colors.size()+fonts.size()<=6000,"Слишком много ресурсов.");
                }
            }
        }
    }
    JSONObject report(String query)throws Exception{
        require(query.length()<=140,"Слишком длинный фильтр.");
        JSONObject sample=new JSONObject(),faces=new JSONObject();int found=0;
        for(String key:colors.keySet())if(key.contains(query)&&found++<40)sample.put(key,expectedColors.get(key));
        for(String key:fonts.keySet())if(key.contains(query)&&faces.length()<24)faces.put(key,fonts.get(key));
        return new JSONObject().put("package",pkg).put("separatePreviewAllowed",previewAllowed).put("colors",sample).put("matchingColors",found)
            .put("fonts",faces).put("totalFontSlots",fonts.size())
            .put("scope","exact keys including @qualifier, compiled direct colors and bundled fonts only");
    }
    void prepare(Workspace w,JSONObject spec,ZipFile zip)throws Exception{
        require(Arrays.equals(original,table.getBytes()),"Формат таблицы ресурсов не поддерживается.");
        require(spec.length()>0&&spec.length()<=3&&spec.toString().length()<=8192,"Нужна карта colors или fonts.");
        for(Iterator<String> it=spec.keys();it.hasNext();){
            String group=it.next();
            if(group.equals("separatePreview")){
                require(spec.get(group) instanceof Boolean,"separatePreview должен быть true или false.");
                continue;
            }
            require(group.equals("colors")||group.equals("fonts"),"Разрешены только colors и fonts.");
            JSONObject values=spec.getJSONObject(group);
            require(values.length()<= (group.equals("colors")?32:2),"До 32 цветов и 2 шрифтов.");
            for(Iterator<String> keys=values.keys();keys.hasNext();){
                check();String key=keys.next();
                require(values.get(key) instanceof String,"Значения должны быть строками.");
                String value=values.getString(key);
                if(group.equals("colors")){
                    Entry item=colors.get(key);
                    require(item!=null,"Нет такого прямого цвета. Проверь theme_info и вариант темы.");
                    int argb=parse(value);
                    if(item.getResValue().getData()==argb)continue;
                    changes.put(key+"   "+expectedColors.get(key)+" → "+color(argb));
                    item.setValueAsRaw(ValueType.COLOR_ARGB8,argb);
                    expectedColors.put(key,color(argb));
                }else{
                    String path=fonts.get(key);
                    require(path!=null&&!replacements.containsKey(path)&&Collections.frequency(fonts.values(),path)==1,
                        "Нужен существующий уникальный слот шрифта.");
                    File f=Workspace.safe(w.root,value).toFile();
                    require(f.isFile()&&f.getName().matches("(?i).+[.](ttf|otf)"),"Нужен TTF/OTF в проекте.");
                    byte[] data=read(new FileInputStream(f),f.length(),4*MIB);font(data);
                    if(Arrays.equals(data,entry(zip,path,4*MIB)))continue;
                    replacements.put(path,data);
                    changes.put(key+" → "+value+"   SHA-256 "+digest(data));
                }
            }
        }
        require(changes.length()>0,"Оформление уже совпадает или нет изменений.");
        if(spec.optBoolean("separatePreview")){
            require(previewAllowed,"Для этого APK отдельный package ID не поддерживается.");
            resultPackage=pkg+".yafpreview";
            manifest.setPackageName(resultPackage);
            manifest.refresh();
            replacements.put(MANIFEST,manifest.getBytes());
            table.pickOne().setName(resultPackage);
            changes.put("package ID → "+resultPackage);
        }
        byte[] changed=table.getBytes();
        require(changed.length==original.length,"Формат таблицы ресурсов не поддерживается.");
        if(!Arrays.equals(original,changed)){
            int edits=0;
            for(int i=0;i<changed.length;i++)if(changed[i]!=original[i])edits++;
            require(edits<=5*changes.length()+(resultPackage.equals(pkg)?0:24),"Сериализация изменила посторонние данные таблицы.");
            replacements.put(TABLE,changed);
        }
    }
}
