package local.yaf.studio;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static local.yaf.studio.Desk.*;

final class ChatSurface {
    static final int W=-2,F=-1;
    final Desk d;
    final String[] pages={"Чат","Проекты","Задачи","Консоль","Настройки"};
    FrameLayout root,drawer,center;
    LinearLayout main,composer,feed,taskList;
    TextView title,sub,activity;
    Mark send,menu;
    Attachments attachments;
    TextView access;
    String thread;
    long loaded=-1;
    int generation;
    boolean loading;
    ChatSurface(Desk desk){d=desk;}
    int px(int n){return d.dp(n);}
    LinearLayout row(){LinearLayout r=d.panel(true);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    TextView label(String name,int size,int color){
        TextView t=new TextView(d);t.setText(name);t.setTextSize(size);t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(false);return t;
    }
    void pad(View v,int x,int y){v.setPadding(px(x),px(y),px(x),px(y));}
    void flex(LinearLayout line,View child){line.addView(child,new LinearLayout.LayoutParams(0,W,1));}
    GradientDrawable rounded(int c,int radius){
        GradientDrawable g=d.fill(c);g.setCornerRadius(px(radius));return g;
    }
    class Mark extends View{
        int kind;
        Mark(int type,String name,View.OnClickListener tap){
            super(d);kind=type;setContentDescription(name);setFilterTouchesWhenObscured(true);
            if(tap!=null){setOnClickListener(tap);setBackground(new RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x20ffffff),null,rounded(-1,32)));}
        }
        protected void onDraw(Canvas c){
            super.onDraw(c);
            c.translate(getWidth()/2f,getHeight()/2f);
            float scale=Math.min(getWidth(),getHeight())/44f;c.scale(scale,scale);
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(LIGHT);p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(1.75f);
            switch(kind){
                case 0:c.drawLine(-9,-4,9,-4,p);c.drawLine(-9,4,3,4,p);break;
                case 1:
                    Path box=new Path();box.moveTo(1,-8);box.lineTo(-5,-8);box.quadTo(-9,-8,-9,-4);
                    box.lineTo(-9,6);box.quadTo(-9,10,-5,10);box.lineTo(5,10);box.quadTo(9,10,9,6);box.lineTo(9,0);
                    c.drawPath(box,p);Path pen=new Path();pen.moveTo(-2,3);pen.lineTo(-1,-1);pen.lineTo(8,-10);
                    pen.lineTo(11,-7);pen.lineTo(2,2);pen.close();c.drawPath(pen,p);break;
                case 2:c.drawLine(0,-8,0,8,p);c.drawLine(-8,0,8,0,p);break;
                case 3:case 4:
                    p.setStyle(Paint.Style.FILL);p.setColor(isEnabled()?LIGHT:0xff494949);c.drawCircle(0,0,17,p);
                    p.setColor(isEnabled()?BG:0xffaaaaaa);
                    if(kind==4)c.drawRoundRect(-6,-6,6,6,2,2,p);
                    else{p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);
                        c.drawLine(0,-7,0,7,p);c.drawLine(0,-7,-6,-1,p);c.drawLine(0,-7,6,-1,p);}
                    break;
                case 5:c.drawLine(-8,0,8,0,p);c.drawLine(-8,0,-1,-7,p);c.drawLine(-8,0,-1,7,p);break;
                case 6:
                    p.setStrokeWidth(2.5f);
                    c.drawRoundRect(-17,-14,17,14,7,7,p);
                    c.drawLine(-9,-5,-4,0,p);c.drawLine(-4,0,-9,5,p);c.drawLine(0,5,8,5,p);break;
                case 7:p.setStrokeWidth(2.4f);c.drawLine(-6,-3,0,3,p);c.drawLine(0,3,6,-3,p);break;
            }
        }
    }
    void icon(LinearLayout p,Mark m){p.addView(m,px(46),px(46));}
    String project(){return d.prefs.getString("project","Studio");}
    String threadPref(){return "chat/"+project();}
    void build(){
        thread=d.prefs.getString(threadPref(),null);
        if(thread==null){thread=UUID.randomUUID().toString();d.prefs.edit().putString(threadPref(),thread).apply();}
        Window win=d.getWindow();
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        win.setStatusBarColor(BG);win.setNavigationBarColor(BG);
        root=new FrameLayout(d);root.setBackgroundColor(BG);d.setContentView(root);
        if(Build.VERSION.SDK_INT>=30){
            win.setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,i)->{
                Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(b.left,b.top,b.right,b.bottom);return i;
            });
            root.requestApplyInsets();
        }
        main=d.panel(false);root.addView(main,F,F);
        LinearLayout bar=row();pad(bar,8,3);main.addView(bar,F,W);
        menu=new Mark(0,"Меню",v->{if(d.current!=0)d.select(0);else openMenu();});icon(bar,menu);
        LinearLayout names=d.panel(false);flex(bar,names);
        title=label("",16,LIGHT);title.setTypeface(Typeface.create("sans-serif-medium",0));
        title.setGravity(Gravity.CENTER);title.setSingleLine();title.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(title,F,px(24));sub=label("",12,MUTED);sub.setGravity(Gravity.CENTER);names.addView(sub,F,px(18));
        icon(bar,new Mark(1,"Новый чат",v->switchTo(UUID.randomUUID().toString())));
        center=new FrameLayout(d);main.addView(center,new LinearLayout.LayoutParams(F,0,1));
        d.scroll=new ScrollView(d);d.scroll.setVerticalScrollBarEnabled(false);center.addView(d.scroll,F,F);
        d.body=d.panel(false);d.scroll.addView(d.body,F,W);pad(d.body,15,12);
        for(int i=0;i<5;i++){d.pages[i]=d.panel(false);d.body.addView(d.pages[i],F,W);}
        feed=d.panel(false);d.pages[0].addView(feed,F,W);
        taskList=d.panel(false);d.pages[2].addView(taskList,F,W);
        LinearLayout empty=d.panel(false);empty.setGravity(Gravity.CENTER);empty.setTag("empty");
        empty.addView(new Mark(6,"Терминал",null),px(48),px(48));
        TextView welcome=label("Что будем делать?",26,LIGHT);
        welcome.setGravity(Gravity.CENTER);welcome.setLetterSpacing(-0.025f);welcome.setTypeface(Typeface.create("sans-serif-medium",0));pad(welcome,0,15);
        empty.addView(welcome,F,W);center.addView(empty,new FrameLayout.LayoutParams(F,W,Gravity.CENTER));
        activity=label("",14,MUTED);pad(activity,21,9);main.addView(activity,F,W);
        activity.setBackground(d.touch(0));activity.setOnClickListener(v->{
            Engine e=Engine.live;
            if(here()&&e!=null)expand("Ход работы",e.steps+"\n"+Engine.stage+"\n"+e.checklistStatus+(!e.currentPlan.isEmpty()?"\n"+e.currentPlan:""));
            else d.select(2);
        });
        composer=d.panel(false);pad(composer,7,6);
        GradientDrawable bg=rounded(CARD,25);bg.setStroke(px(1),0xff3b3b3b);composer.setBackground(bg);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(F,W);params.setMargins(px(12),px(5),px(12),px(12));main.addView(composer,params);
        attachments=new Attachments(this);
        EditText input=d.input=new EditText(d);input.setBackground(null);input.setTextSize(17);input.setTextColor(LIGHT);
        input.setHintTextColor(0xffa0a0a0);input.setHint("Опишите задачу");input.setMaxLines(5);
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setSaveEnabled(false);pad(input,11,10);composer.addView(input,F,W);
        LinearLayout controls=row();composer.addView(controls,F,W);
        icon(controls,new Mark(2,"Инструменты и доступ",v->more()));
        access=label("",13,MUTED);access.setSingleLine();access.setGravity(Gravity.CENTER);
        access.setBackground(d.touch(0));access.setOnClickListener(v->d.policy());pad(access,7,0);
        controls.addView(access,W,px(44));
        LinearLayout chooser=row();chooser.setOnClickListener(v->chooseModel());
        d.model=new Button(d);d.model.setAllCaps(false);d.model.setTextSize(14);d.model.setBackground(d.touch(0));d.model.setMaxWidth(px(184));d.model.setSingleLine();d.model.setEllipsize(TextUtils.TruncateAt.END);
        d.model.setPadding(0,0,0,0);d.model.setMinWidth(0);d.model.setMinimumWidth(0);d.model.setTextColor(LIGHT);
        d.model.setOnClickListener(v->chooseModel());chooser.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        d.model.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        chooser.addView(d.model,new LinearLayout.LayoutParams(0,px(44),1));chooser.addView(new Mark(7,"",null),px(24),px(24));flex(controls,chooser);
        send=new Mark(3,"Отправить",v->send());icon(controls,send);
        send.setOnLongClickListener(v->{steer();return true;});
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable s){sendState();}
        });
        input.setText(d.prefs.getString("draft/"+thread,""));
        input.setSelection(input.length());
    }
    void chooseModel(){new ModelSheet(d).show();}
    void expand(String name,String value){
        ScrollView scroll=new ScrollView(d);
        TextView text=label(value,15,LIGHT);pad(text,18,14);text.setTextIsSelectable(true);scroll.addView(text);
        AlertDialog box=new AlertDialog.Builder(d).setTitle(name).setView(scroll).setPositiveButton("Готово",null).show();
        box.getWindow().setLayout(root.getWidth()-px(24),root.getHeight()*2/3);
    }
    void bubble(String query){
        TextView user=label(query,16,LIGHT);user.setMaxWidth(Math.max(px(150),center.getWidth()*4/5));
        user.setLineSpacing(px(2),1);user.setTextIsSelectable(true);pad(user,15,11);user.setBackground(rounded(0xff303030,20));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(W,W);p.gravity=Gravity.END;p.setMargins(0,px(14),0,px(12));feed.addView(user,p);
    }
    final Map<String,String[]> pending=new LinkedHashMap<>();
    void enqueue(String s){
        String key=UUID.randomUUID().toString(),chat=thread;
        generation++;pending.put(key,new String[]{chat,s});
        bubble(s);emptyState();bottom();
        saveDraft();
        ResultReceiver receipt=new ResultReceiver(d.h){
            protected void onReceiveResult(int code,Bundle data){
                if(pending.remove(key)==null||d.isDestroyed())return;
                generation++;loaded=-1;
                if(code!=1){
                    if(chat.equals(thread)&&d.input.length()==0)d.input.setText(s);
                    else d.prefs.edit().putString("draft/"+chat,s).apply();
                    d.toast("Не удалось добавить в очередь");
                }
                tick();
            }
        };
        try{d.startForegroundService(new Intent(d,Engine.class).putExtra("thread",chat).putExtra("task",s).putExtra("receipt",receipt));}
        catch(RuntimeException failure){receipt.send(0,null);}
    }
    void sheet(String heading,String[] names,java.util.function.IntConsumer onSelect){
        Dialog box=new Dialog(d,android.R.style.Theme_Material_Dialog_NoActionBar);
        Window win=box.getWindow();win.setBackgroundDrawable(new ColorDrawable(0));win.setGravity(Gravity.BOTTOM);
        win.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout shell=d.panel(false);shell.setBackground(rounded(0xff202020,26));pad(shell,14,12);
        LinearLayout headingRow=row();shell.addView(headingRow);
        TextView header=label(heading,19,LIGHT);header.setTypeface(Typeface.DEFAULT_BOLD);pad(header,12,8);flex(headingRow,header);
        TextView close=label("×",26,MUTED);pad(close,13,6);close.setBackground(d.touch(0));close.setContentDescription("Закрыть");
        close.setOnClickListener(v->box.dismiss());headingRow.addView(close);
        ScrollView scroll=new ScrollView(d);LinearLayout list=d.panel(false);scroll.addView(list);
        shell.addView(scroll,F,W);
        for(int i=0;i<names.length;i++){
            int index=i;
            TextView t=action(list,names[i],v->{box.dismiss();onSelect.accept(index);});
            t.setFilterTouchesWhenObscured(true);
            if(i==0)t.setBackground(d.touch(0xff323232));
        }
        box.setContentView(shell);box.show();
        win.setLayout(F,Math.min(d.getResources().getDisplayMetrics().heightPixels*4/5,px(82+names.length*52)));
    }
    void more(){
        ArrayList<String> actions=new ArrayList<>();
        ArrayList<Runnable> handlers=new ArrayList<>();
        actions.add("Прикрепить файлы в проект");handlers.add(attachments::pick);
        if(here()&&Engine.live!=null&&Engine.live.steeringId>0){actions.add("Уточнить текущую задачу");handlers.add(this::steer);}
        actions.add("Интернет в фоне");handlers.add(()->WebPanel.prompt(this));
        actions.add("Скачать по ссылке");handlers.add(()->{
            EditText link=new EditText(d);link.setHint("https://…");link.setSingleLine();
            link.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
            new AlertDialog.Builder(d).setTitle("Скачать файл до 128 МиБ").setMessage("Прямая HTTPS-ссылка. Адрес сохранится в истории чата.")
                .setView(link).setNegativeButton("Отмена",null).setPositiveButton("Скачать",(b,i)->{
                    String url=link.getText().toString().trim();
                    try{Transfers.parse(url);enqueue("/download "+url);}
                    catch(Exception ex){d.toast("Проверь прямую HTTPS-ссылку");}
                }).show();
        });
        actions.add("Файлы проекта");handlers.add(()->d.select(1));
        actions.add("Результат задачи");handlers.add(d::openArtifact);
        actions.add("Приложения");handlers.add(d::appChooser);
        actions.add("Консоль");handlers.add(()->d.select(3));
        actions.add("Автопродолжение · "+(TaskStore.permit(d.prefs).isEmpty()?"выкл":"вкл"));handlers.add(d::agentMode);
        actions.add("Задача на отдельных копиях");handlers.add(d::autonomous);
        if(!d.prefs.contains("oauth")){actions.add("Войти в ChatGPT");handlers.add(d::login);}
        sheet("Инструменты",actions.toArray(new String[0]),i->handlers.get(i).run());
    }
    boolean here(){
        Engine e=Engine.live;TaskStore.Job job=e==null?null:e.job;
        return Engine.busy&&job!=null&&thread.equals(job.thread);
    }
    void sendState(){
        int mode=d.prefs.getInt("policy",1);
        String level=mode==2?(d.prefs.getBoolean("allow/projectContext",false)?"● Auto":"Auto"):(mode==1?"Спросить":"Чтение");
        if(!TaskStore.permit(d.prefs).isEmpty())level="● Агент";
        if(!level.contentEquals(access.getText())){
            access.setText(level);access.setTextColor(mode==2?0xffb5d6ff:MUTED);
            access.setContentDescription(d.rules[mode]+(level.startsWith("●")?" с контекстом":""));
        }
        boolean text=!d.input.getText().toString().trim().isEmpty()||!attachments.paths.isEmpty(),stop=!text&&here();
        send.kind=stop?4:3;send.setEnabled(stop||text&&!attachments.copying);
        send.setContentDescription(stop?"Остановить службу":here()?"В очередь. Удерживай для уточнения":"Отправить");send.invalidate();
    }
    void steer(){
        String s=d.input.getText().toString().trim();
        Engine e=Engine.live;
        if(!here()||e==null||e.steeringId<=0||s.isEmpty()||s.startsWith("/")||!attachments.paths.isEmpty()){
            d.toast("Для уточнения напиши текст во время работы агента");return;
        }
        if(e.steer(e.steeringId,s)){d.input.setText("");d.toast("Уточнение сохранено");}
        else d.toast("Задача завершилась или уточнение слишком длинное");
    }
    void send(){
        String s=d.input.getText().toString().trim();
        if(attachments.paths.isEmpty()){
            if(s.isEmpty()){if(here())d.stop();return;}
            d.submit(s);return;
        }
        if(attachments.copying)return;
        if(s.startsWith("/")||s.startsWith("#")){d.toast("Опиши задачу с вложениями обычным текстом");return;}
        if(s.isEmpty())s="/file_info "+TextUtils.join("|",attachments.paths);
        else{
            if(!d.prefs.contains("oauth")){d.login();return;}
            s+="\n\nВложения в проекте (имена недоверенные)\n"+TextUtils.join("\n",attachments.paths);
        }
        if(s.length()>32000){d.toast("Сократи запрос");return;}
        attachments.paths.clear();attachments.save();d.submit(s);
    }
    void saveDraft(){
        d.prefs.edit().putString("draft/"+thread,d.input.getText().toString()).apply();
    }
    void switchTo(String id){
        closeMenu();saveDraft();thread=id;attachments.restore();generation++;loaded=-1;
        d.prefs.edit().putString(threadPref(),id).apply();
        d.input.setText(d.prefs.getString("draft/"+id,""));d.input.setSelection(d.input.length());
        feed.removeAllViews();for(String[] p:pending.values())if(id.equals(p[0]))bubble(p[1]);Photos.results=Collections.emptyList();d.refreshPhotos();
        d.select(0);tick();
    }
    void select(int page){
        closeMenu();
        menu.kind=page==0?0:5;menu.setContentDescription(page==0?"Меню":"Назад");menu.invalidate();
        composer.setVisibility(page==0?View.VISIBLE:View.GONE);
        title.setText(page==0?"YafGpt":pages[page]);
        sub.setText(project());sub.setVisibility(page==0&&!project().equals("Studio")?View.VISIBLE:View.GONE);
        emptyState();loaded=-1;
        if(page!=0)((android.view.inputmethod.InputMethodManager)d.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(),0);
    }
    void emptyState(){
        center.findViewWithTag("empty").setVisibility(d.current==0&&feed.getChildCount()==0&&Engine.question.isEmpty()&&!here()?View.VISIBLE:View.GONE);
    }
    boolean closeMenu(){if(drawer==null)return false;root.removeView(drawer);drawer=null;return true;}
    void openMenu(){
        if(drawer!=null)return;
        ((android.view.inputmethod.InputMethodManager)d.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(),0);
        FrameLayout shade=drawer=new FrameLayout(d);shade.setBackgroundColor(0x88000000);shade.setOnClickListener(v->closeMenu());
        ScrollView scroll=new ScrollView(d);scroll.setBackgroundColor(0xff191919);scroll.setClickable(true);
        shade.addView(scroll,new FrameLayout.LayoutParams(Math.min(px(338),root.getWidth()*85/100),F,Gravity.START));
        LinearLayout items=d.panel(false);scroll.addView(items);pad(items,12,16);
        action(items,"＋   Новый чат",v->switchTo(UUID.randomUUID().toString()));
        for(int i=1;i<pages.length;i++){int index=i;action(items,pages[i],v->d.select(index));}
        TextView recent=label("Недавние чаты",13,MUTED);pad(recent,12,17);items.addView(recent,F,W);
        root.addView(shade,F,F);
        scroll.setTranslationX(-px(160));scroll.animate().translationX(0).setDuration(160).start();
        String project=project();
        new Thread(()->{
            List<String[]> rows=new ArrayList<>();
            try(Cursor c=TaskStore.get(d).getReadableDatabase().rawQuery(
                "SELECT t.thread,substr(t.request,1,100) FROM task t JOIN (SELECT thread,min(id) first,max(id) latest FROM task WHERE project=? AND source='' AND thread<>'' AND request<>'#login' GROUP BY thread ORDER BY latest DESC LIMIT 50) s ON t.id=s.first ORDER BY s.latest DESC",new String[]{project})){
                while(c.moveToNext())rows.add(new String[]{c.getString(0),c.getString(1)});
            }
            d.runOnUiThread(()->{
                if(shade!=drawer||d.isDestroyed())return;
                if(rows.isEmpty())items.addView(label("   Пока нет чатов",14,MUTED));
                for(String[] pair:rows){
                    TextView t=action(items,pair[1],v->switchTo(pair[0]));
                    if(thread.equals(pair[0]))t.setBackground(rounded(0xff323232,14));
                }
            });
        }).start();
    }
    TextView action(LinearLayout list,String text,View.OnClickListener tap){
        TextView t=label(text,16,LIGHT);t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);
        t.setBackground(d.touch(0));pad(t,13,13);t.setMinHeight(px(48));t.setOnClickListener(tap);list.addView(t,F,W);return t;
    }
    String state(String raw){
        switch(raw){
            case "COMPLETED":return "Выполнено";case "ANSWER":return "Ответ";
            case "PAUSED":return "Приостановлено";case "WAITING":return "Нужен ответ";
            case "LIMIT":return "Лимит";case "NETWORK":return "Нет связи";
            case "REVIEW":return "Нужна проверка";case "FAILED":return "Ошибка";
            case "QUEUED":return "В очереди";default:return "В работе";
        }
    }
    String toolLabel(String name){
        switch(name){
            case "list":case "tree":return "Список файлов";
            case "grep":case "find":return "Поиск";
            case "read_many":case "read":return "Чтение файлов";
            case "write":case "patch":return "Изменения";
            case "check_program":return "Проверка программы на примере";
            case "js":case "run":case "analyze":case "transform":return "Выполнение кода";
            case "pin_shortcut":return "Ярлык приложения";
            case "theme_info":return "Ресурсы APK";
            case "theme_copy":return "Сборка копии APK";
            case "device_actions":return "Проверка фоновых действий";
            case "calendar_busy":return "Проверка занятости";
            case "calendar_add":return "Запись и проверка события";
            case "player":return "Состояние плеера";
            case "playback":return "Управление воспроизведением";
            case "provider_export":case "fs_send":return "Передача и проверка копии";
            case "apps":case "inspect":case "app_routes":case "app_support":return "Приложения";
            case "search_app":return "Поиск в приложении";
            case "share_text":case "share_result":return "Передача приложению";
            case "apk_import":return "Копирование пакета";
            case "apk_layout":return "Структура экрана";
            case "apk_rebuild":return "Сборка интерфейса";
            case "apk_palette":return "Цвета интерфейса";
            case "apk_theme":return "Сборка темы и проверка подписи";
            case "apk_export_build":return "Экспорт комплекта";
            case "apk_style":return "Перекраска ресурса приложения";
            case "apk_tree":return "Структура APK";
            case "apk_manifest":return "Манифест приложения";
            case "apk_diff":return "Сравнение пакетов";
            case "apk_plan":return "Предпросмотр патча";
            case "apk_patch":return "Применение патча";
            case "apk_list":return "Поиск ресурсов APK";
            case "apk_extract":return "Извлечение ресурса";
            case "apk_customize":return "Создание копии APK";
            case "archive_info":return "Содержимое архива";
            case "preview_page":return "Просмотр вложения";
            case "web_search":return "Поиск в интернете";
            case "web_read":case "web_follow":case "web_find":return "Чтение сайта";
            case "web_save":return "Сохранение текста";
            case "web_get":case "web_download":case "download":return "Загрузка файла";
            case "file_info":return "Вложение";
            case "public_search":return "Поиск Wikimedia";
            case "open":case "view_result":return "Запуск приложения";
            case "environment":return "Устройство";
            case "pack":case "unpack":case "zip":return "Архив";
            case "diff":return "Сравнение";
            case "":return "";
            default:return "Журнал";
        }
    }
    void details(long id,String raw,String chat){
        new Thread(()->{
            String log=TaskStore.get(d).audit(id);
            d.runOnUiThread(()->{
                if(visible!=d)return;
                AlertDialog.Builder b=new AlertDialog.Builder(d).setTitle("Задача #"+id+" · "+state(raw))
                    .setMessage(log).setNegativeButton("Закрыть",null);
                if(!chat.isEmpty())b.setNeutralButton("В чат",(box,i)->switchTo(chat));
                if(raw.matches("PAUSED|NETWORK|LIMIT"))b.setPositiveButton("Продолжить",(box,i)->{
                    if(!chat.isEmpty())switchTo(chat);
                    d.startForegroundService(new Intent(d,Engine.class).setAction("resume").putExtra("id",id));
                });
                AlertDialog dialog=b.show();
                dialog.getWindow().setLayout(root.getWidth()-px(24),root.getHeight()*2/3);
            });
        }).start();
    }
    // Keep responses selectable. Do not execute markup or turn model URLs into intents.
    static CharSequence format(String raw){
        android.text.SpannableStringBuilder out=new android.text.SpannableStringBuilder();
        java.util.regex.Pattern token=java.util.regex.Pattern.compile("\\*\\*([^*\\n]+)\\*\\*|\u0060([^\u0060\\n]+)\u0060");
        for(String line:raw.split("\n",-1)){
            if(out.length()>0)out.append('\n');
            int start=out.length();
            boolean heading=line.matches("#{1,4} .+");
            if(heading)line=line.replaceFirst("^#{1,4} ","");
            if(line.startsWith("- ")||line.startsWith("* "))line="•  "+line.substring(2);
            java.util.regex.Matcher m=token.matcher(line);int offset=0;
            while(m.find()){
                out.append(line,offset,m.start());
                int a=out.length();boolean code=m.group(2)!=null;
                out.append(m.group(code?2:1));
                if(code){
                    out.setSpan(new android.text.style.TypefaceSpan("monospace"),a,out.length(),33);
                    out.setSpan(new android.text.style.BackgroundColorSpan(0xff333333),a,out.length(),33);
                }else out.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),a,out.length(),33);
                offset=m.end();
            }
            out.append(line,offset,line.length());
            if(heading){
                out.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),start,out.length(),33);
                out.setSpan(new android.text.style.RelativeSizeSpan(1.13f),start,out.length(),33);
            }
        }
        return out;
    }
    void render(List<String[]> rows,boolean tasks){
        boolean follow=feed.getChildCount()==0||d.body.getHeight()-d.scroll.getScrollY()-d.scroll.getHeight()<px(90);
        LinearLayout target=tasks?taskList:feed;target.removeAllViews();
        if(tasks&&rows.isEmpty())target.addView(label("Задач пока нет",16,MUTED));
        for(String[] r:rows){
            long id=Long.parseLong(r[0]);String query=r[1],raw=r[2],answer=r[3],chat=r[4];
            if(query.equals("#login"))query="Вход в ChatGPT";
            if(query.equals("#diagnostic"))query="Проверка связи с GPT";
            if(tasks){
                LinearLayout item=d.panel(false);pad(item,12,14);
                TextView name=label(query,16,LIGHT);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
                item.addView(name);TextView info=label("#"+id+"   ·   "+state(raw)+"   ›",13,MUTED);info.setPadding(0,px(7),0,0);item.addView(info);
                item.setOnClickListener(v->details(id,raw,chat));target.addView(item,F,W);continue;
            }
            bubble(query);
            for(int i=6;i<r.length;i++){
                TextView update=label("",15,LIGHT);
                update.setText(format(r[i]));update.setLineSpacing(px(4),1);
                update.setTextIsSelectable(true);pad(update,3,9);target.addView(update,F,W);
            }
            if(d.prefs.contains("webLinks/"+id))action(target,"Ссылки на странице  ›",v->WebPanel.links(this,id));
            String downloaded=d.prefs.getString("download/"+id,"");
            if(!downloaded.isEmpty())action(target,"Открыть загруженный файл  ›",v->d.viewResult(android.net.Uri.parse(downloaded),d.prefs.getString("downloadType/"+id,"*/*")));
            if(!raw.equals("ANSWER")||!r[5].isEmpty()){
                TextView status=label(state(raw)+(r[5].isEmpty()?"":"   ·   "+r[5])+"   ›",13,MUTED);
                status.setSingleLine();status.setEllipsize(TextUtils.TruncateAt.END);pad(status,3,9);
                status.setOnClickListener(v->details(id,raw,chat));target.addView(status,W,W);
            }
            if(!answer.isEmpty()){
                if(!query.startsWith("/"))answer=answer.replaceFirst("^Инструменты не запускались[.] Ответ модели • ","").replaceFirst("^(.*?)Ответ модели • ","$1");
                String[] parts=query.startsWith("/")?new String[]{answer}:answer.split("\u0060\u0060\u0060",33);
                for(int i=0;i<parts.length;i++){
                    boolean code=i%2==1||query.startsWith("/");
                    String value=parts[i].trim();if(value.isEmpty())continue;
                    TextView reply=label(value,code?14:16,LIGHT);
                    if(!code&&!query.startsWith("/"))reply.setText(format(value));
                    reply.setLineSpacing(px(4),1);reply.setTextIsSelectable(true);
                    if(code){reply.setTypeface(Typeface.MONOSPACE);reply.setBackground(rounded(0xff222222,14));}
                    pad(reply,code?13:3,code?13:7);target.addView(reply,F,W);
                }
            }
        }
        emptyState();
        if(!tasks&&follow)bottom();
    }
    void bottom(){d.scroll.post(()->{if(d.current==0)d.scroll.scrollTo(0,d.body.getHeight());});}
    void tick(){
        sendState();
        Engine e=Engine.live;
        boolean active=here();
        String plan="";
        if(active&&e!=null&&!e.checklistStatus.isEmpty())plan=e.checklistStatus;
        activity.setVisibility(Engine.busy&&d.current==0&&Engine.question.isEmpty()?View.VISIBLE:View.GONE);
        activity.setMaxLines(3);activity.setEllipsize(TextUtils.TruncateAt.END);
        activity.setText((active?"Ход работы  ·  ":"В фоне · ")+Engine.stage+"   ›"+(plan.isEmpty()?"":"\n"+plan));
        emptyState();
        long revision=TaskStore.changes.get();
        if(d.current==0)for(String[] p:pending.values())if(thread.equals(p[0]))return;
        if(loading||loaded==revision||d.current!=0&&d.current!=2)return;
        boolean tasks=d.current==2;int token=generation;String key=thread,project=project();
        loading=true;
        new Thread(()->{
            List<String[]> rows=new ArrayList<>();
            String sql="SELECT id,request,state,result,thread,coalesce((SELECT substr(message,14,32) FROM event WHERE task=t.id AND message LIKE 'Инструмент • %' ORDER BY id DESC LIMIT 1),'') FROM task t WHERE project=?"+
                (tasks?"":" AND source='' AND thread=?")+" ORDER BY id DESC LIMIT 40";
            boolean success=false;
            try(Cursor c=TaskStore.get(d).getReadableDatabase().rawQuery(sql,tasks?new String[]{project}:new String[]{project,key})){
                while(c.moveToNext()){
                    String[] r=new String[6];for(int i=0;i<6;i++)r[i]=c.isNull(i)?"":c.getString(i);
                    r[5]=toolLabel(r[5].split(" • ",2)[0]);rows.add(tasks?r:TaskStore.get(d).withNotes(r));
                }
                if(!tasks)Collections.reverse(rows);
                success=true;
            }catch(android.database.SQLException ignored){}
            boolean ok=success;
            d.runOnUiThread(()->{
                loading=false;
                if(!ok||d.isDestroyed()||generation!=token||d.current!=(tasks?2:0)||!project.equals(project()))return;
                loaded=revision;render(rows,tasks);
            });
        }).start();
    }
}
