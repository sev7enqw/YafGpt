package local.yaf.studio;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import static local.yaf.studio.Desk.*;

final class ModelSheet {
    final Desk d;
    final ChatSurface ui;
    final Dialog dialog;
    final LinearLayout body,choices;
    final TextView status,title;
    boolean second;
    final Button save;
    String id,effort;
    List<String> levels=Collections.singletonList("");
    static String caption(String spec){
        String name=ModelList.id(spec).replaceFirst("^gpt-","GPT-").replace("-terra"," Terra").replace("-sol"," Sol");
        return name+(ModelList.effort(spec).isEmpty()?"":" · "+ModelList.effort(spec));
    }
    ModelSheet(Desk desk){
        d=desk;ui=d.chat;dialog=new Dialog(d,android.R.style.Theme_Material_Dialog_NoActionBar);
        Window win=dialog.getWindow();win.setBackgroundDrawable(new ColorDrawable(0));win.setGravity(Gravity.BOTTOM);
        win.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        body=d.panel(false);ui.pad(body,18,18);body.setBackground(ui.rounded(0xff202020,26));
        LinearLayout header=ui.row();body.addView(header);
        title=ui.label("Модель",21,LIGHT);title.setTypeface(Typeface.DEFAULT_BOLD);
        ui.flex(header,title);
        TextView close=ui.label("Закрыть",14,MUTED);ui.pad(close,8,12);close.setOnClickListener(v->dialog.dismiss());header.addView(close);
        status=ui.label("",14,MUTED);ui.pad(status,1,8);body.addView(status);
        ScrollView scroll=new ScrollView(d);choices=d.panel(false);scroll.addView(choices);
        body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        save=d.button(body,"Применить",v->{
            if(id==null)return;
            String value=id+"|"+effort;
            d.prefs.edit().putString("selection",value).apply();
            d.model.setText(caption(value));dialog.dismiss();
        });d.accent(save);save.setEnabled(false);save.setAlpha(.45f);
        save.setVisibility(View.GONE);
        dialog.setOnKeyListener((box,key,event)->{
            if(second&&key==KeyEvent.KEYCODE_BACK){
                if(event.getAction()==KeyEvent.ACTION_UP)title.performClick();
                return true;
            }
            return false;
        });
        dialog.setContentView(body);
    }
    void show(){
        dialog.show();
        dialog.getWindow().setLayout(-1,Math.min(d.dp(580),d.getResources().getDisplayMetrics().heightPixels*4/5));
        if(!d.prefs.contains("oauth")){
            status.setText("Для списка моделей аккаунта войдите в ChatGPT.");
            ui.action(choices,"Войти в ChatGPT   ›",v->{dialog.dismiss();d.login();});
            save.setVisibility(View.GONE);return;
        }
        status.setText("Загружаю каталог OpenAI…");
        new Thread(()->{
            try{
                ModelList list=new ModelList(Cloud.json(Cloud.API+"/models",null,Credentials.access(d.prefs),false));
                d.runOnUiThread(()->{if(dialog.isShowing()&&!d.isDestroyed())populate(list);});
            }catch(Exception e){d.runOnUiThread(()->{
                if(!dialog.isShowing()||d.isDestroyed())return;
                status.setText("Каталог недоступен. Выбор сохранён.");
                ui.action(choices,"Повторить   ›",v->{dialog.dismiss();new ModelSheet(d).show();});
            });}
        },"model-catalog").start();
    }
    void populate(ModelList list){
        String current=Engine.selected(d.prefs);
        status.setText(list.options.isEmpty()?"Нет доступных моделей":"Для следующих задач · "+list.options.size()+" в каталоге");
        choices.removeAllViews();second=false;save.setVisibility(View.GONE);
        title.setText("Модель");title.setOnClickListener(null);
        List<String> ordered=new ArrayList<>(list.options.keySet());
        ordered.sort(Comparator.comparingInt(ModelList::tier));
        for(String key:ordered){
            boolean selected=key.equals(id==null?ModelList.id(current):id);
            TextView t=ui.action(choices,caption(key)+(selected?"    ✓":"    ›"),v->{
                String last=key.equals(id)?effort:key.equals(ModelList.id(current))?ModelList.effort(current):"";
                id=key;levels=list.options.get(key);
                second=true;title.setText("‹   Уровень рассуждений");
                title.setOnClickListener(back->populate(list));
                status.setText(caption(key));choices.removeAllViews();
                ((ScrollView)choices.getParent()).scrollTo(0,0);
                for(int i=0;i<levels.size();i++){
                    int index=i;
                    ui.action(choices,"",row->update(index));
                }
                update(Math.max(0,levels.indexOf(last)));
                save.setVisibility(View.VISIBLE);save.setEnabled(true);save.setAlpha(1);
            });
            if(selected)t.setBackground(d.touch(0xff393939));
        }
    }
    static String name(String key){
        int n=ModelList.levels.indexOf(key)+1;
        return new String[]{"По умолчанию","Без рассуждений","Минимальный","Низкий","Средний","Высокий","Максимальный"}[n];
    }
    void update(int selected){
        effort=levels.get(selected);
        for(int i=0;i<levels.size();i++){
            TextView t=(TextView)choices.getChildAt(i);
            t.setText(name(levels.get(i))+(i==selected?"    ✓":""));
            t.setSelected(i==selected);
            t.setBackground(d.touch(i==selected?0xff313339:0));
            if(t.getTag() instanceof android.animation.ValueAnimator)((android.animation.ValueAnimator)t.getTag()).cancel();
            t.getPaint().setShader(null);
            if(i==selected&&i>0)shine(t,ModelList.levels.indexOf(effort)+1);
        }
    }
    void shine(TextView t,int rank){
        float width=d.dp(80+rank*18);
        LinearGradient g=new LinearGradient(0,0,width,0,new int[]{0xffbbd6ff,0xffffffff,
            rank>=5?0xffe6acff:0xff99ecff,0xffbbd6ff},null,Shader.TileMode.CLAMP);
        Matrix matrix=new Matrix();
        android.animation.ValueAnimator a=android.animation.ValueAnimator.ofFloat(0,1);
        t.setTag(a);a.setDuration(640+rank*110);
        a.addUpdateListener(v->{
            if(!dialog.isShowing()||t.getParent()!=choices){a.cancel();return;}
            matrix.setTranslate((t.getWidth()+width)*(float)v.getAnimatedValue()-width,0);
            g.setLocalMatrix(matrix);t.getPaint().setShader(g);t.invalidate();
        });
        a.start();
    }
}
