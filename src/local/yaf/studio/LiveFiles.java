package local.yaf.studio;

import android.content.ContentUris;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore.Images.Media;
import java.io.*;
import java.util.*;
import org.json.*;

/** One live page. No external document names or grants are cached across tasks. */
final class LiveFiles {
    final PhoneDisk disk;
    final Engine e;
    final JSONArray rows=new JSONArray();
    final String query;
    final int start;
    int hits,chars;
    boolean more;
    LiveFiles(PhoneDisk d,String text,int offset)throws IOException{
        if(text.length()>120||offset<0)throw new IOException("query");
        disk=d;e=d.e;query=text.toLowerCase(Locale.ROOT);start=offset;
    }
    boolean include(String text){
        return text.toLowerCase(Locale.ROOT).contains(query)&&hits++>=start;
    }
    boolean add(JSONObject row){
        int size=row.toString().length();
        if(rows.length()==32||chars+size>9600){more=true;return false;}
        rows.put(row);chars+=size;return true;
    }
    String find(String raw)throws Exception{
        VirtualDisk.Path dir=new VirtualDisk.Path(raw);
        String scope=dir.mount;
        if(scope.equals("work")){
            try(YafIndex index=new YafIndex(e)){
                String result=index.search(disk.w,e.job.project,query,dir.relative.isEmpty()?"":dir.relative+"/",start,true);
                e.broker.scope();
                return result;
            }
        }
        if(scope.equals("photos"))photos(dir.relative,null);
        else if(scope.equals("apps")){
            if(!dir.relative.isEmpty())throw new IOException("root");
            for(Map.Entry<String,String> app:new TreeMap<>(Launcher.installed(e)).entrySet()){
                e.guard();
                String label=AppFacts.clean(app.getValue());
                if(include(app.getKey()+" "+label)&&!add(new JSONObject().put("path","/apps/"+app.getKey()).put("label",label)))break;
            }
        }else{
            Set<String> names=new TreeSet<>();
            if(scope.equals("shared"))names.addAll(new Files(e).scan("/copy").keySet());
            else{
                File[] files=disk.exports.listFiles();
                if(files!=null)for(File f:files)if(f.isFile()&&!f.getName().startsWith("."))names.add(f.getName());
            }
            String prefix=dir.relative.isEmpty()?"":dir.relative+"/";
            for(String file:names){
                e.guard();
                if(!file.startsWith(prefix))continue;
                String path="/"+scope+"/"+file;
                try{new VirtualDisk.Path(path);}catch(IOException invalid){continue;}
                if(!include(file))continue;
                JSONObject row=new JSONObject().put("path",path);
                if(!scope.equals("shared")){
                    File f=Workspace.safe(disk.exports.toPath(),file).toFile();
                    row.put("bytes",f.length()).put("mtimeMs",f.lastModified()).put("mime",Inbox.mime(f));
                }
                if(!add(row))break;
            }
        }
        e.broker.scope();
        JSONObject page=new JSONObject().put("rows",rows).put("next",more?start+rows.length():-1);
        if(scope.equals("photos"))page.put("indexedDatesOnly",true).put("partialAccess",e.checkSelfPermission(Photos.permissions()[0])!=0);
        return page.toString();
    }
    static boolean indexed(String key){
        return key.matches("[0-9]{4}-[0-9]{2}/[0-9a-f]{64}");
    }
    static Photos.Card resolve(PhoneDisk disk,String key)throws Exception{
        if(!indexed(key))return disk.pictures.get(key);
        return new LiveFiles(disk,"",0).photos(key.substring(0,7),key);
    }
    Photos.Card photos(String month,String wanted)throws Exception{
        if(e.checkSelfPermission(Photos.permissions()[0])!=0&&(android.os.Build.VERSION.SDK_INT<34||e.checkSelfPermission(Photos.PART)!=0))
            throw new Cloud.Issue("Нужен доступ к фото.");
        long[] range=Protocol.month(month,java.time.ZoneId.systemDefault());
        try(Cursor c=e.getContentResolver().query(Media.EXTERNAL_CONTENT_URI,
            new String[]{Media._ID,Media.DISPLAY_NAME,Media.DATE_TAKEN,Media.SIZE,Media.MIME_TYPE,Media.DATE_MODIFIED},
            "datetaken >= ? AND datetaken < ?",new String[]{""+range[0],""+range[1]},"datetaken DESC, _id DESC")){
            if(c==null)throw new IOException("media");
            while(c.moveToNext()){
                e.guard();
                String label=AppFacts.clean(c.getString(1)==null?"":c.getString(1));
                if(wanted==null&&!include(label))continue;
                Uri uri=ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI,c.getLong(0));
                Photos.Card cached=wanted==null?null:disk.pictures.get(wanted);
                if(cached!=null&&!uri.equals(cached.uri))continue;
                String key=month+"/"+Versions.digest(e.job.id+"\n"+uri+"\n"+c.getLong(2)+"\n"+c.getLong(3)
                    +"\n"+c.getLong(5)+"\n"+c.getString(1));
                if(wanted!=null){
                    if(!wanted.equals(key))continue;
                    e.broker.scope();
                    disk.remember(key,new Photos.Card(uri,null,label));
                    return disk.pictures.get(key);
                }
                JSONObject item=new JSONObject().put("path","/photos/"+key).put("label",label).put("takenMs",c.getLong(2))
                    .put("mime",c.getString(4));
                if(!c.isNull(3))item.put("bytes",c.getLong(3));
                if(!add(item))break;
                disk.remember(key,new Photos.Card(uri,null,label));
            }
        }
        return null;
    }
}
