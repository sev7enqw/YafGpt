package local.yaf.studio;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;
import java.nio.file.Files;

/** Project-only APK resource operations. Never execute, mount or unpack arbitrary entries. */
final class ApkResources {
    static final long MAX=128L<<20, ITEM=12L<<20, TOTAL=384L<<20;
    interface ImageCheck { void check(String ext,byte[] data)throws IOException; }

    private static void require(boolean valid,String message)throws IOException{
        if(!valid)throw new IOException(message);
    }
    private static String ext(String name){
        return name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
    }
    static boolean editable(String name){
        String lower=name.toLowerCase(Locale.ROOT);
        if(lower.endsWith(".9.png"))return false;
        return (name.startsWith("assets/")||name.startsWith("res/"))&&
            (ext(name).matches("png|jpg|jpeg|webp|ttf|otf")||
                name.startsWith("assets/")&&ext(name).matches("txt|css|json"));
    }
    private static boolean signature(String name){
        return name.toUpperCase(Locale.ROOT).matches("META-INF/(MANIFEST[.]MF|[^/]+[.](SF|RSA|DSA|EC)|SIG-[^/]+)");
    }
    static void validate(ZipFile zip)throws IOException{
        require(zip.size()<=30000,"Слишком много записей");
        ZipEntry manifest=zip.getEntry("AndroidManifest.xml");
        require(manifest!=null&&!manifest.isDirectory()&&manifest.getSize()>0,"Нет AndroidManifest.xml");
        Set<String> seen=new HashSet<>();
        long left=TOTAL;
        for(Enumeration<? extends ZipEntry> it=zip.entries();it.hasMoreElements();){
            Workspace.check();
            ZipEntry e=it.nextElement();
            String n=e.getName();
            require(!n.isEmpty()&&n.length()<=512&&!n.startsWith("/")&&!n.contains("//")&&
                !n.matches("(?s).*[\\\\:\\p{Cntrl}].*")&&!("/"+n+"/").contains("/../")&&
                !("/"+n+"/").contains("/./")&&seen.add(n),"Недопустимый путь или повтор записи");
            require(e.getSize()>=0&&e.getSize()<=left&&e.getCrc()>=0&&
                (e.getMethod()==ZipEntry.STORED||e.getMethod()==ZipEntry.DEFLATED),"Размер или метод сжатия");
            left-=e.getSize();
        }
    }
    static String list(ZipFile zip,String query,int offset)throws Exception{
        require(offset>=0&&query.length()<=200,"Фильтр или смещение");
        JSONArray rows=new JSONArray();
        int count=0;
        for(Enumeration<? extends ZipEntry> it=zip.entries();it.hasMoreElements();){
            Workspace.check();
            ZipEntry e=it.nextElement();
            String n=e.getName();
            if(e.isDirectory()||!editable(n)||!n.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))continue;
            if(count++>=offset&&rows.length()<16)
                rows.put(new JSONObject().put("entry",n).put("bytes",e.getSize()).put("withinLimit",e.getSize()>0&&e.getSize()<=ITEM));
        }
        return new JSONObject().put("resources",rows).put("matches",count)
            .put("next",offset<count-rows.length()?offset+rows.length():-1).toString();
    }
    private static byte[] read(InputStream in,long size)throws IOException{
        require(size>0&&size<=ITEM,"Ресурс должен занимать от 1 байта до 12 МиБ");
        ByteArrayOutputStream out=new ByteArrayOutputStream((int)size);
        require(Workspace.copy(in,out,size)==0,"Неполный ресурс");
        return out.toByteArray();
    }
    private static void content(String name,byte[] bytes,ImageCheck images)throws Exception{
        String type=ext(name);
        if(type.matches("txt|css|json")){
            require(bytes.length<=Workspace.TEXT,"Текст больше 128 КиБ");
            String s=new String(bytes,StandardCharsets.UTF_8);
            require(s.indexOf(0)<0&&Arrays.equals(bytes,s.getBytes(StandardCharsets.UTF_8)),"Нужен текст UTF-8");
            if(type.equals("json")){
                JSONTokener tokens=new JSONTokener(s);
                Object value=tokens.nextValue();
                require((value instanceof JSONObject||value instanceof JSONArray)&&tokens.nextClean()==0,"Нужен JSON-объект или массив");
            }
        }else if(type.equals("ttf")||type.equals("otf")){
            require(bytes.length>=12,"Не хватает данных шрифта");
            java.nio.ByteBuffer font=java.nio.ByteBuffer.wrap(bytes);
            int version=font.getInt(),count=font.getShort()&65535;
            require(version==(type.equals("otf")?0x4f54544f:0x00010000)&&
                count>0&&count<=256&&12+16*count<=bytes.length,"Формат шрифта");
            Set<Integer> tags=new HashSet<>();
            for(int i=0;i<count;i++){
                Workspace.check();
                int start=12+i*16;
                long offset=font.getInt(start+8)&0xffffffffL,length=font.getInt(start+12)&0xffffffffL;
                require(tags.add(font.getInt(start))&&offset>=12+16*count&&offset+length<=bytes.length,"Таблица шрифта");
            }
            require(tags.contains(0x636d6170)&&tags.contains(0x68656164)&&tags.contains(0x6d617870),"Нет обязательных таблиц шрифта");
        }else images.check(type,bytes);
    }
    private static byte[] digest(InputStream in,OutputStream out,ZipEntry e)throws Exception{
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        CRC32 crc=new CRC32();
        try(InputStream checked=new CheckedInputStream(in,crc)){
            long left=Workspace.copy(new DigestInputStream(checked,sha),out,e.getSize());
            require(left==0&&crc.getValue()==e.getCrc(),"Ошибка размера или CRC");
        }
        return sha.digest();
    }
    private static final OutputStream DISCARD=new OutputStream(){
        public void write(int b){}
        public void write(byte[] b,int off,int len){}
    };
    private static void rebuild(ZipFile zip,String target,byte[] data,File tmp)throws Exception{
        Map<String,byte[]> expected=new HashMap<>();
        try(ZipOutputStream out=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))){
            for(Enumeration<? extends ZipEntry> it=zip.entries();it.hasMoreElements();){
                Workspace.check();
                ZipEntry old=it.nextElement();
                String name=old.getName();
                if(signature(name))continue;
                boolean edit=name.equals(target);
                ZipEntry next=new ZipEntry(name);
                next.setMethod(old.getMethod());
                next.setSize(edit?data.length:old.getSize());
                CRC32 crc=new CRC32();
                if(edit)crc.update(data);
                next.setCrc(edit?crc.getValue():old.getCrc());
                if(next.getMethod()==ZipEntry.STORED)next.setCompressedSize(next.getSize());
                out.putNextEntry(next);
                expected.put(name,digest(edit?new ByteArrayInputStream(data):zip.getInputStream(old),out,next));
                out.closeEntry();
                require(tmp.length()<=MAX,"Копия больше 128 МиБ");
            }
        }
        require(tmp.length()<=MAX,"Копия больше 128 МиБ");
        try(ZipFile copy=new ZipFile(tmp)){
            validate(copy);
            require(copy.size()==expected.size(),"Неполная копия");
            for(Map.Entry<String,byte[]> row:expected.entrySet()){
                ZipEntry e=copy.getEntry(row.getKey());
                require(e!=null&&MessageDigest.isEqual(row.getValue(),digest(copy.getInputStream(e),DISCARD,e)),"Проверка копии не пройдена");
            }
        }
    }
    static String run(Workspace w,String op,String path,JSONObject args,ImageCheck images)throws Exception{
        File apk=Workspace.safe(w.root,path).toFile();
        require(apk.isFile()&&ext(path).equals("apk")&&apk.length()<=MAX,"Нужен APK проекта до 128 МиБ");
        try(ZipFile zip=new ZipFile(apk)){
            validate(zip);
            if(op.equals("apk_list"))return list(zip,args.getString("query"),Integer.parseInt(args.getString("offset")));
            boolean build=op.equals("apk_customize");
            require(build||op.equals("apk_extract"),"Операция");
            String name=args.getString("entry"),dest=args.getString("destination");
            ZipEntry e=zip.getEntry(name);
            require(e!=null&&e.getName().equals(name)&&editable(name)&&!e.isDirectory(),"Недоступный ресурс");
            require(ext(dest).equals(build?"apk":ext(name)),"Проверь расширение результата");
            Path output=Workspace.safe(w.root,dest);
            require(!Files.exists(output),"Задай новый путь");
            byte[] data;
            try(InputStream in=zip.getInputStream(e)){data=read(in,e.getSize());}
            CRC32 crc=new CRC32();crc.update(data);
            require(crc.getValue()==e.getCrc(),"CRC ресурса");
            if(build){
                File source=Workspace.safe(w.root,args.getString("source")).toFile();
                require(source.isFile()&&ext(source.getName()).equals(ext(name)),"Замена должна иметь то же расширение");
                byte[] original=data;
                try(InputStream in=new FileInputStream(source)){data=read(in,source.length());}
                require(!Arrays.equals(original,data),"Файл не изменился");
            }
            content(name,data,images);
            Files.createDirectories(output.getParent());
            Path tmp=Files.createTempFile(w.history,"apk-",".tmp");
            try{
                if(build)rebuild(zip,name,data,tmp.toFile());
                else{
                    Files.write(tmp,data);
                    require(Arrays.equals(data,Files.readAllBytes(tmp)),"Ошибка проверки ресурса");
                }
                Workspace.check();
                Files.move(tmp,output);
            }finally{Files.deleteIfExists(tmp);}
            return (build?"Проверена неподписанная копия APK. Перед установкой нужны zipalign и новая подпись. ":"Извлечено и проверено. ")+dest;
        }
    }
}
