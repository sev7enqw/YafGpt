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
public class Desk extends Activity {
 static final int BG=0xff0c1016,CARD=0xff17212c,LIGHT=0xffedf3fa,MUTED=0xffa4b8cb,ACC=0xff86eed0;
 SharedPreferences prefs;LinearLayout body,askBox;ScrollView scroll;
 TextView history,state,question,code;Button model,policy,folder,login;EditText input;
 LinearLayout cards;
 java.util.List<Photos.Card> shownCards;
 void refreshPhotos(){
    java.util.List<Photos.Card> results=Photos.results;
    if(shownCards==results)return;
    shownCards=results;
    cards.removeAllViews();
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
 String[] rules={"Только чтение","С подтверждением","Полный доступ к папке"};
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
 scroll=new ScrollView(this);scroll.setBackgroundColor(BG);scroll.setFillViewport(true);
 body=panel(false);scroll.addView(body);setContentView(scroll);
 body.setPadding(dp(13),dp(42),dp(13),dp(52));
 text(body,"YafGpt   /   Studio 0.11 RC",25,LIGHT).setTypeface(Typeface.DEFAULT_BOLD);
 state=text(body,"",14,ACC);
 LinearLayout top=row(body);
 model=button(top,"",v->{
 if(locked())return;
 new AlertDialog.Builder(this).setTitle("Модель").setItems(Engine.models,(d,i)->prefs.edit().putInt("model",i).apply()).show();});
 policy=button(top,"",v->policy());
 folder=button(body,"",v->{if(!locked())startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(1|2|64|128),41);});
 askBox=panel(false);askBox.setBackground(fill(0xff223b40));askBox.setPadding(dp(10),dp(10),dp(10),dp(10));add(body,askBox);
 text(body,"КОНСОЛЬ   /   ПЛАН И РЕЗУЛЬТАТ",11,MUTED);
 history=text(body,"",14,LIGHT);history.setTypeface(Typeface.MONOSPACE);history.setTextIsSelectable(true);
 history.setMinHeight(dp(112));history.setMaxHeight(dp(230));history.setBackground(fill(0xff080c11));history.setPadding(dp(12),dp(12),dp(12),dp(12));
 history.setMovementMethod(new android.text.method.ScrollingMovementMethod());
 history.setOnTouchListener((v,e)->{v.getParent().requestDisallowInterceptTouchEvent(e.getAction()!=MotionEvent.ACTION_UP&&e.getAction()!=MotionEvent.ACTION_CANCEL);return false;});
 input=new EditText(this);input.setTextSize(16);input.setHint("Задача или /help");input.setMaxLines(5);input.setSaveEnabled(false);add(body,input);
 LinearLayout send=row(body);accent(button(send,"Выполнить",v->submit(input.getText().toString().trim())));
 button(send,"Стоп",v->stop());
 LinearLayout apps=row(body);
 button(apps,"Открыть галерею",v->{if(!locked())Launcher.open(this,"Галерея",null);});
 button(apps,"Доступ к фото",v->requestPermissions(Photos.permissions(),42));
 cards=panel(false);add(body,cards);
 LinearLayout shortcuts=row(body);
 for(String s:new String[]{"/help","/list","/status"})button(shortcuts,s,v->submit(s));
 button(body,"Пример плана",v->{if(input.length()==0)input.setText("/plan\n/note Пример заметки\n/zip $prev");});
 text(body,"ПОДКЛЮЧЕНИЯ",11,MUTED);
 LinearLayout connections=row(body);
 login=button(connections,"ChatGPT",v->login());button(connections,"Telegram",v->telegram());
 code=text(body,"",14,ACC);code.setTextIsSelectable(true);
 button(body,"Разрешить уведомления",v->{if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},7);else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));});
 button(body,"Сбросить правила и отключить папку",v->{
 if(locked())return;resetRules();release();prefs.edit().remove("tree").apply();});
 button(body,"Очистить журнал",v->{synchronized(Engine.class){Engine.journal.setLength(0);}input.setText("");});
 text(body,"Локальные команды работают без входа. Текст задач для ИИ отправляется OpenAI. Файлы остаются в выбранной папке. Для удалённых команд результат передаётся Telegram. Действия ограничены набором /help.",13,MUTED);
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
 if(i==2)new AlertDialog.Builder(this).setTitle("Без повторных запросов?").setMessage("Локальные команды и предложения ИИ смогут читать имена и создавать новые файлы в выбранной папке. Telegram всё равно потребует подтверждение.").setNegativeButton("Отмена",null).setPositiveButton("Разрешить",(x,y)->{if(!locked()){resetRules();prefs.edit().putInt("policy",2).apply();}}).show();
 else if(!locked()){resetRules();prefs.edit().putInt("policy",i).apply();}
 }).show();}
 void login(){if(locked())return;
 if(!Cloud.token.isEmpty()){stop();Cloud.token="";resetRules();toast("Сеанс завершён");return;}
 new AlertDialog.Builder(this).setTitle("Войти через ChatGPT").setMessage("Откроется auth.openai.com. Запросы к моделям расходуют доступный лимит плана или разрешённые кредиты. Вводи пароль только на странице входа. После подтверждения вернись в приложение.").setPositiveButton("Продолжить",(d,i)->launch("#login")).setNegativeButton("Отмена",null).show();}
 void telegram(){if(locked())return;
 if(Engine.live!=null&&Engine.live.poll!=null){stop();return;}
 EditText field=new EditText(this);field.setInputType(129);field.setSingleLine(true);field.setSaveEnabled(false);
 new AlertDialog.Builder(this).setTitle("Личный бот Telegram").setMessage("Останови прежнюю копию бота. Вставь токен BotFather. Код привязки появится под кнопкой Telegram. Владелец кода получит доступ к диалогу, держи его в секрете. Для отключения нажми Стоп.").setView(field).setPositiveButton("Подключить",(d,i)->{
 String t=field.getText().toString().trim();field.setText("");if(!t.matches("[0-9]{5,16}:[a-zA-Z0-9_-]{20,100}")){toast("Проверь токен");return;}
 Cloud.bot=t;startForegroundService(new Intent(this,Engine.class).setAction("telegram"));
 }).setNegativeButton("Отмена",null).show();}
 void stop(){Engine e=Engine.live;if(e!=null)e.shutdown();}
 void launch(String s){if(locked())return;startForegroundService(new Intent(this,Engine.class).putExtra("task",s));}
 void submit(String s){if(s.isEmpty()||locked())return;
 String route=Navigation.route(s);
 if(route.startsWith("/open ")&&!route.contains("|")){input.setText("");Launcher.open(this,route.substring(6),null);return;}if(s.length()>4000||s.startsWith("#")){toast("Проверь запрос");return;}input.setText("");launch(s);}
 void reply(String a){Engine e=Engine.live;if(e!=null&&!Engine.question.isEmpty())e.response.offer(a);}
 void renderAsk(){
 shown=Engine.question;askBox.removeAllViews();askBox.setVisibility(shown.isEmpty()?8:0);
 if(shown.isEmpty())return;
 text(askBox,shown,16,LIGHT);
 if(Engine.live!=null&&Engine.live.requestOpen){
 Engine active=Engine.live;String task=Engine.draft;
 accent(button(askBox,"Открыть сейчас",v->Launcher.open(this,task,active)));
 }else if(Engine.permission){
 accent(button(askBox,"Разрешить один раз",v->reply("once")));
 if(Engine.live!=null&&!Engine.live.remote&&!Engine.draft.startsWith("/plan"))button(askBox,"Всегда для "+Engine.draft.split(" ")[0]+" в этой папке",v->reply("always"));
 button(askBox,"Исправить в консоли",v->{input.setText(Engine.draft);reply("deny");input.requestFocus();});
 }else{
 EditText a=new EditText(this);a.setHint("Твой ответ");add(askBox,a);
 accent(button(askBox,"Ответить",v->{String t=a.getText().toString().trim();if(!t.isEmpty())reply(t);}));
 }
 button(askBox,"Отклонить",v->reply("deny"));
 scroll.post(()->scroll.smoothScrollTo(0,askBox.getTop()-dp(48)));
 }
 final Runnable update=new Runnable(){public void run(){
 refreshPhotos();
 state.setText("●  "+Engine.stage);
 model.setText(new String[]{"Terra 6.1","Sol 6.2 · xhigh","Astra 6.3"}[prefs.getInt("model",0)]);
 policy.setText(rules[prefs.getInt("policy",1)]);
 String path=prefs.getString("tree","");
 folder.setText(path.isEmpty()?"＋ Выбрать рабочую папку":"Папка  ·  "+Uri.parse(path).getLastPathSegment());
 login.setText(Cloud.token.isEmpty()?"Войти в ChatGPT":"Выйти из GPT");
 code.setText(!Engine.pair.isEmpty()?"/start "+Engine.pair:Engine.live!=null&&Engine.live.owner!=0?"Telegram подключён":"");
 String journal=Engine.history();if(journal.isEmpty())journal="Готово. Выбери папку и введи /list.\nДля обычного языка войди в ChatGPT.";
 if(!journal.contentEquals(history.getText())){history.setText(journal);history.post(()->{if(history.getLayout()!=null)history.scrollTo(0,Math.max(0,history.getLayout().getHeight()-history.getHeight()+dp(24)));});}
 if(!shown.equals(Engine.question))renderAsk();
 h.postDelayed(this,350);
 }};
 protected void onResume(){super.onResume();shown="!";if(checkSelfPermission(Photos.permissions()[0])!=0)Photos.results=Collections.emptyList();update.run();}
 protected void onPause(){h.removeCallbacks(update);super.onPause();}
}
