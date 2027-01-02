package local.yaf.studio;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.io.*;

final class Attachments {
    final Desk d;
    final ChatSurface ui;
    final HorizontalScrollView strip;
    final LinearLayout row;
    final List<String> paths=new ArrayList<>();
    boolean copying;
    Attachments(ChatSurface ui){
        this.ui=ui;d=ui.d;
        strip=new HorizontalScrollView(d);strip.setHorizontalScrollBarEnabled(false);
        row=ui.row();strip.addView(row);ui.composer.addView(strip,-1,-2);restore();
    }
    void pick(){
        if(copying)return;
        if(paths.size()>=8){d.toast("До 8 вложений за раз");return;}
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{d.startActivityForResult(i,72);}catch(ActivityNotFoundException ex){d.toast("Не найден системный выбор файлов");}
    }
    String key(){return "attached/"+ui.project()+"/"+ui.thread;}
    void restore(){
        paths.clear();
        String stored=d.prefs.getString(key(),"");
        if(!stored.isEmpty())Collections.addAll(paths,stored.split("\n"));
        render();
    }
    void save(){
        d.prefs.edit().putString(key(),android.text.TextUtils.join("\n",paths)).apply();
        render();
    }
    void render(){
        row.removeAllViews();
        strip.setVisibility(paths.isEmpty()&&!copying?View.GONE:View.VISIBLE);
        for(String path:paths){
            TextView t=ui.label(new File(path).getName()+"   ×",14,Desk.LIGHT);
            t.setBackground(d.touch(0xff3a3a3a));t.setSingleLine();ui.pad(t,12,10);
            t.setContentDescription("Убрать из сообщения "+path);
            t.setOnClickListener(v->{paths.remove(path);save();ui.sendState();d.toast("Убрано из сообщения. Копия осталась в проекте.");});
            d.addChip(row,t);
            if(path.toLowerCase(Locale.ROOT).endsWith(".apk")){
                TextView edit=ui.label("Оформление APK",14,Desk.ACC);
                edit.setBackground(d.touch(0xff304954));ui.pad(edit,12,10);
                edit.setOnClickListener(v->{if(!copying)ThemePanel.open(d,ui.project(),path,new ArrayList<>(paths));});
                d.addChip(row,edit);
            }
        }
        if(copying){TextView status=ui.label("Копирование…",14,Desk.MUTED);ui.pad(status,12,10);row.addView(status);}
    }
    void selected(Intent data){
        if(copying)return;
        LinkedHashSet<Uri> uris=new LinkedHashSet<>();
        if(data.getData()!=null)uris.add(data.getData());
        ClipData clips=data.getClipData();
        if(clips!=null)for(int i=0;i<clips.getItemCount()&&uris.size()<=8;i++)uris.add(clips.getItemAt(i).getUri());
        if(uris.size()+paths.size()>8){d.toast("Выбери до 8 файлов");return;}
        String project=ui.project(),key=key();
        copying=true;render();ui.sendState();
        new Thread(()->{
            List<String> added=new ArrayList<>();
            String reason="";
            for(Uri uri:uris){
                try{
                    if(uri==null||!"content".equals(uri.getScheme())||uri.getAuthority()==null||
                        uri.getAuthority().startsWith(d.getPackageName()+".exports"))throw new IOException();
                    ContentResolver resolver=d.getContentResolver();
                    String name=null;long size=-1;
                    try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
                        if(c!=null&&c.moveToFirst()){name=c.getString(0);if(!c.isNull(1))size=c.getLong(1);}
                    }
                    try(InputStream in=resolver.openInputStream(uri)){
                        added.add(Transfers.save(new Workspace(d.getFilesDir(),project),in,name,size,(n,total)->{}));
                    }
                }catch(Exception ex){reason=ex instanceof Transfers.Problem?ex.getMessage():"Не удалось открыть выбранный файл.";}
            }
            String error=reason;
            d.runOnUiThread(()->{
                copying=false;
                String saved=d.prefs.getString(key,"");
                if(!added.isEmpty())d.prefs.edit().putString(key,(saved.isEmpty()?"":saved+"\n")+android.text.TextUtils.join("\n",added)).apply();
                if(d.isDestroyed())return;
                restore();ui.sendState();
                d.toast(error.isEmpty()?"Скопировано в проект • "+added.size():error);
            });
        },"attachment-import").start();
    }
}
