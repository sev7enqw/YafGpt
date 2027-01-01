package local.yaf.studio;

import android.app.*;
import android.text.InputType;
import android.widget.*;
import org.json.*;
import java.util.*;

final class WebPanel {
    static void prompt(ChatSurface ui){
        Desk d=ui.d;
        LinearLayout form=d.panel(false);ui.pad(form,16,6);
        EditText address=new EditText(d);address.setHint("Запрос или https://…");address.setSingleLine();
        address.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);d.add(form,address);
        EditText match=new EditText(d);match.setHint("Имя файла на странице, если нужен");match.setSingleLine();d.add(form,match);
        AlertDialog dialog=new AlertDialog.Builder(d).setTitle("Интернет в фоне")
            .setMessage("Поиск через DuckDuckGo или чтение открытой страницы. Для скачивания со страницы укажи имя файла. Адрес сохранится в истории.")
            .setView(form).setNegativeButton("Отмена",null).setPositiveButton("Выполнить",null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String input=address.getText().toString().trim(),filter=match.getText().toString().trim();
            if(input.isEmpty()){address.setError("Нужен запрос или адрес");return;}
            if(input.startsWith("https://")){
                try{Transfers.parse(input);}catch(Exception ex){address.setError("Проверь ссылку");return;}
                if(filter.length()>160){match.setError("До 160 символов");return;}
                ui.enqueue(filter.isEmpty()?"/web_read "+input:"/web_get "+input+"\n"+filter);
            }else{
                if(!filter.isEmpty()||input.startsWith("http://")){address.setError("Для страницы нужен HTTPS");return;}
                if(input.length()>240){address.setError("До 240 символов");return;}
                ui.enqueue("/web_search "+input);
            }
            dialog.dismiss();
        });
    }
    static void remember(Engine e,WebSession.Page page){
        if(!e.job.request.startsWith("/web_")&&!e.job.request.toLowerCase(Locale.ROOT).startsWith("найди в интернете "))return;
        JSONArray list=new JSONArray();
        for(WebSession.Link link:page.links.values()){
            if(list.length()>=40)break;
            list.put(new JSONArray().put(link.label).put(link.url.toString()));
        }
        if(list.length()>0)e.prefs.edit().putString("webLinks/"+e.job.id,list.toString()).apply();
    }
    static void links(ChatSurface ui,long id){
        Desk d=ui.d;
        try{
            JSONArray list=new JSONArray(d.prefs.getString("webLinks/"+id,"[]"));
            String[] labels=new String[list.length()],addresses=new String[list.length()];
            for(int i=0;i<list.length();i++){
                JSONArray item=list.getJSONArray(i);addresses[i]=item.getString(1);
                labels[i]=Transfers.parse(addresses[i]).host()+"   ·   "+item.getString(0);
            }
            ui.sheet("Ссылки на странице",labels,index->{
                String url=addresses[index];
                new AlertDialog.Builder(d).setTitle("Открытая ссылка").setMessage(url)
                    .setPositiveButton("Прочитать",(a,b)->ui.enqueue("/web_read "+url))
                    .setNeutralButton("Скачать",(a,b)->ui.enqueue("/download "+url))
                    .setNegativeButton("Отмена",null).show();
            });
        }catch(Exception ex){d.toast("Ссылки недоступны. Повтори поиск.");}
    }
}
