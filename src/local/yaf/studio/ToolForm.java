package local.yaf.studio;

import android.app.AlertDialog;
import android.widget.*;
import android.view.*;
import java.util.*;
import org.json.*;

final class ToolForm {
    static void choose(Desk d){
        if(d.locked())return;
        String project=d.prefs.getString("project","Studio");
        new Thread(()->{
            try{
                Workspace w=new Workspace(d.getFilesDir(),project);
                List<YafTools> catalog=new ArrayList<>();
                List<String> names=new ArrayList<>();
                for(String path:w.files()){
                    if(!path.endsWith(".yaf.json"))continue;
                    try{
                        YafTools t=new YafTools(w,path);
                        if(t.status().optBoolean("registered")){catalog.add(t);names.add(t.name+"   "+t.version);}
                    }catch(Exception invalid){}
                    if(catalog.size()>=32)break;
                }
                d.runOnUiThread(()->{
                    if(d!=Desk.visible||!project.equals(d.prefs.getString("project","Studio")))return;
                    if(names.isEmpty()){d.toast("Нет проверенных пакетов tools/*.yaf.json");return;}
                    d.chat.sheet("Yaf Tools",names.toArray(new String[0]),i->show(d,project,catalog.get(i)));
                });
            }catch(Exception ex){d.runOnUiThread(()->d.toast("Не удалось прочитать каталог"));}
        }).start();
    }
    static void show(Desk d,String project,YafTools t){
        if(d.locked()||!project.equals(d.prefs.getString("project","Studio")))return;
        LinearLayout form=d.panel(false);form.setBackgroundColor(Desk.BG);form.setPadding(d.dp(18),d.dp(12),d.dp(18),d.dp(12));
        d.text(form,"Локальная утилита · без сети. Не вводи пароли или токены.",13,Desk.MUTED);
        d.text(form,t.description,16,Desk.LIGHT);
        Map<String,View> controls=new LinkedHashMap<>();
        for(int i=0;i<t.fields.length();i++){
            JSONObject field=t.fields.optJSONObject(i);
            String key=field.optString("key");
            TextView title=d.text(form,key,14,Desk.LIGHT);
            View v;
            if(field.optString("type").equals("slider")){
                SeekBar slider=new SeekBar(d);slider.setMax(100);
                title.setText(key+"   0");
                slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                    public void onProgressChanged(SeekBar s,int n,boolean user){title.setText(key+"   "+n);}
                    public void onStartTrackingTouch(SeekBar s){}
                    public void onStopTrackingTouch(SeekBar s){}
                });v=slider;
            }else{
                EditText text=new EditText(d);text.setMaxLines(5);text.setTextColor(Desk.LIGHT);
                text.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4000)});v=text;
            }
            d.add(form,v);controls.put(key,v);
        }
        TextView result=d.text(form,"",15,Desk.LIGHT);result.setTextIsSelectable(true);
        Thread[] active={null};
        Button go=d.button(form,"Вычислить",null);
        go.setOnClickListener(v->{
            if(active[0]!=null){active[0].interrupt();return;}
            if(d.locked()||!project.equals(d.prefs.getString("project","Studio")))return;
            if(d.prefs.getInt("policy",1)==0){d.toast("Отключи режим только чтения для запуска формы");return;}
            JSONObject data=new JSONObject();
            try{
                for(Map.Entry<String,View> entry:controls.entrySet()){
                    View widget=entry.getValue();
                    if(widget instanceof SeekBar)data.put(entry.getKey(),((SeekBar)widget).getProgress());
                    else data.put(entry.getKey(),((EditText)widget).getText().toString());
                }
            }catch(Exception invalid){return;}
            go.setText("Остановить");result.setText("Выполняется…");
            active[0]=new Thread(()->{
                String message;
                try{
                    YafTools fresh=new YafTools(new Workspace(d.getFilesDir(),project),t.name);
                    if(!fresh.hash.equals(t.hash))throw new java.io.IOException();
                    message=fresh.execute(data,code->Sandbox.execute(d,code,fresh.python())).report();
                }catch(InterruptedException stopped){message="Остановлено";}
                catch(Exception error){message="Проверь поля и регистрацию этой версии.";}
                String text=message;
                d.runOnUiThread(()->{result.setText(text);go.setText("Вычислить");active[0]=null;});
            });
            active[0].start();
        });
        ScrollView scroll=new ScrollView(d);scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(d).setTitle(t.name).setView(scroll).setNegativeButton("Закрыть",null).create();
        dialog.setOnDismissListener(x->{if(active[0]!=null)active[0].interrupt();});dialog.show();
    }
}
