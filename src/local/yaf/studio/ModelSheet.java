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
    final TextView status,level;
    final SeekBar slider,models;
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
        TextView title=ui.label("Модель",21,LIGHT);title.setTypeface(Typeface.DEFAULT_BOLD);
        ui.flex(header,title);
        TextView close=ui.label("Закрыть",14,MUTED);ui.pad(close,8,12);close.setOnClickListener(v->dialog.dismiss());header.addView(close);
        status=ui.label("",14,MUTED);ui.pad(status,1,8);body.addView(status);
        models=new Glow();models.setVisibility(View.GONE);models.setContentDescription("Модель из каталога");
        body.addView(models,-1,d.dp(44));
        ScrollView scroll=new ScrollView(d);choices=d.panel(false);scroll.addView(choices);
        body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        level=ui.label("",15,LIGHT);ui.pad(level,2,8);body.addView(level);
        slider=new Glow();slider.setContentDescription("Уровень рассуждения");
        body.addView(slider,-1,d.dp(48));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int i,boolean user){s.invalidate();if(user)update(i);}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        save=d.button(body,"Применить",v->{
            if(id==null)return;
            String value=id+"|"+effort;
            d.prefs.edit().putString("selection",value).apply();
            d.model.setText(caption(value));dialog.dismiss();
        });d.accent(save);save.setEnabled(false);save.setAlpha(.45f);
        slider.setVisibility(View.GONE);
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
        if(list.options.size()>1)models.setVisibility(View.VISIBLE);
        if(dialog.isShowing())dialog.getWindow().setLayout(-1,Math.min(d.dp(304+Math.min(5,list.options.size())*52),d.getResources().getDisplayMetrics().heightPixels*4/5));
        models.setMax(Math.max(0,list.options.size()-1));
        models.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int i,boolean user){
                s.invalidate();if(user){
                    View row=choices.getChildAt(i);
                    row.performClick();
                    ((ScrollView)choices.getParent()).scrollTo(0,row.getTop());
                }
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        List<String> ordered=new ArrayList<>(list.options.keySet());
        ordered.sort(Comparator.comparingInt(ModelList::tier));
        for(String key:ordered){
            TextView t=ui.action(choices,caption(key),v->{
                id=key;levels=list.options.get(key);
                models.setVisibility(choices.getChildCount()>1?View.VISIBLE:View.GONE);
                models.setProgress(choices.indexOfChild(v));
                status.setText(caption(key)+"   ·   "+(models.getProgress()+1)+" из "+choices.getChildCount());
                for(int i=0;i<choices.getChildCount();i++){
                    TextView item=(TextView)choices.getChildAt(i);
                    item.setText(caption((String)item.getTag())+(item==v?"   ✓":""));
                    item.setBackground(d.touch(item==v?0xff393939:0));
                }
                int index=key.equals(ModelList.id(current))?Math.max(0,levels.indexOf(ModelList.effort(current))):0;
                slider.setVisibility(levels.size()>1?View.VISIBLE:View.GONE);
                slider.setMax(levels.size()-1);slider.setProgress(index);update(index);
                save.setEnabled(true);save.setAlpha(1);
            });
            t.setTag(key);
        }
        for(int i=0;i<choices.getChildCount();i++)if(choices.getChildAt(i).getTag().equals(ModelList.id(current))){
            View selected=choices.getChildAt(i);
            selected.performClick();
            selected.post(()->{if(selected.getParent()==choices)((ScrollView)choices.getParent()).scrollTo(0,selected.getTop());});
        }
    }
    void update(int i){
        effort=levels.get(i);
        level.setText("Рассуждение   ·   "+(effort.isEmpty()?"По умолчанию":effort));
        slider.setContentDescription(level.getText());
    }
    class Glow extends SeekBar{
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Glow(){super(ModelSheet.this.d);setThumb(null);setProgressDrawable(new ColorDrawable(0));setLayerType(LAYER_TYPE_SOFTWARE,null);ui.pad(this,14,0);}
        protected synchronized void onDraw(Canvas c){
            float a=getPaddingLeft(),b=getWidth()-getPaddingRight(),y=getHeight()/2f;
            float dx=(b-a)/Math.max(1,getMax()),x=a+dx*getProgress();
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(d.dp(4));p.setColor(0xff484848);c.drawLine(a,y,b,y,p);
            p.setColor(0xffb7d7ff);p.setShadowLayer(d.dp(8),0,0,0xff669cff);c.drawLine(a,y,x,y,p);
            p.clearShadowLayer();
            for(int i=0;i<=getMax()&&getMax()<20;i++){p.setColor(i<=getProgress()?0xffffffff:0xff888888);c.drawCircle(a+dx*i,y,d.dp(3),p);}
            p.setColor(Color.WHITE);p.setShadowLayer(d.dp(11),0,0,0xff75b1ff);c.drawCircle(x,y,d.dp(9),p);p.clearShadowLayer();
        }
    }
}
