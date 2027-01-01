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
    static String ext(String name){
        return name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
    }
    static boolean editable(String name){
        String lower=name.toLowerCase(Locale.ROOT);
        if(lower.endsWith(".9.png"))return false;
        return (name.startsWith("assets/")||name.startsWith("res/"))&&
            (ext(name).matches("png|jpg|jpeg|webp|ttf|otf")||
                name.startsWith("assets/")&&ext(name).matches("txt|css|json"));
    }
    static boolean signature(String name){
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
    static String list(ZipFile zip,String query,int offset,boolean all)throws Exception{
        require(offset>=0&&query.length()<=200,"Фильтр или смещение");
        JSONArray rows=new JSONArray();
        int count=0;
        for(Enumeration<? extends ZipEntry> it=zip.entries();it.hasMoreElements();){
            Workspace.check();
            ZipEntry e=it.nextElement();
            String n=e.getName();
            if(e.isDirectory()||(!all&&!editable(n))||!n.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))continue;
            if(count++>=offset&&rows.length()<16)
                rows.put(new JSONObject().put("entry",n).put("bytes",e.getSize()).put("editable",editable(n)).put("withinLimit",e.getSize()>0&&e.getSize()<=ITEM));
        }
        return new JSONObject().put("resources",rows).put("matches",count)
            .put("next",offset<count-rows.length()?offset+rows.length():-1).toString();
    }
    static byte[] read(InputStream in,long size)throws IOException{
        require(size>0&&size<=ITEM,"Ресурс должен занимать от 1 байта до 12 МиБ");
        byte[] bytes=new byte[(int)size];
        DataInputStream input=new DataInputStream(in);
        input.readFully(bytes);
        require(input.read()==-1,"Размер ресурса изменился");
        return bytes;
    }
    static void content(String name,byte[] bytes,ImageCheck images)throws Exception{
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
    static byte[] digest(InputStream in,OutputStream out,ZipEntry e)throws Exception{
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        CRC32 crc=new CRC32();
        try(InputStream checked=new CheckedInputStream(in,crc)){
            long left=Workspace.copy(new DigestInputStream(checked,sha),out,e.getSize());
            require(left==0&&crc.getValue()==e.getCrc(),"Ошибка размера или CRC");
        }
        return sha.digest();
    }
    static final OutputStream DISCARD=new OutputStream(){
        public void write(int b){}
        public void write(byte[] b,int off,int len){}
    };
    private static final class Position extends FilterOutputStream {
        long count;
        Position(OutputStream out){super(out);}
        public void write(int b)throws IOException{out.write(b);count++;}
        public void write(byte[] b,int off,int len)throws IOException{out.write(b,off,len);count+=len;}
    }
    static void rebuild(ZipFile zip,Map<String,byte[]> changes,File tmp)throws Exception{
        for(String name:changes.keySet()){
            ZipEntry e=zip.getEntry(name);
            require(e!=null&&!e.isDirectory()&&(editable(name)||name.equals("resources.arsc")),"Недопустимый ресурс");
        }
        Map<String,byte[]> expected=new HashMap<>();
        Position stream=new Position(new BufferedOutputStream(new FileOutputStream(tmp)));
        try(ZipOutputStream out=new ZipOutputStream(stream)){
            for(Enumeration<? extends ZipEntry> it=zip.entries();it.hasMoreElements();){
                Workspace.check();
                ZipEntry old=it.nextElement();
                String name=old.getName();
                if(signature(name))continue;
                byte[] data=changes.get(name);
                boolean edit=data!=null;
                ZipEntry next=new ZipEntry(name);
                next.setMethod(old.getMethod());
                next.setSize(edit?data.length:old.getSize());
                CRC32 crc=new CRC32();
                if(edit)crc.update(data);
                next.setCrc(edit?crc.getValue():old.getCrc());
                if(next.getMethod()==ZipEntry.STORED){
                    next.setCompressedSize(next.getSize());
                    // Local ZIP header, UTF-8 name, then an optional private extra field.
                    int boundary=name.endsWith(".so")?16384:4;
                    long header=stream.count+30+name.getBytes(StandardCharsets.UTF_8).length;
                    int pad=(int)((-header)&(boundary-1));
                    if(pad!=0&&!old.isDirectory()){
                        if(pad<4)pad+=boundary;
                        byte[] extra=new byte[pad];
                        extra[0]=0x59;extra[1]=0x46;
                        extra[2]=(byte)(pad-4);extra[3]=(byte)((pad-4)>>8);
                        next.setExtra(extra);
                    }
                }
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
            if(op.equals("apk_list")||op.equals("apk_tree"))
                return list(zip,args.getString("query"),Integer.parseInt(args.getString("offset")),op.equals("apk_tree"));
            if(op.equals("apk_diff"))return ApkPatch.diff(w,zip,args.getString("other"),Integer.parseInt(args.getString("offset")));
            if(op.equals("apk_plan")||op.equals("apk_patch"))return ApkPatch.run(w,apk,zip,op,args,images);
            String dest=args.getString("destination"),name=args.getString("entry");
            if(op.equals("apk_customize")){
                require(ext(dest).equals("apk"),"Нужен новый путь APK");
                JSONArray rows=new JSONArray().put(new JSONObject().put("entry",name).put("source",args.getString("source")));
                return publish(w,zip,dest,ApkPatch.prepare(w,zip,rows,false,images).changes,null,null);
            }
            require(op.equals("apk_extract")&&ext(dest).equals(ext(name)),"Проверь расширение результата");
            byte[] data=resource(zip,name);
            content(name,data,images);
            return publish(w,zip,dest,null,data,null);
        }
    }
    static byte[] resource(ZipFile zip,String name)throws IOException{
        ZipEntry e=zip.getEntry(name);
        require(e!=null&&e.getName().equals(name)&&editable(name)&&!e.isDirectory(),"Недоступный ресурс");
        byte[] data;
        try(InputStream in=zip.getInputStream(e)){data=read(in,e.getSize());}
        CRC32 crc=new CRC32();crc.update(data);
        require(crc.getValue()==e.getCrc(),"CRC ресурса");
        return data;
    }
    static String publish(Workspace w,ZipFile zip,String dest,Map<String,byte[]> changes,byte[] data,String hash)throws Exception{
        Path output=Workspace.safe(w.root,dest);
        require(!Files.exists(output),"Задай новый путь");
        Files.createDirectories(output.getParent());
        Path tmp=Files.createTempFile(w.history,"apk-",".tmp");
        try{
            if(changes!=null){
                rebuild(zip,changes,tmp.toFile());
                if(hash!=null)require(hash.equals(ApkPatch.sha(new File(zip.getName()))),"Исходный APK изменился");
            }else{
                Files.write(tmp,data);
                require(Arrays.equals(data,Files.readAllBytes(tmp)),"Ошибка проверки ресурса");
            }
            Workspace.check();
            Files.move(tmp,output);
        }finally{Files.deleteIfExists(tmp);}
        return (changes!=null?"Проверена неподписанная копия APK. Заменено файлов • "+changes.size()+". Нужна новая подпись. ":"Извлечено и проверено. ")+dest;
    }
}
