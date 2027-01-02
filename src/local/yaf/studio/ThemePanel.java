package local.yaf.studio;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.*;
import android.widget.*;
import java.util.*;
import java.util.zip.ZipFile;
import java.io.File;
import java.util.concurrent.*;
import org.json.JSONObject;

/** Explicit launcher shortcuts plus a local editor for APK attachments. */
final class ThemePanel {
    static boolean supports(Context c){
        ShortcutManager manager=c.getSystemService(ShortcutManager.class);
        return manager!=null&&manager.isRequestPinShortcutSupported();
    }
    static String shortcut(Engine e,String label,String title,String tint)throws Exception{
        if(e.remote||!e.job.work.isEmpty()||e.prefs.getInt("policy",1)==0)throw new Cloud.Issue("Нужен локальный режим записи.");
        if(!title.matches("[^\\p{Cntrl}\\p{Cf}]{1,32}")||title.trim().isEmpty()||!tint.matches("#[a-fA-F0-9]{6}"))
            throw new Cloud.Issue("Нужны имя до 32 символов и цвет #RRGGBB.");
        String pkg=Launcher.resolve(e,label);
        PackageManager pm=e.getPackageManager();
        Intent launch=pm.getLaunchIntentForPackage(pkg);
        if(launch==null||launch.getComponent()==null||!pkg.equals(launch.getComponent().getPackageName())||!supports(e))
            throw new Cloud.Issue("Нет подходящей точки запуска или рабочий стол не поддерживает ярлыки.");
        String pin=PlayerAccess.identity(e,pkg);
        Drawable icon=pm.getApplicationIcon(pkg);
        Bitmap art=Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(art);canvas.drawColor(Color.parseColor(tint));
        icon.setBounds(40,40,152,152);icon.draw(canvas);
        String id="theme-"+ApkTheme.digest((pin+"\n"+title+"\n"+tint).getBytes("UTF-8")).substring(0,32);
        ShortcutInfo info=new ShortcutInfo.Builder(e,id).setShortLabel(title).setLongLabel(title+" · "+pkg)
            .setIcon(Icon.createWithAdaptiveBitmap(art)).setIntent(launch).build();
        e.broker.approve("Добавить отдельный ярлык?",pkg+"\n"+title+" • "+tint+"\nПодтверди закрепление на рабочем столе Android.",true,true);
        Desk desk=Desk.visible;
        if(desk==null)throw new Cloud.Issue("Открой Studio для диалога рабочего стола.");
        e.broker.scope();
        e.store.begin(e.job.id,"pin_shortcut "+id);
        FutureTask<Boolean> action=new FutureTask<>(()->{
            e.broker.scope();
            if(Desk.visible!=desk||desk.isFinishing()||desk.isDestroyed()||e.prefs.getInt("policy",1)==0||
                !pin.equals(PlayerAccess.identity(e,pkg)))return false;
            return desk.getSystemService(ShortcutManager.class).requestPinShortcut(info,null);
        });
        desk.runOnUiThread(action);
        try{
            if(!action.get(10,TimeUnit.SECONDS))throw new Cloud.Issue("Рабочий стол не принял запрос.");
        }finally{action.cancel(false);}
        return "Запрос передан рабочему столу. Проверь закрепление ярлыка • "+title+". Оригинальное приложение не изменено.";
    }
    static void launcher(Desk d,String pkg,String label){
        LinearLayout form=d.panel(false);form.setPadding(d.dp(18),0,d.dp(18),0);
        EditText name=new EditText(d);name.setSingleLine(true);name.setText(label);name.setHint("Название ярлыка");d.add(form,name);
        EditText color=new EditText(d);color.setSingleLine(true);color.setText("#355B74");color.setHint("Цвет фона #RRGGBB");d.add(form,color);
        new AlertDialog.Builder(d).setTitle("Ярлык на рабочем столе").setMessage(pkg).setView(form)
            .setNegativeButton("Отмена",null).setPositiveButton("Продолжить",(dialog,i)->
                d.launch("/pin_shortcut "+pkg+"\n"+name.getText().toString().trim()+"\n"+color.getText().toString().trim())).show();
    }
    static void open(Desk d,String project,String path,List<String> attached){
        if(d.locked())return;
        d.toast("Читаю ресурсы APK");
        new Thread(()->{
            try{
                Workspace w=new Workspace(d.getFilesDir(),project);
                File f=Workspace.safe(w.root,path).toFile();
                ThemeTools.validate(f);
                try(ZipFile zip=new ZipFile(f)){
                    ApkTheme theme=new ApkTheme(zip);
                    Map<String,String> colors=new TreeMap<>(theme.expectedColors);
                    Set<String> fonts=new TreeSet<>(theme.fonts.keySet());
                    String pkg=theme.pkg;boolean previewAllowed=theme.previewAllowed;
                    d.runOnUiThread(()->{
                        if(Desk.visible==d&&project.equals(d.prefs.getString("project","Studio")))
                            edit(d,project,path,attached,pkg,colors,fonts,previewAllowed);
                    });
                }
            }catch(Exception|LinkageError|StackOverflowError ex){
                d.runOnUiThread(()->d.toast(ex instanceof ApkTheme.Problem?ex.getMessage():"Не удалось прочитать ресурсы APK."));
            }
        }).start();
    }
    static void edit(Desk d,String project,String path,List<String> attached,String pkg,Map<String,String> colors,Set<String> fonts,boolean previewAllowed){
        if(colors.isEmpty()&&fonts.isEmpty()){d.toast("В APK нет доступных цветов или встроенных TTF/OTF.");return;}
        LinearLayout page=d.panel(false);page.setPadding(d.dp(18),0,d.dp(18),0);
        CheckBox preview=new CheckBox(d);
        if(previewAllowed){
            preview.setText("Отдельное приложение · .yafpreview");
            preview.setChecked(true);d.add(page,preview);
        }else d.text(page,"Копия сохранит ID приложения и получит другую подпись.",13,Desk.MUTED);
        EditText filter=new EditText(d);filter.setSingleLine(true);filter.setHint("Имя ресурса или цвет");d.add(page,filter);
        ListView list=new ListView(d);page.addView(list,new LinearLayout.LayoutParams(-1,Math.min(d.dp(310),d.getResources().getDisplayMetrics().heightPixels/3)));
        Map<String,String> palette=new TreeMap<>(),faces=new TreeMap<>();
        List<String> files=new ArrayList<>();
        for(String file:attached)if(file.matches("(?i).+[.](ttf|otf)"))files.add(file);
        List<String> visible=new ArrayList<>();
        ArrayAdapter<String> rows=new ArrayAdapter<String>(d,android.R.layout.simple_list_item_1){
            public android.view.View getView(int i,android.view.View v,android.view.ViewGroup g){
                TextView text=(TextView)super.getView(i,v,g);
                String k=visible.get(i);
                if(k.startsWith("color/")){
                    String key=k.substring(6);
                    ColorDrawable dot=new ColorDrawable(Color.parseColor(palette.getOrDefault(key,colors.get(key))));
                    dot.setBounds(0,0,d.dp(23),d.dp(23));text.setCompoundDrawables(dot,null,null,null);text.setCompoundDrawablePadding(d.dp(10));
                }else text.setCompoundDrawables(null,null,null,null);
                return text;
            }
        };
        list.setAdapter(rows);
        Runnable refresh=()->{
            String term=filter.getText().toString().toLowerCase(Locale.ROOT);
            visible.clear();rows.setNotifyOnChange(false);rows.clear();
            for(String key:fonts){
                String val="font/"+key;
                if(val.toLowerCase(Locale.ROOT).contains(term)){visible.add(val);rows.add(val+(faces.containsKey(key)?"  ✓":""));}
            }
            for(String key:colors.keySet()){
                String val="color/"+key;
                String label=val+"\n"+palette.getOrDefault(key,colors.get(key));
                if(label.toLowerCase(Locale.ROOT).contains(term)){visible.add(val);rows.add(label+(palette.containsKey(key)?"  ✓":""));}
            }
            rows.notifyDataSetChanged();
        };
        refresh.run();
        filter.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){refresh.run();}
            public void afterTextChanged(Editable s){}
        });
        list.setOnItemClickListener((parent,v,index,id)->{
            String row=visible.get(index),key=row.substring(row.indexOf('/')+1);
            if(row.startsWith("font/")){
                if(files.isEmpty()){d.toast("Добавь TTF или OTF в то же сообщение, что и APK.");return;}
                new AlertDialog.Builder(d).setTitle(key).setItems(files.toArray(new String[0]),(dialog,i)->{
                    faces.put(key,files.get(i));refresh.run();
                }).setNeutralButton("Сбросить",(dialog,i)->{faces.remove(key);refresh.run();}).show();
                return;
            }
            EditText field=new EditText(d);field.setSingleLine(true);field.setText(palette.getOrDefault(key,colors.get(key)));
            new AlertDialog.Builder(d).setTitle(key).setMessage("#RRGGBB или #AARRGGBB").setView(field)
                .setNegativeButton("Отмена",null).setNeutralButton("Сбросить",(dialog,i)->{palette.remove(key);refresh.run();})
                .setPositiveButton("Применить",(dialog,i)->{
                    try{
                        String next=ApkTheme.color(ApkTheme.parse(field.getText().toString().trim()));
                        if(next.equals(colors.get(key)))palette.remove(key);else palette.put(key,next);
                        refresh.run();
                    }catch(ApkTheme.Problem issue){d.toast(issue.getMessage());}
                }).show();
        });
        AlertDialog form=new AlertDialog.Builder(d).setTitle("Оформление APK").setMessage(pkg).setView(page)
            .setNegativeButton("Отмена",null).setPositiveButton("Собрать копию",null).show();
        form.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(d.locked()||!project.equals(d.prefs.getString("project","Studio")))return;
            if(palette.isEmpty()&&faces.isEmpty()){d.toast("Сначала выбери ресурс.");return;}
            if(palette.size()>32||faces.size()>2){d.toast("До 32 цветов и 2 шрифтов.");return;}
            try{
                String spec=new JSONObject().put("separatePreview",previewAllowed&&preview.isChecked()).put("colors",new JSONObject(palette)).put("fonts",new JSONObject(faces)).toString();
                form.dismiss();d.launch("/theme_copy "+path+"\n"+spec);
            }catch(Exception ex){d.toast("Не удалось запустить сборку.");}
        });
    }
}
