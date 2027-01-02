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
 AppFolders connection;
 boolean automaticRead;
 Files(Engine service)throws Exception{this(service,null);}
 Files(Engine service,AppFolders connection)throws Exception{
 this.connection=connection;
 e=service;cr=e.getContentResolver();
 String folder=connection!=null?connection.uri.toString():e.prefs.getString("tree","");
 if(folder.isEmpty())throw new Cloud.Issue("Выбери рабочую папку.");
 tree=Uri.parse(folder);dir=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
 }
 String send(PhoneDisk disk,String path,String requested,String id,ArtifactLedger.Entry output,boolean auto)throws Exception{
    if(e.remote||!e.job.work.isEmpty())throw new Cloud.Issue("Только локальный проект.");
    boolean result=path.equals("/result");
    VirtualDisk.Path source=result?null:new VirtualDisk.Path(path);
    if(!result&&!source.mount.matches("work|exports"))throw new Cloud.Issue("Источник — /work, /exports или /result.");
    String original=result?output.name:new File(source.file()).getName();
    String mime=Inbox.mime(new File(original));
    String name=requested==null?Transfers.clean("Yaf-"+UUID.randomUUID().toString().substring(0,8)+"-"+original):requested;
    try{VerifiedTransfer.name(name);}catch(IOException bad){throw new Cloud.Issue("Нужно новое имя файла до 90 символов без папок.");}
    String approvedSource=result?path+" • "+AppFacts.clean(original):path;
    String authority=tree.getAuthority();
    String target=AppFacts.clean(DocumentsContract.getTreeDocumentId(tree));
    e.record("Инструмент • "+id);
    e.state("Подготовка проверяемой копии");
    VerifiedTransfer.Destination sink=new VerifiedTransfer.Destination(){
        void requireTree()throws Cloud.Issue{
            for(UriPermission permission:cr.getPersistedUriPermissions())
                if(tree.equals(permission.getUri())&&permission.isReadPermission()&&permission.isWritePermission())return;
            throw new Cloud.Issue("Нужен сохранённый доступ к папке на чтение и запись.");
        }
        public void guard()throws Exception{
            e.broker.scope();
            int mode=e.prefs.getInt("policy",1);
            if(connection!=null)connection.check(e,true,auto);
            if(mode==0||connection==null&&auto&&!AutoPolicy.folder(mode,e.remote,e.job.scope,e.prefs.getString("allow/outputTree","")))
                throw new Cloud.Issue("Режим доступа или результат изменился.");
        }
        public void approve(String label,long size,String hash)throws Exception{
            requireTree();
            if(auto)return;
            e.broker.approve("Передать копию в подключённую папку?",approvedSource+" • "+size+" Б • "+mime+
                "\n"+authority+" / "+target+" / "+label+"\nSHA-256 "+hash+
                "\nПровайдер папки может отправить данные в облако.",true,true);
        }
        public Map<String,String> children()throws Exception{
            Map<String,String> ids=new HashMap<>();
            Uri list=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
            try(ProviderIO.Rows data=ProviderIO.query(e,list,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME},null,null)){
                Cursor c=data.cursor;
                if(c==null||c.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING,false))throw new IOException();
                while(c.moveToNext()){
                    e.guard();
                    if(c.isNull(0)||c.isNull(1)||ids.size()>=5000||ids.put(c.getString(0),c.getString(1))!=null)
                        throw new IOException("listing");
                }
            }
            return ids;
        }
        public String create(String label)throws Exception{
            requireTree();
            e.store.begin(e.job.id,id+" • "+label);
            Uri created=DocumentsContract.createDocument(cr,dir,mime,label);
            if(created==null||!authority.equals(created.getAuthority()))throw new IOException();
            String key=DocumentsContract.getDocumentId(created);
            return key;
        }
        Uri doc(String key){return DocumentsContract.buildDocumentUriUsingTree(tree,key);}
        public OutputStream output(String key)throws Exception{return cr.openOutputStream(doc(key),"w");}
        public InputStream input(String key)throws Exception{return cr.openInputStream(doc(key));}
        public void discard(String key)throws Exception{
            if(!DocumentsContract.deleteDocument(cr,doc(key)))throw new IOException();
        }
    };
    sink.guard();
    try(InputStream in=result?cr.openInputStream(Uri.parse(output.source)):disk.open(source)){
        VerifiedTransfer.Result verified=VerifiedTransfer.transfer(e.getCacheDir(),in,name,sink,result?output.digest:null);
        try{
            e.receipt=new ArtifactLedger(e.getNoBackupFilesDir(),e.job.id).save("copy.folder",
                DocumentsContract.buildDocumentUriUsingTree(tree,verified.id).toString(),verified.bytes,verified.digest);
        }catch(IOException ex){
            e.receipt="";
            throw new Cloud.Issue("Копия создана, но подтверждение не сохранилось. Не повторяй передачу.");
        }
        String hash=verified.hash;
        return "Проверено чтением • "+(connection==null?"/shared/":connection.label+"/")+name+" • SHA-256 "+hash;
    }catch(Cloud.Issue ex){throw ex;}
    catch(IOException|SecurityException ex){
        e.guard();
        if("source changed".equals(ex.getMessage()))throw new Cloud.Issue("Результат изменён. Передача остановлена.");
        if("collision".equals(ex.getMessage()))throw new Cloud.Issue("Такое имя уже занято. Оригинал сохранён.");
        throw new Cloud.Issue("Копия не подтверждена. Проверь доступ к папке, имя и размер до 128 МиБ. Проверь папку перед повтором.");
    }
 }
 String bring(Workspace w,String source)throws Exception{return bring(w,source,null);}
 String bring(Workspace w,String source,String autoCall)throws Exception{
    Uri src=scan("/import_file").get(source);
    if(src==null)throw new Cloud.Issue("Документ не найден в подключённой папке.");
    e.broker.scope();
    if(connection!=null)connection.check(e,false,automaticRead);
    if(connection==null&&autoCall!=null&&!e.broker.input("import_file",source))throw new Cloud.Issue("Отозван доступ к папке.");
    try(ContentProviderClient provider=ProviderIO.connect(cr,src);
        android.content.res.AssetFileDescriptor asset=provider.openAssetFile(src,"r");
        InputStream in=asset==null?null:asset.createInputStream()){
        if(in==null)throw new Cloud.Issue("Нет данных документа.");
        if(autoCall!=null)e.store.begin(e.job.id,autoCall);
        String name=source.substring(source.lastIndexOf('/')+1);
        String path=Transfers.save(w,in,name,asset.getDeclaredLength(),(n,total)->{
            e.broker.scope();
            if(connection!=null)connection.check(e,false,automaticRead);
            if(connection==null&&autoCall!=null&&!AutoPolicy.input(e.prefs.getInt("policy",1),e.remote,
                e.prefs.getBoolean("allow/projectContext",false),e.job.scope,
                e.prefs.getString("allow/inputTree/"+e.job.project,""),"import_file",source))
                throw new Cloud.Issue("Импорт остановлен. Изменился доступ.");
        });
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
 if(connection!=null)connection.check(e,false,automaticRead);
 String prefix=folders.keySet().iterator().next();
 String id=folders.remove(prefix);
 if(!visited.add(id)||prefix.length()>1024)throw new Cloud.Issue("Циклическая или слишком глубокая папка.");
 Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
 try(ProviderIO.Rows data=ProviderIO.query(e,children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE},null,null)){
 Cursor c=data.cursor;
 if(c.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING,false))throw new Cloud.Issue("Провайдер ещё загружает папку. Повтори чтение позже.");
 while(c.moveToNext()){e.guard();
 if(++seen>5000)throw new Cloud.Issue("Выбери папку до 5000 элементов.");
 String name=c.getString(1);if(name==null||name.isEmpty()||name.matches("(?s).*\\p{Cf}.*")||name.startsWith(".")||name.contains("/")||name.contains("\\"))continue;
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
