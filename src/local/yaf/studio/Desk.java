package local.yaf.studio;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.widget.*;
import android.view.*;
import android.text.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import java.util.*;
import java.io.File;
public class Desk extends Activity {
 static volatile Desk visible;
 static final int BG=0xff141517,CARD=0xff25272b,LIGHT=0xffedf3fa,MUTED=0xffa4b8cb,ACC=0xffafd4ff;
 SharedPreferences prefs;LinearLayout body,askBox;ScrollView scroll;
 TextView console,history,state,question,code;Button model,policy,folder,login;EditText input;
 LinearLayout cards;
 LinearLayout[] pages=new LinearLayout[5];
 Button steerButton;
 Button[] tabs=new Button[5];
 int current;
 EditText file,editor;
 TextView tasks,projectLabel;
 long shownId;
 void select(int selected){
    current=selected;
    for(int i=0;i<5;i++){
        pages[i].setVisibility(i==selected?View.VISIBLE:View.GONE);
        tabs[i].setTextColor(i==selected?ACC:MUTED);
    }
    scroll.scrollTo(0,0);
    if(selected==2)refreshTasks();
 }
 void refreshTasks(){
    new Thread(()->{
        String value=TaskStore.get(this).history();
        runOnUiThread(()->tasks.setText(value));
    }).start();
 }
 void openArtifact(){
    String project=prefs.getString("project","Studio");
    String uri=prefs.getString("lastUri/"+project,"");
    if(uri.isEmpty()){toast("Сначала создай файл в этом проекте");return;}
    viewResult(Uri.parse(uri),prefs.getString("lastMime/"+project,"*/*"));
 }
 void viewResult(Uri uri,String mime){
    try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
    catch(RuntimeException ex){toast("Нет доступа или подходящего приложения.");}
 }
 void localResults(){
    String project=prefs.getString("project","Studio");
    new Thread(()->{
        File dir=new File(new File(getFilesDir(),"exports"),project);
        File[] items=dir.listFiles(f->f.isFile()&&f.getName().matches("Yaf-[a-f0-9]{8}[.](png|pdf|zip|mp4)"));
        if(items!=null)Arrays.sort(items,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
        String[] labels=new String[items==null?0:items.length];
        for(int i=0;i<labels.length;i++)labels[i]=items[i].getName()+"  •  "+items[i].length()+" Б";
        runOnUiThread(()->{
            if(isFinishing()||isDestroyed()||!project.equals(prefs.getString("project","Studio")))return;
            if(labels.length==0){toast("В проекте нет файлов, сохранённых только в Studio");return;}
            new AlertDialog.Builder(this).setTitle("Только в Studio • "+project).setItems(labels,(d,i)->{
                Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".exports",items[i]);
                String mime=getContentResolver().getType(uri);
                new AlertDialog.Builder(this).setTitle(items[i].getName())
                    .setPositiveButton("Открыть",(a,b)->viewResult(uri,mime))
                    .setNeutralButton("Поделиться",(a,b)->{
                        Intent send=new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(send,"Передать копию"));
                    }).setNegativeButton("Отмена",null).show();
            }).show();
        });
    }).start();
 }
 void projectRules(){
    String project=prefs.getString("project","Studio");
    String key="instructions/"+project;
    EditText rules=new EditText(this);
    rules.setMinLines(4);rules.setMaxLines(9);
    rules.setGravity(Gravity.TOP);
    rules.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4000)});
    rules.setHint("Цель, принятые решения, ограничения и способ проверки");
    rules.setText(prefs.getString(key,""));
    new AlertDialog.Builder(this).setTitle("Правила • "+project)
        .setMessage("При входе в ChatGPT эти правила отправляются OpenAI с каждой новой текстовой задачей из приложения. Не указывай секреты. Изменения не влияют на уже созданные задачи.")
        .setView(rules).setNegativeButton("Отмена",null)
        .setPositiveButton("Сохранить",(d,i)->{
            String value=rules.getText().toString().trim();
            if(value.isEmpty())prefs.edit().remove(key).apply();
            else prefs.edit().putString(key,value).apply();
            toast(value.isEmpty()?"Правила очищены":"Правила сохранены");
        }).show();
 }
 void project(){
    if(locked())return;
    EditText name=new EditText(this);
    name.setText(prefs.getString("project","Studio"));
    new AlertDialog.Builder(this).setTitle("Открыть или создать проект").setView(name).setPositiveButton("Открыть",(d,i)->{
        String value=name.getText().toString().trim();
        if(!value.matches("[\\p{L}0-9_-]{1,48}")){toast("Нужны буквы, цифры, _ или дефис");return;}
        if(locked())return;
        resetRules();
        prefs.edit().putString("project",value).apply();
        Photos.results=Collections.emptyList();refreshPhotos();
        editor.setText("");file.setText("main.js");
    }).setNegativeButton("Отмена",null).show();
 }
 void editorPage(LinearLayout page){
    text(page,"QUICKJS   /   ЛОКАЛЬНЫЙ РЕДАКТОР",12,ACC);
    file=new EditText(this);file.setSingleLine();file.setText("main.js");add(page,file);
    editor=new EditText(this);editor.setMinLines(9);editor.setMaxLines(18);
    editor.setTypeface(Typeface.MONOSPACE);editor.setTextSize(15);editor.setGravity(Gravity.TOP);
    editor.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    editor.setHint("print(6 * 7);");add(page,editor);
    editor.addTextChangedListener(new TextWatcher(){
        public void onTextChanged(CharSequence s,int a,int b,int c){}
        public void beforeTextChanged(CharSequence s,int a,int b,int c){}
        public void afterTextChanged(Editable s){
            for(android.text.style.ForegroundColorSpan span:s.getSpans(0,s.length(),android.text.style.ForegroundColorSpan.class))s.removeSpan(span);
            if(s.length()>16000)return;
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\b(function|return|var|const|let|if|else|throw|for|while|print|true|false)\\b").matcher(s);
            while(m.find())s.setSpan(new android.text.style.ForegroundColorSpan(ACC),m.start(),m.end(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    });
    LinearLayout ops=row(page);
    button(ops,"Открыть",v->{
        String path=file.getText().toString();
        new Thread(()->{
            try{
                Workspace w=new Workspace(getFilesDir(),prefs.getString("project","Studio"));
                String content=w.read(path);
                runOnUiThread(()->editor.setText(content));
            }catch(Exception ex){runOnUiThread(()->toast("Проверь путь и размер файла"));}
        }).start();
    });
    button(ops,"Сохранить",v->launch("/write "+file.getText()+"\n"+editor.getText()));
    accent(button(ops,"Запуск",v->launch("/js "+editor.getText())));
    LinearLayout versions=row(page);
    button(versions,"Изменения",v->launch("/diff "+file.getText()));
    button(versions,"Откатить",v->launch("/undo "+file.getText()));
    text(page,"Запуск выполняет текст редактора. print() выводит результат. Сеть и файлы недоступны. Лимит движка 24 МиБ, до 6 секунд.",13,MUTED);
 }

 java.util.List<Photos.Card> shownCards;
 int photoGeneration;
 void refreshPhotos(){
    java.util.List<Photos.Card> results=Photos.results;
    if(shownCards==results)return;
    shownCards=results;
    cards.removeAllViews();
    int generation=++photoGeneration;
    if(results.isEmpty())return;
    new Thread(()->{
        List<Photos.Card> accessible=new ArrayList<>();
        for(Photos.Card card:results){
            if(Photos.results!=results)return;
            try(ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(card.uri,"r")){
                if(fd!=null)accessible.add(card);
            }catch(java.io.IOException|RuntimeException denied){/* revoked, removed or offline */}
        }
        runOnUiThread(()->{
            if(generation==photoGeneration&&Photos.results==results&&!isDestroyed()&&!isFinishing()){
                displayPhotos(accessible);
                if(accessible.size()!=results.size())toast("Часть фото недоступна. Повтори поиск.");
            }
        });
    }).start();
 }
 void displayPhotos(List<Photos.Card> results){
    for(Photos.Card card:results){
        LinearLayout line=row(cards);
        ImageView preview=new ImageView(this);
        preview.setImageBitmap(card.preview);
        line.addView(preview,dp(64),dp(64));
        button(line,card.label,v->{
            try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(card.uri,"image/*").addFlags(1));}
            catch(RuntimeException ex){toast("Просмотр недоступен");}
        });
    }
 }
 Handler h=new Handler(Looper.getMainLooper());String shown="";
 String[] rules={"Только чтение","С подтверждением","Расширенный доступ"};
 int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 GradientDrawable fill(int c){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(15));return d;}
 LinearLayout panel(boolean row){LinearLayout l=new LinearLayout(this);l.setOrientation(row?0:1);return l;}
 void add(LinearLayout p,View v){boolean row=p.getOrientation()==0;LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row?0:-1,-2,row?1:0);lp.setMargins(dp(3),dp(3),dp(3),dp(3));p.addView(v,lp);}
 TextView text(LinearLayout p,String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextColor(color);v.setTextSize(size);add(p,v);return v;}
 Button button(LinearLayout p,String s,View.OnClickListener act){
 Button b=new Button(this);b.setBackground(fill(CARD));b.setTextColor(LIGHT);b.setAllCaps(false);b.setText(s);b.setTextSize(14);b.setMinHeight(dp(46));b.setPadding(dp(6),dp(6),dp(6),dp(6));b.setOnClickListener(act);b.setFilterTouchesWhenObscured(true);add(p,b);return b;}
 LinearLayout row(LinearLayout parent){LinearLayout r=panel(true);add(parent,r);return r;}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 void accent(Button b){b.setBackground(fill(ACC));b.setTextColor(BG);}
 boolean locked(){if(Engine.busy){toast("Сначала заверши задачу или нажми Стоп");return true;}return false;}
 public void onCreate(Bundle bundle){
 super.onCreate(bundle);
 getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
 prefs=getSharedPreferences("studio",0);
 Engine.channels(this);
 if(Engine.live==null)TaskStore.get(this).recover();
 scroll=new ScrollView(this);scroll.setBackgroundColor(BG);scroll.setFillViewport(true);
 body=panel(false);scroll.addView(body);setContentView(scroll);
 body.setPadding(dp(13),dp(42),dp(13),dp(52));
 LinearLayout shell=body;
 text(body,"YafGpt    Studio   /   0.12.6",25,LIGHT).setTypeface(Typeface.DEFAULT_BOLD);
 state=text(body,"",14,ACC);
 HorizontalScrollView nav=new HorizontalScrollView(this);
 LinearLayout strip=panel(true);nav.addView(strip);add(shell,nav);
 String[] labels={"Агент","Проекты","Задачи","Консоль","Доступ"};
 for(int i=0;i<5;i++){
    final int index=i;
    Button tab=new Button(this);tab.setBackgroundColor(Color.TRANSPARENT);tab.setAllCaps(false);
    tab.setText(labels[i]);tab.setOnClickListener(v->select(index));strip.addView(tab);tabs[i]=tab;
 }
 for(int i=0;i<5;i++){pages[i]=panel(false);add(shell,pages[i]);}
 body=pages[0];
 LinearLayout top=row(body);
 model=button(top,"",v->{
 if(locked())return;
 new AlertDialog.Builder(this).setTitle("Модель").setItems(Engine.models,(d,i)->prefs.edit().putInt("model",i).apply()).show();});
 policy=button(top,"",v->policy());
 folder=button(pages[1],"",v->{if(!locked())startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(1|2|64|128),41);});
 askBox=panel(false);askBox.setBackground(fill(0xff263347));askBox.setPadding(dp(10),dp(10),dp(10),dp(10));add(body,askBox);
 text(body,"ХОД РАБОТЫ",11,MUTED);
 history=text(body,"",16,LIGHT);history.setTextIsSelectable(true);
 history.setMinHeight(dp(112));history.setMaxHeight(dp(230));history.setBackground(fill(0xff191b1e));history.setPadding(dp(12),dp(12),dp(12),dp(12));
 history.setMovementMethod(new android.text.method.ScrollingMovementMethod());
 history.setOnTouchListener((v,e)->{v.getParent().requestDisallowInterceptTouchEvent(e.getAction()!=MotionEvent.ACTION_UP&&e.getAction()!=MotionEvent.ACTION_CANCEL);return false;});
 input=new EditText(this);input.setTextSize(16);input.setHint("Что нужно сделать?");input.setMaxLines(5);input.setSaveEnabled(false);add(body,input);
 LinearLayout send=row(body);accent(button(send,"Выполнить",v->submit(input.getText().toString().trim())));
 button(send,"Стоп",v->stop());
 button(body,"Автономно в отдельной папке",v->autonomous());
 steerButton=button(body,"Уточнить текущую задачу",v->{
    Engine engine=Engine.live;
    long id=engine==null?0:engine.steeringId;
    String value=input.getText().toString().trim();
    if(value.isEmpty()||value.length()>4000){toast("Введи уточнение до 4000 символов");return;}
    new AlertDialog.Builder(this).setTitle("Уточнить задачу #"+id+"?")
        .setMessage("Текст получит OpenAI на следующем ходу. Уже запущенная операция продолжится.\n\n"+value)
        .setNegativeButton("Отмена",null).setPositiveButton("Уточнить",(d,i)->{
            if(engine!=null&&engine.steer(id,value)){
                if(value.equals(input.getText().toString().trim()))input.setText("");
                toast("Уточнение сохранено");
            }else toast("Задача завершилась или очередь уточнений заполнена");
        }).show();
 });
 button(pages[4],"Приложения и диагностика",v->appChooser());
 LinearLayout apps=row(pages[4]);
 button(apps,"Открыть галерею",v->{launch("/open Галерея");});
 button(apps,"Доступ к фото",v->requestPermissions(Photos.permissions(),42));
 cards=panel(false);add(body,cards);
 text(pages[3],"ЖУРНАЛ ВЫПОЛНЕНИЯ",12,ACC);
 console=text(pages[3],"",13,LIGHT);console.setTypeface(Typeface.MONOSPACE);console.setTextIsSelectable(true);
 console.setMaxHeight(dp(260));console.setMovementMethod(new android.text.method.ScrollingMovementMethod());
 console.setOnTouchListener((v,e)->{v.getParent().requestDisallowInterceptTouchEvent(e.getAction()!=MotionEvent.ACTION_UP&&e.getAction()!=MotionEvent.ACTION_CANCEL);return false;});
 LinearLayout shortcuts=row(pages[3]);
 for(String s:new String[]{"/help","/list","/status"})button(shortcuts,s,v->submit(s));
 button(body,"Открыть последний результат",v->openArtifact());
 projectLabel=text(pages[1],"",19,ACC);
 button(pages[1],"Файлы, сохранённые только в Studio",v->localResults());
 button(pages[1],"Сменить или создать проект",v->project());
 button(pages[1],"Правила и контекст проекта",v->projectRules());
 button(pages[1],"Файлы проекта",v->launch("/tree"));
 button(pages[1],"Экспорт проекта в ZIP",v->launch("/pack"));
 button(pages[1],"Редактор",v->select(3));
 text(pages[1],"Внутренний проект хранится в приложении. Выбранная папка служит для импорта и операций с документами.",14,MUTED);
 editorPage(pages[3]);
 LinearLayout taskOps=row(pages[2]);
 button(taskOps,"Обновить",v->refreshTasks());
 button(taskOps,"Стоп",v->stop());
 EditText number=new EditText(this);number.setHint("Номер задачи");number.setInputType(2);add(pages[2],number);
 button(pages[2],"Продолжить приостановленную",v->{
    try{long id=Long.parseLong(number.getText().toString());
        startForegroundService(new Intent(this,Engine.class).setAction("resume").putExtra("id",id));select(0);}
    catch(NumberFormatException ex){toast("Укажи номер");}
 });
 button(pages[2],"Журнал по номеру",v->{
    try{
        long id=Long.parseLong(number.getText().toString());
        new Thread(()->{
            String log=TaskStore.get(this).audit(id);
            runOnUiThread(()->tasks.setText(log));
        }).start();
    }catch(NumberFormatException ex){toast("Укажи номер");}
 });
 tasks=text(pages[2],"",14,LIGHT);tasks.setTextIsSelectable(true);
 body=pages[4];
 text(body,"ПОДКЛЮЧЕНИЯ",11,MUTED);
 LinearLayout connections=row(body);
 login=button(connections,"ChatGPT",v->login());button(connections,"Telegram",v->telegram());
 code=text(body,"",14,ACC);code.setTextIsSelectable(true);
 button(body,"Разрешить уведомления",v->{if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},7);else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));});
 button(body,"Сбросить правила и отключить папку",v->{
 if(locked())return;resetRules();release();prefs.edit().remove("tree").apply();});
 button(body,"Очистить консоль",v->{synchronized(Engine.class){Engine.journal.setLength(0);Engine.chat.setLength(0);}input.setText("");});
 text(body,"Локальные команды работают без входа. Текст свободных запросов отправляется OpenAI. При автономном запуске одно согласие разрешает отправку результатов и содержимого копий OpenAI на время задачи. В обычном режиме передача результатов подтверждается отдельно. Telegram всегда требует подтверждения. Задачи и история хранятся на телефоне. Очистка консоли не удаляет базу.",13,MUTED);
 text(body,"Почему можно проверить • Встроенный JS работает с отдельным UID. Управление экраном выключено. Проверяй содержимое перед отправкой. Стоп прерывает работу и соединение Telegram.",13,MUTED);
 text(body,"Сохранённые только в Studio файлы исчезнут при удалении приложения или очистке данных. Чтобы оставить копию, выбери файл в «Проектах» и нажми «Поделиться».",13,MUTED);
 button(body,"Лицензии компонентов",v->{
    String[] licenses={"QuickJS","Apache-2.0"};
    new AlertDialog.Builder(this).setTitle("QuickJS и AndroidX").setItems(licenses,(dialog,index)->{
        try(java.io.InputStream stream=getAssets().open("licenses/"+licenses[index]+".txt");
            java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(stream,"UTF-8"))){
            StringBuilder contents=new StringBuilder();String line;
            while((line=reader.readLine())!=null)contents.append(line).append('\n');
            new AlertDialog.Builder(this).setTitle(licenses[index]).setMessage(contents.toString())
                .setPositiveButton("Закрыть",null).show();
        }catch(java.io.IOException ex){toast("Не удалось открыть лицензию");}
    }).show();
 });
 body=shell;
 long selected=getIntent().getLongExtra("showTask",-1);
 if(selected>0)number.setText(""+selected);
 select(selected>0?2:0);
 }
 void resetRules(){SharedPreferences.Editor ed=prefs.edit().putInt("policy",1);for(String k:prefs.getAll().keySet())if(k.startsWith("allow/"))ed.remove(k);ed.apply();}
 void release(){for(UriPermission u:getContentResolver().getPersistedUriPermissions())try{getContentResolver().releasePersistableUriPermission(u.getUri(),(u.isReadPermission()?1:0)|(u.isWritePermission()?2:0));}catch(Exception ignore){}}
 protected void onActivityResult(int request,int result,Intent data){
 super.onActivityResult(request,result,data);
 if(request!=41||result!=RESULT_OK||data==null||data.getData()==null||locked())return;
 try{Uri u=data.getData();int flags=data.getFlags()&3;
 getContentResolver().takePersistableUriPermission(u,flags);
 resetRules();prefs.edit().putString("tree",u.toString()).apply();
 for(UriPermission old:getContentResolver().getPersistedUriPermissions())if(!old.getUri().equals(u))try{getContentResolver().releasePersistableUriPermission(old.getUri(),(old.isReadPermission()?1:0)|(old.isWritePermission()?2:0));}catch(Exception ignore){}
 }catch(Exception e){toast("Не удалось сохранить доступ к папке.");}
 }
 void policy(){if(locked())return;
 new AlertDialog.Builder(this).setTitle("Доступ к рабочей папке").setItems(rules,(d,i)->{
 if(i==2)new AlertDialog.Builder(this).setTitle("Без повторных запросов?").setMessage("Локальные команды и предложения ИИ смогут читать имена и создавать новые файлы в выбранной папке. Прямая команда запуска приложения с открытого экрана Studio сработает без подтверждения. Telegram требует подтверждение.").setNegativeButton("Отмена",null).setPositiveButton("Разрешить",(x,y)->{if(!locked()){resetRules();prefs.edit().putInt("policy",2).apply();}}).show();
 else if(!locked()){resetRules();prefs.edit().putInt("policy",i).apply();}
 }).show();}
 void login(){if(locked())return;
 if(prefs.contains("oauth")){stop();prefs.edit().remove("oauth").remove("client").remove("sub").apply();resetRules();toast("Сеанс завершён");return;}
 new AlertDialog.Builder(this).setTitle("Войти через ChatGPT").setMessage("Откроется auth.openai.com. Запросы к моделям расходуют доступный лимит плана или разрешённые кредиты. Вводи пароль только на странице входа. После подтверждения вернись в приложение.").setPositiveButton("Продолжить",(d,i)->launch("#login")).setNegativeButton("Отмена",null).show();}
 void telegram(){if(locked())return;
 if(Engine.live!=null&&Engine.live.poll!=null){stop();return;}
 EditText field=new EditText(this);field.setInputType(129);field.setSingleLine(true);field.setSaveEnabled(false);
 new AlertDialog.Builder(this).setTitle("Личный бот Telegram").setMessage("Останови прежнюю копию бота. Вставь токен BotFather. Код привязки появится под кнопкой Telegram. Владелец кода получит доступ к диалогу, держи его в секрете. Для отключения нажми Стоп.").setView(field).setPositiveButton("Подключить",(d,i)->{
 String t=field.getText().toString().trim();field.setText("");if(!t.matches("[0-9]{5,16}:[a-zA-Z0-9_-]{20,100}")){toast("Проверь токен");return;}
 Cloud.bot=t;startForegroundService(new Intent(this,Engine.class).setAction("telegram"));
 }).setNegativeButton("Отмена",null).show();}
 void stop(){Engine e=Engine.live;if(e!=null)e.shutdown();}
 void launch(String s){if(s.length()>32000){toast("До 32 000 символов");return;}select(0);startForegroundService(new Intent(this,Engine.class).putExtra("task",s));}
 void appChooser(){
    new Thread(()->{
        try{
            Map<String,String> visibleApps=Launcher.installed(this);
            List<String> rows=new ArrayList<>();
            visibleApps.forEach((pkg,label)->rows.add(AppFacts.clean(label)+"\n"+pkg));
            Collections.sort(rows,String.CASE_INSENSITIVE_ORDER);
            runOnUiThread(()->{
                if(visible!=this)return;
                LinearLayout layout=panel(false);
                EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Название или пакет");
                add(layout,search);
                ListView list=new ListView(this);
                layout.addView(list,new LinearLayout.LayoutParams(-1,dp(300)));
                ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>(rows));
                list.setAdapter(adapter);
                AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Видимые приложения • "+rows.size())
                    .setView(layout).setNegativeButton("Закрыть",null).show();
                list.setOnItemClickListener((p,v,index,id)->{
                    String line=adapter.getItem(index);
                    dialog.dismiss();showAppReport(line.substring(line.lastIndexOf('\n')+1));
                });
                search.addTextChangedListener(new TextWatcher(){
                    public void beforeTextChanged(CharSequence s,int a,int b,int c){}
                    public void onTextChanged(CharSequence s,int a,int b,int c){}
                    public void afterTextChanged(Editable s){
                        String query=s.toString().trim().toLowerCase(Locale.ROOT);
                        adapter.setNotifyOnChange(false);adapter.clear();
                        for(String item:rows)if(item.toLowerCase(Locale.ROOT).contains(query))adapter.add(item);
                        adapter.notifyDataSetChanged();
                    }
                });
            });
        }catch(Exception ex){runOnUiThread(()->toast("Android не вернул список приложений"));}
    }).start();
 }
 void showAppReport(String pkg){
    new Thread(()->{
        try{
            org.json.JSONObject data=AppReport.snapshot(this,pkg);
            String summary=AppReport.describe(data),snapshot=data.toString(2);
            runOnUiThread(()->{
                if(visible!=this)return;
                ScrollView scrollable=new ScrollView(this);
                LinearLayout page=panel(false);scrollable.addView(page);
                page.setPadding(dp(16),dp(10),dp(16),dp(10));
                text(page,summary,15,LIGHT).setTextIsSelectable(true);
                button(page,"Данные JSON",v->new AlertDialog.Builder(this).setTitle(pkg)
                    .setMessage(snapshot).setPositiveButton("Закрыть",null).show());
                button(page,"Системная карточка приложения",v->{
                    try{startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package",pkg,null)));}
                    catch(RuntimeException ex){toast("Карточка недоступна на этом устройстве");}
                });
                EditText goal=new EditText(this);goal.setHint("Что проверить агенту?");goal.setMaxLines(5);
                goal.setText("Изучи app-report.json и приложенные файлы. Что можно проверить и улучшить? Отдели факты от предположений.");
                add(page,goal);
                AlertDialog dialog=new AlertDialog.Builder(this).setTitle(data.optString("label")).setView(scrollable)
                    .setNegativeButton("Закрыть",null).create();
                button(page,"Показать последний результат в этом приложении",v->{
                    dialog.dismiss();
                    select(0);launch("/view_result "+pkg);
                });
                button(page,"Подготовить задачу с отчётом",v->{
                    String task=goal.getText().toString().trim();
                    if(task.isEmpty()){toast("Опиши задачу");return;}
                    if(!prefs.contains("oauth")){login();return;}
                    if(prefs.getInt("policy",1)!=2){toast("Выбери расширенный доступ для автономной задачи");policy();return;}
                    dialog.dismiss();select(0);autonomous(snapshot,task);
                });
                dialog.show();
            });
        }catch(Exception ex){runOnUiThread(()->toast("Не удалось получить данные приложения. Обнови список."));}
    }).start();
 }
 void autonomous(){autonomous(null,input.getText().toString().trim());}
 void autonomous(String snapshot,String request){
    if(request.isEmpty()||request.startsWith("/")||request.startsWith("#")||request.length()>32000){
        toast("Опиши задачу обычными словами");return;
    }
    if(!prefs.contains("oauth")){login();return;}
    if(prefs.getInt("policy",1)!=2){toast("Для автономной задачи выбери расширенный доступ");policy();return;}
    String project=prefs.getString("project","Studio");
    LinearLayout options=panel(false);
    if(snapshot!=null)text(options,"Копия отчёта app-report.json будет доступна OpenAI и войдёт в ZIP.",14,ACC);
    EditText files=new EditText(this);
    add(options,files);
    button(options,"Выбрать файлы проекта",v->{
        new Thread(()->{
            try{
                List<String> all=new Workspace(getFilesDir(),project).files();
                String[] names=all.toArray(new String[0]);
                runOnUiThread(()->{
                    if(visible!=this||!files.isAttachedToWindow())return;
                    if(names.length==0){toast("Проект пуст. Можно начать без файлов.");return;}
                    Set<String> initial=new HashSet<>(Arrays.asList(files.getText().toString().split("\n")));
                    boolean[] chosen=new boolean[names.length];
                    for(int i=0;i<names.length;i++)chosen[i]=initial.contains(names[i]);
                    new AlertDialog.Builder(this).setTitle("Копии • до 8 файлов")
                        .setMultiChoiceItems(names,chosen,(box,i,checked)->chosen[i]=checked)
                        .setNegativeButton("Отмена",null).setPositiveButton("Выбрать",(box,index)->{
                            List<String> selected=new ArrayList<>();
                            for(int i=0;i<names.length;i++)if(chosen[i])selected.add(names[i]);
                            if(selected.size()>8){toast("Выбери до 8 файлов");return;}
                            files.setText(android.text.TextUtils.join("\n",selected));
                        }).show();
                });
            }catch(Exception ex){runOnUiThread(()->toast("Не удалось прочитать проект"));}
        }).start();
    });
    files.setHint("Необязательно • пути файлов проекта, по одному в строке");
    files.setMinLines(2);files.setMaxLines(5);files.setGravity(Gravity.TOP);
    files.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4100)});
    new AlertDialog.Builder(this).setTitle("Одна задача • "+project)
        .setMessage("До 40 ходов или 30 минут. Агент сможет читать и менять копии файлов, запускать изолированный QuickJS и передавать OpenAI запрос, правила, содержимое копий и вывод без новых подтверждений. Не добавляй секреты.\n\nДо 8 файлов UTF-8 по 128 КиБ. ZIP останется в Studio. Отзыв — Стоп.")
        .setView(options).setNegativeButton("Отмена",null).setPositiveButton("Разрешить и запустить",(d,i)->{
            String paths=files.getText().toString();
            new Thread(()->{
                try{
                    String key=TaskSpace.create(getFilesDir(),project,paths);
                    if(snapshot!=null)AppFacts.attach(TaskSpace.open(getFilesDir(),key),snapshot);
                    runOnUiThread(()->{
                        if(visible!=this||!project.equals(prefs.getString("project","Studio"))){
                            toast("Экран или проект изменился. Задача не запущена.");return;
                        }
                        startForegroundService(new Intent(this,Engine.class).setAction("workspace")
                            .putExtra("work",key).putExtra("project",project).putExtra("task",request));
                        if(snapshot==null&&request.equals(input.getText().toString().trim()))input.setText("");
                    });
                }catch(Exception ex){runOnUiThread(()->toast("Не удалось скопировать файлы. Проверь пути, кодировку и размер."));}
            }).start();
        }).show();
 }
 void submit(String s){
    if(s.isEmpty()||s.startsWith("#")||s.length()>32000){toast("Проверь запрос");return;}
    input.setText("");launch(s);
 }
 void renderAsk(){
 Engine ticket=Engine.live;
 final long id=ticket==null?0:ticket.approval;
 shownId=id;
 shown=Engine.question;askBox.removeAllViews();askBox.setVisibility(shown.isEmpty()?8:0);
 if(shown.isEmpty()||ticket==null)return;select(0);
 text(askBox,shown,16,LIGHT);
 if(ticket.requestOpen){

 accent(button(askBox,"Открыть сейчас",v->ticket.reply(id,"launch")));
 }else if(Engine.permission){
 accent(button(askBox,"Разрешить один раз",v->ticket.reply(id,"once")));
 if(!ticket.remote&&!Engine.draft.startsWith("/plan")&&!Engine.draft.startsWith("#")){
    button(askBox,"Для этой задачи и аргументов",v->ticket.reply(id,"task"));
    button(askBox,"Те же параметры на 30 дней",v->ticket.reply(id,"always"));
 }
 if(!Engine.draft.startsWith("#"))button(askBox,"Исправить в консоли",v->{input.setText(Engine.draft);ticket.reply(id,"deny");input.requestFocus();});
 }else{
 EditText a=new EditText(this);a.setHint("Твой ответ");add(askBox,a);
 accent(button(askBox,"Ответить",v->{String t=a.getText().toString().trim();if(!t.isEmpty())ticket.reply(id,t);}));
 }
 button(askBox,"Отклонить",v->ticket.reply(id,"deny"));
 scroll.post(()->scroll.smoothScrollTo(0,askBox.getTop()-dp(48)));
 }
 final Runnable update=new Runnable(){public void run(){
 refreshPhotos();
 Engine running=Engine.live;
 steerButton.setVisibility(running!=null&&running.steeringId>0?View.VISIBLE:View.GONE);
 state.setText("●  "+Engine.stage);
 projectLabel.setText("Проект • "+prefs.getString("project","Studio"));
 model.setText(new String[]{"Terra 6.1","Sol 6.2"}[Math.min(1,prefs.getInt("model",0))]);
 policy.setText(rules[prefs.getInt("policy",1)]);
 String path=prefs.getString("tree","");
 folder.setText(path.isEmpty()?"＋ Подключить внешнюю папку":"Папка  ·  "+Uri.parse(path).getLastPathSegment());
 login.setText(!prefs.contains("oauth")?"Войти в ChatGPT":"Выйти из GPT");
 code.setText(!Engine.pair.isEmpty()?"/start "+Engine.pair:Engine.live!=null&&Engine.live.owner!=0?"Telegram подключён":"");
 if(current==3){
    String log=Engine.history();
    if(!log.contentEquals(console.getText())){
        console.setText(log);
        console.post(()->{if(console.getLayout()!=null)console.scrollTo(0,Math.max(0,console.getLayout().getHeight()-console.getHeight()));});
    }
 }
 String journal=Engine.conversation();if(journal.isEmpty())journal="Проект готов. Внешняя папка не обязательна.\n"+(prefs.contains("oauth")?"Опиши, что нужно сделать.":"Для свободных запросов войди в ChatGPT. Команды /help доступны сразу.");
 if(!journal.contentEquals(history.getText())){history.setText(journal);history.post(()->{if(history.getLayout()!=null)history.scrollTo(0,Math.max(0,history.getLayout().getHeight()-history.getHeight()+dp(24)));});}
 if(!shown.equals(Engine.question)||(Engine.live!=null&&shownId!=Engine.live.approval))renderAsk();
 h.postDelayed(this,350);
 }};
 protected void onResume(){super.onResume();visible=this;shown="!";if(checkSelfPermission(Photos.permissions()[0])!=0&&(Build.VERSION.SDK_INT<34||checkSelfPermission(Photos.PART)!=0))Photos.results=Collections.emptyList();update.run();}
 protected void onPause(){
    if(visible==this)visible=null;
    h.removeCallbacks(update);
    ++photoGeneration;
    shownCards=null;
    cards.removeAllViews();
    super.onPause();
 }
}
