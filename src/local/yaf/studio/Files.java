package local.yaf.studio;
import android.content.*;
import android.net.Uri;
import android.database.Cursor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
class Files {
 Uri previous;
 String previousName;
 byte[] previousHash;
 void restore(PlanProgress progress)throws Exception{
    e.guard();
    Uri expected=Uri.parse(progress.uri);
    // Use only IDs obtained by enumerating the currently granted tree.
    if(!scan("/copy").containsValue(expected))throw new Cloud.Issue("Предыдущий файл недоступен в выбранной папке. Проверь результат.");
    try{
        ExportStore.verify(e::guard,cr.openInputStream(expected),progress.digest);
    }catch(IOException ex){throw new Cloud.Issue("Не удалось подтвердить содержимое предыдущего файла. План остановлен.");}
    previous=expected;
    previousName=progress.name;
    previousHash=progress.digest;
 }
 Engine e; ContentResolver cr; Uri tree,dir;
 Files(Engine service)throws Exception{
 e=service;cr=e.getContentResolver();
 String folder=e.prefs.getString("tree","");
 if(folder.isEmpty())throw new Cloud.Issue("Выбери рабочую папку.");
 tree=Uri.parse(folder);dir=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
 }
 String sendCopy(Uri source,String mime,String original,byte[] expected)throws Exception{
    String name="Yaf-"+UUID.randomUUID().toString().substring(0,8)+"-"+original;
    e.broker.scope();
    Uri out=DocumentsContract.createDocument(cr,dir,mime,name);
    if(out==null)throw new Cloud.Issue("Провайдер не создал документ.");
    boolean verified=false;
    try{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=cr.openInputStream(source);OutputStream stream=cr.openOutputStream(out,"w")){
            if(in==null||stream==null)throw new IOException("provider");
            byte[] buf=new byte[65536];int n;long written=0;
            while((n=in.read(buf))!=-1){
                e.guard();
                if((written+=n)>Transfers.MAX)throw new Cloud.Issue("Копия ограничена 128 МиБ.");
                stream.write(buf,0,n);digest.update(buf,0,n);
            }
        }
        byte[] actual=digest.digest();
        if(expected!=null&&!MessageDigest.isEqual(actual,expected))throw new Cloud.Issue("Результат изменён.");
        ExportStore.verify(e::guard,cr.openInputStream(out),actual);
        verified=true;
        return "Копия проверена • запрошенное имя "+name;
    }finally{
        if(!verified)try{DocumentsContract.deleteDocument(cr,out);}catch(Exception ignored){}
    }
 }
 String bring(Workspace w,String source)throws Exception{
    Uri src=scan("/import_file").get(source);
    if(src==null)throw new Cloud.Issue("Документ не найден в подключённой папке.");
    e.broker.scope();
    try(InputStream in=cr.openInputStream(src)){
        String name=source.substring(source.lastIndexOf('/')+1);
        String path=Transfers.save(w,in,name,-1,(n,total)->e.guard());
        return "Проверена копия • "+Inbox.local(e,w,"file_info",path,"","");
    }catch(Transfers.Problem ex){throw new Cloud.Issue(ex.getMessage());}
 }
 String importText(Workspace workspace,String source,String dest)throws Exception{
    Uri src=scan("/import_text").get(source);
    if(src==null)throw new Cloud.Issue("Нет такого документа в подключённой папке.");
    try(InputStream in=cr.openInputStream(src)){return workspace.importText(in,dest);}
    catch(IOException ex){throw new Cloud.Issue("Нужен доступный UTF-8 документ до 128 КиБ и новый путь в проекте.");}
 }
 String unpack(Workspace w,String archive,String folder)throws Exception{
    Uri src=scan("/unpack").get(archive);
    if(src==null)throw new Cloud.Issue("Архив не найден.");
    try(InputStream in=cr.openInputStream(src)){w.unpack(in,folder);}
    return "Извлечено в "+folder;
 }
 String movie(String paths,String title,String captions)throws Exception{
    Map<String,Uri> docs=scan("/movie");
    List<Uri> uris=new ArrayList<>();
    for(String name:paths.split("\\|",-1)){
        Uri u=docs.get(name.trim());
        if(u==null)throw new Cloud.Issue("Нет клипа "+name);
        uris.add(u);
    }
    return Movie.render(e,uris,title,captions);
 }
 String inspectArchive(String name)throws Exception{
    if(!name.toLowerCase(java.util.Locale.ROOT).matches(".+[.](apk|zip)"))throw new Cloud.Issue("Нужен APK или ZIP.");
    Uri uri=scan("/archive_info").get(name);
    if(uri==null)throw new Cloud.Issue("Архив не найден.");
    File temp=File.createTempFile("directory-", ".zip",e.getCacheDir());
    try{
        try(InputStream in=cr.openInputStream(uri);OutputStream out=new FileOutputStream(temp)){
            if(in==null)throw new IOException();
            byte[] buf=new byte[32768];int total=0,n;
            while((n=in.read(buf))!=-1){
                e.guard();total+=n;
                if(total>64*1024*1024)throw new Cloud.Issue("Архив больше 64 МиБ.");
                out.write(buf,0,n);
            }
        }
        return ArchiveInfo.inspect(temp).toString(2);
    }finally{temp.delete();}
 }
 TreeMap<String,Uri> scan(String op)throws Exception{
 TreeMap<String,Uri> docs=new TreeMap<>();HashSet<String> duplicates=new HashSet<>();
 if(!op.equals("/note")){
 Map<String,String> folders=new LinkedHashMap<>();
 folders.put("",DocumentsContract.getTreeDocumentId(tree));
 Set<String> visited=new HashSet<>();
 int seen=0;
 while(!folders.isEmpty()){
 String prefix=folders.keySet().iterator().next();
 String id=folders.remove(prefix);
 if(!visited.add(id)||prefix.length()>1024)throw new Cloud.Issue("Циклическая или слишком глубокая папка.");
 Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
 try(Cursor c=cr.query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE},null,null,null)){
 if(c==null)throw new IOException();
 while(c.moveToNext()){e.guard();
 if(++seen>5000)throw new Cloud.Issue("Выбери папку до 5000 элементов.");
 String name=c.getString(1);if(name==null||name.startsWith(".")||name.contains("/")||name.contains("\\"))continue;
 if(name.contains("|")||name.matches("(?s).*\\p{Cntrl}.*"))continue;
 name=prefix+name;
 if(Document.MIME_TYPE_DIR.equals(c.getString(2))){
 if(folders.put(name+"/",c.getString(0))!=null)throw new Cloud.Issue("Неоднозначная папка.");
 continue;
 }
 if(docs.put(name,DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0)))!=null)duplicates.add(name);
 }}}}
 for(String duplicate:duplicates)docs.remove(duplicate);
 return docs;
 }
 String run(String op,String arg)throws Exception{
 TreeMap<String,Uri> docs=scan(op);
 boolean video=op.matches("/(join|mute)");
 if(op.equals("/list")||op.equals("/find")){
 StringBuilder result=new StringBuilder();int count=0;
 for(String n:docs.keySet())if(n.toLowerCase(Locale.ROOT).contains(arg.toLowerCase(Locale.ROOT))){if(++count<=60)result.append("\n").append(n);}
 return "Найдено "+count+(count>60?" • первые 60":"")+result;
 }
 String[] names=op.equals("/note")?new String[0]:!op.matches("/(join|zip)")?new String[]{arg}:arg.split("\\|",-1);
 if(previous!=null){
    docs.put("$prev",previous);

 }
 Set<Uri> used=new HashSet<>();
 for(int i=0;i<names.length;i++){String n=names[i]=names[i].trim();if(!docs.containsKey(n)||!used.add(docs.get(n)))throw new Cloud.Issue("Имя отсутствует или неоднозначно. Проверь /list.");}
 String stem="Yaf-"+UUID.randomUUID().toString().substring(0,8);
 String title=video?stem+".mp4":op.equals("/jpg")?stem+".jpg":op.equals("/zip")?stem+".zip":op.equals("/note")?stem+".txt":stem+"-"+arg.substring(arg.lastIndexOf("/")+1);
 String mime=video?"video/mp4":op.equals("/jpg")?"image/jpeg":op.equals("/zip")?"application/zip":op.equals("/note")?"text/plain":cr.getType(docs.get(arg));
 e.guard();Uri out=DocumentsContract.createDocument(cr,dir,mime==null?"application/octet-stream":mime,title);
 if(out==null)throw new IOException();
 try{
 MessageDigest written=MessageDigest.getInstance("SHA-256");
 if(video)Media.export(e,docs,names,out);
 else if(op.equals("/jpg"))Media.jpeg(e,docs.get(arg),out);
 else try(OutputStream stream=new DigestOutputStream(Objects.requireNonNull(cr.openOutputStream(out)),written)){
 if(op.equals("/note"))stream.write(arg.getBytes("UTF-8"));
 else if(op.equals("/copy"))copy(docs.get(arg),stream);
 else try(ZipOutputStream zip=new ZipOutputStream(stream)){
 for(String n:names){e.guard();zip.putNextEntry(new ZipEntry(previous!=null&&n.equals("$prev")?previousName:n));copy(docs.get(n),zip);zip.closeEntry();}
 }}
 e.guard();
 long bytesRead=0;
 MessageDigest read=MessageDigest.getInstance("SHA-256");
 try(InputStream verify=cr.openInputStream(out)){
    if(verify==null)throw new IOException();
    byte[] buffer=new byte[65536];
    int n;
    while((n=verify.read(buffer))!=-1){e.guard();read.update(buffer,0,n);bytesRead+=n;}
 }
 byte[] hash=read.digest();
 if(!video&&!op.equals("/jpg")&&!MessageDigest.isEqual(written.digest(),hash))
    throw new Cloud.Issue("Записанные данные не совпадают с исходными.");
 e.guard();
 e.record("SHA-256 • "+String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,hash)));
 Artifacts.remember(e,out,mime);
 if(op.matches("/jpg|/zip|/join|/mute"))e.saveReceipt(title,out,bytesRead,hash);
 previous=out;
 previousName=title;
 previousHash=hash;
 return "Создан и открыт для проверки • "+title;
 }catch(Exception err){try{DocumentsContract.deleteDocument(cr,out);}catch(Exception ignored){}throw err;}
 }
 void copy(Uri src,OutputStream out)throws Exception{
 long total=0,last=0;
 try(InputStream in=cr.openInputStream(src)){if(in==null)throw new IOException();byte[] b=new byte[65536];int n;
 while((n=in.read(b))!=-1){e.guard();out.write(b,0,n);total+=n;if(total-last>=16777216){e.record("Обработано "+(total/1048576)+" МБ");last=total;}}}
 }
}
