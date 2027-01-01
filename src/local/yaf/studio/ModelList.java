package local.yaf.studio;
import java.util.*;
import org.json.*;

final class ModelList {
    static final List<String> levels=Arrays.asList("none","minimal","low","medium","high","xhigh");
    final Map<String,List<String>> options=new LinkedHashMap<>();
    ModelList(JSONObject data)throws JSONException{
        JSONArray rows=data.getJSONArray(data.has("data")?"data":"models");
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null||!"list".equals(row.optString("visibility","list"))||!row.optBoolean("supported_in_api",true))continue;
            String id=row.optString("slug",row.optString("id"));
            if(!id.matches("[A-Za-z0-9][A-Za-z0-9._:-]{0,119}"))continue;
            JSONArray a=row.optJSONArray("supported_reasoning_levels");
            if(a==null)a=row.optJSONArray("supported_reasoning_efforts");
            List<String> choices=new ArrayList<>();
            choices.add("");
            if(a!=null)for(String level:levels)for(int j=0;j<a.length();j++){
                JSONObject entry=a.optJSONObject(j);
                if(level.equals(entry==null?a.optString(j):entry.optString("effort"))){choices.add(level);break;}
            }
            options.put(id,choices);
        }
    }
    static int tier(String id){
        String[] parts=id.toLowerCase(Locale.ROOT).split("[-._:]");
        List<String> tags=Arrays.asList(parts);
        if(tags.contains("nano"))return 0;
        if(tags.contains("mini")||tags.contains("lite"))return 1;
        if(tags.contains("pro")||tags.contains("max"))return 3;
        return 2;
    }
    static String id(String spec){return spec.split("[|]",2)[0];}
    static String effort(String spec){return spec.contains("|")?spec.substring(spec.indexOf('|')+1):"";}
    boolean accepts(String spec){
        List<String> choices=options.get(id(spec));
        return choices!=null&&choices.contains(effort(spec));
    }
}
