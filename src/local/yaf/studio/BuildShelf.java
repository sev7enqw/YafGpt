package local.yaf.studio;

import android.app.AlertDialog;
import android.graphics.Color;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import java.text.DateFormat;
import org.json.*;

final class BuildShelf {
    static void show(Desk d){
        String project=d.prefs.getString("project","Studio");
        String prefix="apkBuild/"+project+"/";
        List<JSONObject> items=new ArrayList<>();
        for(Map.Entry<String,?> entry:d.prefs.getAll().entrySet()){
            if(!entry.getKey().startsWith(prefix))continue;
            try{items.add(new JSONObject(String.valueOf(entry.getValue())).put("id",entry.getKey().substring(prefix.length())));}
            catch(JSONException ignored){}
        }
        items.sort((a,b)->Long.compare(b.optLong("time"),a.optLong("time")));
        if(items.isEmpty()){d.toast("Здесь появятся подписанные копии после изменения темы или иконки.");return;}
        String[] names=new String[items.size()];
        for(int i=0;i<items.size();i++){
            JSONObject row=items.get(i);
            names[i]=row.optString("package")+"\n"+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(row.optLong("time")));
        }
        new AlertDialog.Builder(d).setTitle("Сборки приложений").setItems(names,(dialog,i)->{
            try{details(d,project,items.get(i));}catch(Exception ex){d.toast("Не удалось прочитать отчёт.");}
        }).setNegativeButton("Закрыть",null).show();
    }
    private static void swatch(Desk d,LinearLayout row,String value){
        View chip=new View(d);
        chip.setBackground(d.fill(Color.parseColor(value)));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(d.dp(32),d.dp(26));
        lp.setMargins(0,0,d.dp(6),0);row.addView(chip,lp);
        d.text(row,value,12,0xffeeeeee);
    }
    static void details(Desk d,String project,JSONObject item)throws Exception{
        ScrollView scroll=new ScrollView(d);
        LinearLayout page=d.panel(false);scroll.addView(page);
        int p=d.dp(12);page.setPadding(p,p,p,p);page.setBackgroundColor(0xff17191d);
        d.text(page,item.getString("package"),17,Color.WHITE);
        d.text(page,"Подпись v2 проверена при сборке • "+item.getJSONArray("parts").length()+" APK",13,0xff85dbbb);
        JSONArray edits=item.getJSONArray("edits");
        for(int i=0;i<edits.length();i++){
            JSONObject change=edits.getJSONObject(i);
            d.text(page,change.getString("name")+"  "+change.optString("mode",""),14,0xffcccccc);
            if(change.has("bytes")){
                d.text(page,"Заменён файл • "+change.getLong("bytes")+" Б",13,0xff85dbbb);
                continue;
            }
            LinearLayout row=d.row(page);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            if(change.has("from"))swatch(d,row,change.getString("from"));
            swatch(d,row,change.getString("to"));
        }
        d.text(page,"Копия подписана отдельным ключом и не обновляет оригинал. Каждый запуск создаёт новый ключ. Не удаляйте оригинал ради проверки.",14,0xffd5c9b5);
        boolean split=item.getBoolean("split");
        new AlertDialog.Builder(d).setTitle("Изменения").setView(scroll).setNegativeButton("Закрыть",null)
            .setPositiveButton(split?"Экспорт ZIP":"Экспорт APK",(dialog,i)->{
                if(!project.equals(d.prefs.getString("project","Studio"))||d.locked())return;
                d.launch("/apk_export_build "+item.optString("id"));
            }).show();
    }
    private static byte[] expected(String hex)throws IOException{
        if(!hex.matches("[a-f0-9]{64}"))throw new IOException("hash");
        byte[] bytes=new byte[32];
        for(int i=0;i<32;i++)bytes[i]=(byte)Integer.parseInt(hex.substring(i*2,i*2+2),16);
        return bytes;
    }
    static JSONObject verified(Engine e,Workspace w,String id)throws Exception{
        if(!id.matches("[0-9a-f-]{36}"))throw new Cloud.Issue("Проверь идентификатор сборки.");
        String raw=e.prefs.getString("apkBuild/"+e.job.project+"/"+id,null);
        if(raw==null)throw new Cloud.Issue("Сборка не найдена в этом проекте.");
        JSONObject receipt=new JSONObject(raw);
        e.guard();
        try{ApkPatch.verifyParts(w,id,receipt);}
        catch(IOException|org.json.JSONException invalid){
            e.guard();
            throw new Cloud.Issue("Комплект изменён или неполный. Проверка не пройдена.");
        }
        e.guard();
        return receipt;
    }
    static String export(Engine e,Workspace w,String id)throws Exception{
        JSONObject receipt=verified(e,w,id);
        JSONArray files=receipt.getJSONArray("parts");
        JSONObject hashes=receipt.getJSONObject("hashes");
        if(files.length()==1){
            String path=files.getString(0);
            String name=Transfers.clean(receipt.getString("package"))+"-"+id.substring(0,8)+".apk";
            String mime="application/vnd.android.package-archive";
            e.broker.scope();
            android.net.Uri uri=Artifacts.publishCopy(e,e.getContentResolver(),
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,android.os.Environment.DIRECTORY_DOWNLOADS+"/YafGpt",
                name,mime,Workspace.safe(w.root,path).toFile(),expected(hashes.getString(path)));
            Artifacts.remember(e,uri,mime);
            return "Проверено • Download/YafGpt/"+name;
        }
        return Artifacts.publish(e,"zip","application/zip",output->{
            try(ZipOutputStream zip=new ZipOutputStream(new FilterOutputStream(output){
                public void write(byte[] b,int offset,int size)throws IOException{out.write(b,offset,size);}
                public void close()throws IOException{flush();}
            })){
                zip.setLevel(0);
                for(int i=0;i<files.length();i++){
                    e.guard();
                    File file=Workspace.safe(w.root,files.getString(i)).toFile();
                    zip.putNextEntry(new ZipEntry(file.getName()));
                    java.security.MessageDigest sha=java.security.MessageDigest.getInstance("SHA-256");
                    try(InputStream input=new java.security.DigestInputStream(new FileInputStream(file),sha)){
                        Workspace.copy(input,zip,ApkResources.MAX);
                    }
                    if(!java.security.MessageDigest.isEqual(sha.digest(),expected(hashes.getString(files.getString(i)))))
                        throw new IOException("Файл изменился во время экспорта");
                    zip.closeEntry();
                }
            }
        });
    }
}
