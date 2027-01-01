package local.yaf.studio;

import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import java.util.*;
import org.json.*;
import org.xmlpull.v1.XmlPullParser;

/** Static structure only. Never inflate views or resolve text, input values or callbacks. */
final class LayoutMap {
    static String inspect(Resources res,ApkPalette palette,String layout,int offset)throws Exception{
        if(offset<0||layout.length()>160)throw new Cloud.Issue("Проверь имя и смещение.");
        JSONArray rows=new JSONArray();
        int count=0;
        Integer id=palette.layouts.get(layout);
        if(id==null){
            for(String key:palette.layouts.keySet()){
                if(!key.toLowerCase(Locale.ROOT).contains(layout.toLowerCase(Locale.ROOT)))continue;
                if(count++>=offset&&rows.length()<32)rows.put(key);
            }
            return new JSONObject().put("layouts",rows).put("matches",count)
                .put("next",offset<count-rows.length()?offset+rows.length():-1).toString();
        }
        try(XmlResourceParser xml=res.getLayout(id)){
            for(int events=0;events<16000;events++){
                Workspace.check();
                int type=xml.next();
                if(type==XmlPullParser.END_DOCUMENT)
                    return new JSONObject().put("layout",layout).put("nodes",rows).put("next",-1).toString();
                if(type!=XmlPullParser.START_TAG)continue;
                if(count++<offset)continue;
                if(rows.length()==12)return new JSONObject().put("layout",layout).put("nodes",rows).put("next",count-1).toString();
                String tag=xml.getName();
                JSONObject node=new JSONObject().put("depth",xml.getDepth()).put("view",tag.substring(0,Math.min(tag.length(),120)));
                for(int i=0;i<Math.min(xml.getAttributeCount(),96);i++){
                    String attr=xml.getAttributeName(i);
                    if(!attr.matches("id|background|foreground|textColor|tint|src|srcCompat|style|theme|layout|fontFamily|backgroundTint|textAppearance"))continue;
                    int ref=xml.getAttributeResourceValue(i,0);
                    if(ref!=0){
                        try{
                            String key=res.getResourceTypeName(ref)+"/"+res.getResourceEntryName(ref);
                            if(key.length()<=128)node.put(attr,key);
                        }catch(Resources.NotFoundException ignored){}
                    }else{
                        String literal=xml.getAttributeValue(i);
                        if(literal!=null&&literal.matches("#[a-fA-F0-9]{3,8}"))node.put(attr,literal);
                    }
                }
                rows.put(node);
            }
        }catch(Resources.NotFoundException|org.xmlpull.v1.XmlPullParserException ex){
            throw new Cloud.Issue("Android не смог прочитать этот макет.");
        }
        throw new Cloud.Issue("Слишком большой XML макета.");
    }
}
