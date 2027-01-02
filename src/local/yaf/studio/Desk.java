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
 static final int BG=0xff141414,CARD=0xff262626,LIGHT=0xfff3f3f3,MUTED=0xffa2a2a2,ACC=0xffeeeeee;
 SharedPreferences prefs;LinearLayout body,askBox;ScrollView scroll;
 ChatSurface chat;
 TextView console,code;Button model,policy,folder,login,autopilot;EditText input;
 LinearLayout cards;
 LinearLayout[] pages=new LinearLayout[5];

 int current;
 EditText file,editor;
 TextView projectLabel;
 long shownId;
 void select(int selected){
    current=selected;
    for(int i=0;i<5;i++){
        pages[i].setVisibility(i==selected?View.VISIBLE:View.GONE);
    }
    chat.select(selected);
    if(selected==0)chat.bottom();else scroll.scrollTo(0,0);
 }
 @Override public void onBackPressed(){
    if(chat.closeMenu())return;
    if(current!=0)select(0);else super.onBackPressed();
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
        File[] items=dir.listFiles(f->f.isFile()&&f.getName().matches("Yaf-[a-f0-9]{8}[.](png|pdf|zip|mp4|apk)"));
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
        WorkspaceProvider.enable(this,false);
        prefs.edit().putString("project",value).apply();
        chat.switchTo(prefs.getString(chat.threadPref(),UUID.randomUUID().toString()));
        Photos.results=Collections.emptyList();refreshPhotos();
        editor.setText("");file.setText("main.js");
    }).setNegativeButton("Отмена",null).show();
 }
 void browse(){
    String project=prefs.getString("project","Studio");
    new Thread(()->{
        try{
            Workspace workspace=new Workspace(getFilesDir(),project);
            String[] files=workspace.files().toArray(new String[0]);
            runOnUiThread(()->{
                if(isDestroyed()||!project.equals(prefs.getString("project","Studio")))return;
                if(files.length==0){toast("Проект пуст. Создай файл в редакторе или попроси агента.");return;}
                new AlertDialog.Builder(this).setTitle(project+"  ·  "+files.length).setItems(files,(dialog,index)->{
                    String path=files[index];
                    String[] actions=(path.endsWith(".js")||path.toLowerCase(java.util.Locale.ROOT).endsWith(".py"))?new String[]{"Открыть в редакторе","Изменения","Запустить"}:new String[]{"Открыть в редакторе","Изменения"};
                    new AlertDialog.Builder(this).setTitle(path).setItems(actions,(box,i)->{
                        if(!project.equals(prefs.getString("project","Studio")))return;
                        if(i==1){launch("/diff "+path);return;}
                        if(i==2){launch("/run "+path);return;}
                        new Thread(()->{
                            try{
                                String body=workspace.read(path);
                                runOnUiThread(()->{
                                    if(isDestroyed()||!project.equals(prefs.getString("project","Studio")))return;
                                    Runnable open=()->{file.setText(path);editor.setText(body);select(3);editor.requestFocus();};
                                    if(editor.length()==0)open.run();
                                    else new AlertDialog.Builder(this).setTitle("Заменить текст редактора?").setMessage("Несохранённые изменения будут потеряны.").setNegativeButton("Отмена",null).setPositiveButton("Открыть",(b,k)->open.run()).show();
                                });
                            }catch(Exception ex){runOnUiThread(()->toast("Нужен текст UTF-8 до 128 КиБ"));}
                        }).start();
                    }).show();
                }).show();
            });
        }catch(Exception ex){runOnUiThread(()->toast("Не удалось прочитать проект"));}
    }).start();
 }
 void editorPage(LinearLayout page){
    text(page,"JS + PY   /   ЛОКАЛЬНЫЙ РЕДАКТОР",12,ACC);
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
    accent(button(ops,"Запуск",v->launch((file.getText().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".py")?"/py ":"/js ")+editor.getText())));
    LinearLayout versions=row(page);
    button(versions,"Изменения",v->launch("/diff "+file.getText()));
    button(versions,"Откатить",v->launch("/undo "+file.getText()));
    text(page,"Запуск выполняет текст редактора. print() выводит результат. Сеть и файлы недоступны. Файл .py запускается в MicroPython (куча 4 МиБ), .js в QuickJS (24 МиБ).",13,MUTED);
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
 String[] rules={"Только чтение","С подтверждением","Auto · расширенный доступ"};
 int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 GradientDrawable fill(int c){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(15));return d;}
 LinearLayout panel(boolean row){LinearLayout l=new LinearLayout(this);l.setOrientation(row?0:1);return l;}
 void addChip(LinearLayout parent,TextView view){
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(dp(4),dp(4),dp(4),dp(4));parent.addView(view,lp);
 }
 void add(LinearLayout p,View v){boolean row=p.getOrientation()==0;LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row?0:-1,-2,row?1:0);lp.setMargins(dp(3),dp(3),dp(3),dp(3));p.addView(v,lp);}
 TextView text(LinearLayout p,String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextColor(color);v.setTextSize(size);add(p,v);return v;}
 RippleDrawable touch(int color){
    GradientDrawable shape=fill(color);shape.setCornerRadius(dp(color==CARD?16:24));
    if(color==CARD)shape.setStroke(dp(1),0xff373737);
    return new RippleDrawable(android.content.res.ColorStateList.valueOf(color==ACC?0x30000000:0x26ffffff),shape,null);
 }
 Button button(LinearLayout p,String s,View.OnClickListener act){
 Button b=new Button(this);b.setBackground(touch(CARD));b.setStateListAnimator(null);b.setTypeface(Typeface.create("sans-serif-medium",0));b.setLetterSpacing(0);b.setTextColor(LIGHT);b.setAllCaps(false);b.setText(s);b.setTextSize(14);b.setMinHeight(dp(48));b.setPadding(dp(12),dp(9),dp(12),dp(9));b.setGravity(Gravity.CENTER);b.setOnClickListener(act);b.setFilterTouchesWhenObscured(true);add(p,b);return b;}
 LinearLayout row(LinearLayout parent){LinearLayout r=panel(true);add(parent,r);return r;}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 void accent(Button b){b.setBackground(touch(ACC));b.setTextColor(BG);}
 boolean locked(){if(Engine.busy){toast("Сначала заверши задачу или нажми Стоп");return true;}return false;}
 public void onCreate(Bundle bundle){
 super.onCreate(bundle);
 getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
 prefs=getSharedPreferences("studio",0);
 Engine.channels(this);
 if(Engine.live==null)TaskStore.get(this).recover();
 chat=new ChatSurface(this);chat.build();
 LinearLayout shell=body;
 body=pages[0];
 policy=button(pages[4],"",v->policy());
 autopilot=button(pages[4],"",v->agentMode());
 folder=button(pages[1],"",v->{if(!locked())startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(1|2|64|128),41);});
 askBox=panel(false);askBox.setBackground(fill(CARD));askBox.setPadding(dp(10),dp(10),dp(10),dp(10));add(body,askBox);
 askBox.setVisibility(View.GONE);
 button(pages[4],"Календарь · фоновая работа",v->CalendarAccess.configure(this));
 button(pages[4],"Медиасессии · фоновое управление",v->PlayerAccess.configure(this));
 button(pages[4],"Приложения и диагностика",v->appChooser());
 LinearLayout apps=row(pages[4]);
 button(apps,"Открыть галерею",v->{launch("/open Галерея");});
 button(apps,"Доступ к фото",v->requestPermissions(Photos.permissions(),42));
 cards=panel(false);add(body,cards);
 text(pages[3],"YafOS  /  JS · Python · WASM · x86-64",16,ACC);
 EditText command=new EditText(this);
 command.setHint("ls /work");command.setSingleLine(true);command.setTypeface(Typeface.MONOSPACE);
 command.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
 command.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1024)});
 add(pages[3],command);
 Runnable execute=()->{
    String line=command.getText().toString().trim();if(line.isEmpty())return;
    startForegroundService(new Intent(this,Engine.class).putExtra("task","/yaf "+line));
    command.setText("");
 };
 command.setOnEditorActionListener((view,action,event)->{
    if(action==android.view.inputmethod.EditorInfo.IME_ACTION_GO){execute.run();return true;}return false;
 });
 LinearLayout controls=row(pages[3]);
 button(controls,"Запуск",v->execute.run());
 button(controls,"История",v->{
    String last=prefs.getString("yaf/"+prefs.getString("project","Studio")+"/history","");
    if(last.isEmpty()){toast("Нет команд");return;}
    String[] lines=last.split("\\n");
    chat.sheet("История YafOS",lines,i->{command.setText(lines[i]);command.setSelection(lines[i].length());});
 });
 button(controls,"Стоп",v->stop());
 text(pages[3],"ЖУРНАЛ ВЫПОЛНЕНИЯ",12,ACC);
 console=text(pages[3],"",13,LIGHT);console.setTypeface(Typeface.MONOSPACE);console.setTextIsSelectable(true);
 console.setMaxHeight(dp(260));console.setMovementMethod(new android.text.method.ScrollingMovementMethod());
 console.setOnTouchListener((v,e)->{v.getParent().requestDisallowInterceptTouchEvent(e.getAction()!=MotionEvent.ACTION_UP&&e.getAction()!=MotionEvent.ACTION_CANCEL);return false;});
 LinearLayout shortcuts=row(pages[3]);
 for(String s:new String[]{"help","ls /","env"})button(shortcuts,s,v->{command.setText(s);execute.run();});
 button(pages[3],"Самопроверка WASM и x86-64",v->{
    startForegroundService(new Intent(this,Engine.class).putExtra("task","/yaf selftest"));
 });
 button(pages[3],"Yaf Tools · локальные формы",v->ToolForm.choose(this));
 button(pages[3],"Нагрузка YafOS",v->chat.sheet("Профиль для YafOS run",new String[]{"Экономичный","Сбалансированный","Производительность"},i->{
    prefs.edit().putInt("yafMode",i).apply();toast("Профиль сохранён");
 }));
 button(pages[1],"Доступ через системные Файлы",v->{
    if(prefs.contains("workspaceEpoch")){WorkspaceProvider.enable(this,false);toast("Доступ отключён");return;}
    new AlertDialog.Builder(this).setTitle("Открыть проект в «Файлах»?")
        .setMessage("Системный выбор файлов покажет текущий проект. Другие приложения смогут читать выбранные тобой документы. Для отключения нажми сюда ещё раз. Уже полученные копии останутся у получателей.")
        .setNegativeButton("Отмена",null).setPositiveButton("Только чтение",(dlg,i)->{WorkspaceProvider.enable(this,true);toast("Доступ включён");}).show();
 });
 button(pages[1],"Сборки приложений",v->BuildShelf.show(this));
 button(pages[1],"Открыть последний результат",v->openArtifact());
 projectLabel=text(pages[1],"",19,ACC);
 button(pages[1],"Файлы, сохранённые только в Studio",v->localResults());
 button(pages[1],"Сменить или создать проект",v->project());
 button(pages[1],"Память агента",v->ProjectMemory.show(this));
 button(pages[1],"Правила и контекст проекта",v->projectRules());
 button(pages[1],"Папки приложений",v->AppFolders.show(this));
 button(pages[1],"Файлы и программы",v->browse());
 button(pages[1],"Экспорт проекта в ZIP",v->launch("/pack"));
 button(pages[1],"Редактор",v->select(3));
 text(pages[1],"Внутренний проект хранится в приложении. Выбранная папка служит для импорта и операций с документами.",14,MUTED);
 editorPage(pages[3]);
 body=pages[4];
 text(body,"ПОДКЛЮЧЕНИЯ",11,MUTED);
 LinearLayout connections=row(body);
 login=button(connections,"ChatGPT",v->login());button(connections,"Telegram",v->telegram());
 button(body,"Проверить связь с GPT",v->{
    if(locked())return;
    if(!prefs.contains("oauth")){toast("Сначала войди через ChatGPT");return;}
    new AlertDialog.Builder(this).setTitle("Проверка GPT")
        .setMessage("Модель вызовет тестовый инструмент и сложит два числа. До двух запросов к выбранной модели. Расходуется лимит аккаунта. История чата и файлы проекта не отправляются.")
        .setPositiveButton("Запустить",(dialog,which)->launch("#diagnostic"))
        .setNegativeButton("Отмена",null).show();
 });
 code=text(body,"",14,ACC);code.setTextIsSelectable(true);
 button(body,"Разрешить уведомления",v->{if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},7);else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));});
 button(body,"Сбросить правила и отключить папку",v->{
 if(locked())return;resetRules();String old=prefs.getString("tree","");prefs.edit().remove("tree").apply();if(!old.isEmpty())AppFolders.release(this,prefs,Uri.parse(old));});
 button(body,"Очистить консоль",v->{synchronized(Engine.class){Engine.journal.setLength(0);Engine.chat.setLength(0);}input.setText("");});
 text(body,"Локальные команды работают без входа. OpenAI получает текст запроса и до 8 последних обычных пар сообщений этого чата. Новый чат начинает отдельную историю. При автономном запуске одно согласие разрешает отправку результатов и содержимого копий OpenAI на время задачи. Auto с контекстом разрешает передачу OpenAI данных проекта и вывода программ до сброса. Веб-поиск передаёт запрос DuckDuckGo. Чтение страниц и загрузки связываются с выбранными сайтами. Auto с контекстом также передаёт модели прочитанные веб-данные. Поиск Wikimedia отправляет подтверждённый запрос в Википедию или Commons. Telegram всегда требует подтверждения. Задачи и история хранятся на телефоне. Очистка консоли не удаляет базу.",13,MUTED);
 text(body,"Почему можно проверить • Встроенный JS работает с отдельным UID. Управление экраном выключено. Проверяй содержимое перед отправкой. Стоп прерывает работу и соединение Telegram.",13,MUTED);
 text(body,"Сохранённые только в Studio файлы исчезнут при удалении приложения или очистке данных. Чтобы оставить копию, выбери файл в «Проектах» и нажми «Поделиться».",13,MUTED);
 button(body,"Лицензии компонентов",v->{
    String[] licenses={"QuickJS","MicroPython","Apache-2.0","jsoup"};
    new AlertDialog.Builder(this).setTitle("QuickJS, MicroPython, AndroidX, OkHttp, Okio и jsoup").setItems(licenses,(dialog,index)->{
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

 select(selected>0?2:0);
 }
 void resetRules(){SharedPreferences.Editor ed=prefs.edit().putInt("policy",1);for(String k:prefs.getAll().keySet())if(k.startsWith("allow/"))ed.remove(k);ed.apply();}
 protected void onActivityResult(int request,int result,Intent data){
 super.onActivityResult(request,result,data);
 if(request==AppFolders.PICK){AppFolders.picked(this,result,data);return;}
 if(request>=TextExchange.REQUEST){TextExchange.receive(request,result,data);return;}
 if(request==72){if(result==RESULT_OK&&data!=null)chat.attachments.selected(data);return;}
 if(request!=41||result!=RESULT_OK||data==null||data.getData()==null||locked())return;
 try{Uri u=data.getData();int flags=data.getFlags()&3;
 getContentResolver().takePersistableUriPermission(u,flags);
 resetRules();prefs.edit().putString("tree",u.toString()).apply();
 for(UriPermission old:getContentResolver().getPersistedUriPermissions())if(!AppFolders.held(prefs,old.getUri()))try{getContentResolver().releasePersistableUriPermission(old.getUri(),(old.isReadPermission()?1:0)|(old.isWritePermission()?2:0));}catch(Exception ignore){}
 }catch(Exception e){toast("Не удалось сохранить доступ к папке.");}
 }
 void autoMode(boolean share){
    if(locked())return;
    resetRules();prefs.edit().putInt("policy",2).putBoolean("allow/publicWeb",share).putBoolean("allow/appInfo",share).putBoolean("allow/projectContext",share).apply();
 }
 void agentMode(){
    if(!TaskStore.permit(prefs).isEmpty()){
        prefs.edit().remove("allow/agentRun").apply();
        stop();
        toast("Автопродолжение выключено");
        return;
    }
    if(locked())return;
    if(!prefs.contains("oauth")){login();return;}
    if(prefs.getInt("policy",1)!=2||!prefs.getBoolean("allow/projectContext",false)){
        toast("Сначала выбери Auto → С контекстом для доверенного проекта.");
        policy();return;
    }
    String project=prefs.getString("project","Studio");
    new AlertDialog.Builder(this).setTitle("Автопродолжение • "+project)
        .setMessage("Для новых текстовых задач в этом проекте. Агент сможет повторять запросы при обрыве связи и продолжить при следующем открытии Studio после остановки процесса. До 48 запросов к модели за 30 минут на задачу, включая повторы. Расходуется лимит аккаунта. До трёх автоматических восстановлений.\n\nЗапись с неизвестным результатом и ожидание разрешения требуют проверки. Кнопка Стоп отменяет текущее продолжение. Отключение режима остановит службу и очередь.")
        .setNegativeButton("Отмена",null).setPositiveButton("Включить",(d,i)->{
            if(!locked()&&project.equals(prefs.getString("project","Studio"))&&prefs.getInt("policy",1)==2&&
                prefs.getBoolean("allow/projectContext",false)&&prefs.contains("oauth"))
                prefs.edit().putString("allow/agentRun",UUID.randomUUID().toString()).apply();
        }).show();
 }
 void policy(){if(locked())return;
 chat.sheet("Доступ к проекту",rules,i->{
 if(i==2){
 String tree=prefs.getString("tree","");
 String project=prefs.getString("project","Studio");
 CheckBox input=new CheckBox(this);
 input.setText("С контекстом · разрешить просмотр и импорт из этой папки и вложенных папок. Имена и содержимое копий могут передаваться OpenAI.\n"+AppFacts.clean(Uri.decode(tree)));
 CheckBox output=new CheckBox(this);
 output.setText("Разрешить фоновую запись готовых результатов Studio в подключённую папку без вопросов. Папка может синхронизироваться с облаком.");
 AlertDialog.Builder choice=new AlertDialog.Builder(this);
 if(!tree.isEmpty()){
    LinearLayout grants=new LinearLayout(this);
    grants.setOrientation(LinearLayout.VERTICAL);
    grants.addView(input);grants.addView(output);
    ScrollView scroll=new ScrollView(this);scroll.addView(grants);choice.setView(scroll);
 }
 choice.setTitle("Auto · "+prefs.getString("project","Studio"))
 .setMessage("Без повторных вопросов • чтение, правки со снимками, изолированный JavaScript, локальный поиск фото и приложений, создание файлов, прямые загрузки по твоей ссылке и монтаж.\n\nС контекстом разрешён поиск по словам задания в DuckDuckGo и Wikimedia, чтение найденных сайтов и скачивание по найденным ссылкам по запросу. Найденные изображения и видео Wikimedia можно автоматически загрузить в проект и общие Загрузки для задачи. OpenAI получает страницы, результаты поиска, названия и пакеты видимых приложений, отчёты об их версиях, подписях, устройстве и поддерживаемых действиях. Не вводи секреты. OpenAI также получает содержимое прочитанных файлов проекта, включая текстовые вложения, изменения и вывод программ. Выбирай только для доверенного проекта без секретов. Действует до смены режима, папки или проекта. Архивы и документы могут сохраняться в общие загрузки. Передача фото, публикация и Telegram требуют отдельного решения.")
 .setNegativeButton("Отмена",null).setNeutralButton("Только локально",(x,y)->autoMode(false))
 .setPositiveButton("С контекстом",(x,y)->{
    if(locked())return;
    if(!project.equals(prefs.getString("project","Studio"))||!tree.equals(prefs.getString("tree","")))return;
    autoMode(true);
    if(input.isChecked())prefs.edit().putString("allow/inputTree/"+project,tree).apply();
    if(output.isChecked()&&tree.equals(prefs.getString("tree","")))prefs.edit().putString("allow/outputTree",tree).apply();
 }).show();}

 else if(!locked()){resetRules();prefs.edit().putInt("policy",i).apply();}
 });}
 void login(){if(locked())return;
 if(prefs.contains("oauth")){stop();prefs.edit().remove("oauth").remove("client").remove("sub").apply();resetRules();toast("Сеанс завершён");return;}
 new AlertDialog.Builder(this).setTitle("Войти через ChatGPT").setMessage("Откроется auth.openai.com. Внутри чата до 8 последних обычных запросов и ответов снова передаются OpenAI для контекста. Новый чат начинает отдельную историю. Запросы к моделям расходуют доступный лимит плана или разрешённые кредиты. Вводи пароль только на странице входа. После подтверждения вернись в приложение.").setPositiveButton("Продолжить",(d,i)->launch("#login")).setNegativeButton("Отмена",null).show();}
 void telegram(){if(locked())return;
 if(Engine.live!=null&&Engine.live.poll!=null){stop();return;}
 EditText field=new EditText(this);field.setInputType(129);field.setSingleLine(true);field.setSaveEnabled(false);
 new AlertDialog.Builder(this).setTitle("Личный бот Telegram").setMessage("Останови прежнюю копию бота. Вставь токен BotFather. Код привязки появится под кнопкой Telegram. Владелец кода получит доступ к диалогу, держи его в секрете. Для отключения нажми Стоп.").setView(field).setPositiveButton("Подключить",(d,i)->{
 String t=field.getText().toString().trim();field.setText("");if(!t.matches("[0-9]{5,16}:[a-zA-Z0-9_-]{20,100}")){toast("Проверь токен");return;}
 Cloud.bot=t;startForegroundService(new Intent(this,Engine.class).setAction("telegram"));
 }).setNegativeButton("Отмена",null).show();}
 void stop(){Engine e=Engine.live;if(e!=null)e.shutdown();}
 void launch(String s){if(s.length()>32000){toast("До 32 000 символов");return;}select(0);startForegroundService(new Intent(this,Engine.class).putExtra("task",s).putExtra("thread",chat.thread));}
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
                if(ThemePanel.supports(this))button(page,"Свой ярлык на рабочем столе",v->{
                    dialog.dismiss();ThemePanel.launcher(this,pkg,data.optString("label"));
                });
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
            String targetChat=chat.thread;
            new Thread(()->{
                try{
                    String key=TaskSpace.create(getFilesDir(),project,paths);
                    if(snapshot!=null)AppFacts.attach(TaskSpace.open(getFilesDir(),key),snapshot);
                    runOnUiThread(()->{
                        if(visible!=this||!targetChat.equals(chat.thread)||!project.equals(prefs.getString("project","Studio"))){
                            toast("Экран или проект изменился. Задача не запущена.");return;
                        }
                        startForegroundService(new Intent(this,Engine.class).setAction("workspace")
                            .putExtra("thread",targetChat).putExtra("work",key).putExtra("project",project).putExtra("task",request));
                        if(snapshot==null&&request.equals(input.getText().toString().trim()))input.setText("");
                    });
                }catch(Exception ex){runOnUiThread(()->toast("Не удалось скопировать файлы. Проверь пути, кодировку и размер."));}
            }).start();
        }).show();
 }
 void submit(String s){
    if(s.isEmpty()||s.startsWith("#")||s.length()>32000){toast("Проверь запрос");return;}
    if(!prefs.contains("oauth")&&!Navigation.route(s).startsWith("/")&&Navigation.target(s).isEmpty()){
        login();return;
    }
    input.setText("");select(0);chat.enqueue(s);
 }
 void renderAsk(){
 Engine ticket=Engine.live;
 final long id=ticket==null?0:ticket.approval;
 shownId=id;
 shown=Engine.question;askBox.removeAllViews();askBox.setVisibility(shown.isEmpty()?8:0);
 if(shown.isEmpty()||ticket==null)return;
 TaskStore.Job pending=ticket.job;
 if(pending!=null&&!pending.thread.isEmpty()&&!pending.thread.equals(chat.thread))chat.switchTo(pending.thread);
 select(0);
 TextView preview=text(askBox,shown,15,LIGHT);
 preview.setMaxLines(3);preview.setEllipsize(TextUtils.TruncateAt.END);
 preview.setPadding(dp(12),dp(10),dp(12),dp(10));preview.setBackground(fill(CARD));
 final String full=shown;
 if(full.length()>70||full.contains("\n"))button(askBox,"Показать полностью  ›",v->chat.expand("Запрос агента",full));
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
 scroll.post(()->scroll.smoothScrollTo(0,pages[0].getTop()+askBox.getTop()));
 }
 final Runnable update=new Runnable(){public void run(){
 refreshPhotos();
 chat.tick();
 projectLabel.setText("Проект • "+prefs.getString("project","Studio"));
 model.setText(ModelSheet.caption(Engine.selected(prefs)));
 autopilot.setText("Автопродолжение · "+(TaskStore.permit(prefs).isEmpty()?"выкл":"вкл"));
 policy.setText(rules[prefs.getInt("policy",1)]+(prefs.getBoolean("allow/projectContext",false)?" · контекст включён":""));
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
 if(!shown.equals(Engine.question)||(Engine.live!=null&&shownId!=Engine.live.approval))renderAsk();
 h.postDelayed(this,350);
 }};
 void recoverWhenVisible(){
    if(Engine.live!=null)return;
    new Thread(()->{
        try{
            if(!TaskStore.get(this).unfinished())return;
            runOnUiThread(()->{
                if(visible!=this||isFinishing()||isDestroyed()||Engine.live!=null)return;
                try{startForegroundService(new Intent(this,Engine.class).setAction("restore"));}
                catch(IllegalStateException ex){toast("Открой Studio для продолжения задач.");}
            });
        }catch(android.database.SQLException ignored){runOnUiThread(()->toast("Журнал задач недоступен"));}
    },"studio-recover").start();
 }
 @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
    super.onRequestPermissionsResult(code,names,results);
    if(code==74){
        if(checkSelfPermission(CalendarAccess.READ)==0)CalendarAccess.choose(this,prefs.getString("project","Studio"));
        else toast("Нет доступа к календарю");
    }
 }
 protected void onResume(){super.onResume();visible=this;recoverWhenVisible();shown="!";if(checkSelfPermission(Photos.permissions()[0])!=0&&(Build.VERSION.SDK_INT<34||checkSelfPermission(Photos.PART)!=0))Photos.results=Collections.emptyList();update.run();}
 protected void onPause(){
    chat.saveDraft();
    if(visible==this)visible=null;
    h.removeCallbacks(update);
    ++photoGeneration;
    shownCards=null;
    cards.removeAllViews();
    super.onPause();
 }
}
