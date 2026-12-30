package local.yaf.studio;

import org.json.*;
import java.util.*;

final class ToolRegistry {
    final Engine e;
    final Workspace w;
    final Map<String,String[]> tools=new LinkedHashMap<>();
    ToolRegistry(Engine engine)throws Exception{
        e=engine;
        w=new Workspace(e.getFilesDir(),e.job.project);
        add("apps");add("open","label");add("tree");add("grep","text");add("read","path");add("write","path","text");
        add("diff","path");add("undo","path");add("run","path");add("js","code");
        add("unpack","archive","folder");add("pack");add("pdf","path");add("avatar","title");
        add("list");add("find","text");add("copy","path");add("jpg","path");add("mute","path");
        add("note","text");add("join","paths");add("zip","paths");add("photos","month");add("scene","month","query");
        add("movie","paths","title","subtitles");add("ask","question");
    }
    void add(String name,String... keys){tools.put(name,keys);}
    JSONArray schemas()throws JSONException{
        JSONArray list=new JSONArray();
        for(Map.Entry<String,String[]> t:tools.entrySet()){
            JSONObject props=new JSONObject();
            JSONArray required=new JSONArray();
            for(String key:t.getValue()){
                props.put(key,new JSONObject().put("type","string"));
                required.put(key);
            }
            JSONObject schema=new JSONObject().put("type","object").put("properties",props)
                .put("required",required).put("additionalProperties",false);
            list.put(new JSONObject().put("type","function").put("name",t.getKey()).put("parameters",schema).put("strict",true));
        }
        return new JSONArray().put(new JSONObject().put("type","namespace").put("name","studio")
            .put("description","Local Android tools").put("tools",list));
    }
    JSONObject parse(String op,String arg)throws Exception{
        String[] fields=tools.get(op);
        if(fields==null)throw new IllegalArgumentException();
        String[] parts=fields.length==0?new String[0]:fields.length==1?new String[]{arg}:arg.split("\n",fields.length);
        if(parts.length!=fields.length||fields.length==0&&!arg.isEmpty())throw new IllegalArgumentException();
        JSONObject obj=new JSONObject();
        for(int i=0;i<fields.length;i++)obj.put(fields[i],parts[i]);
        return obj;
    }
    String invoke(String name,JSONObject a)throws Exception{
        String[] keys=tools.get(name);
        if(keys==null||a.length()!=keys.length||a.toString().length()>150000)throw new IllegalArgumentException();
        for(String key:keys)if(!(a.opt(key) instanceof String))throw new IllegalArgumentException();
        String arg=keys.length==0?"":a.getString(keys[0]);
        if(e.remote&&name.matches("js|run|scene|photos"))throw new Cloud.Issue("Только локальный запуск.");
        if(name.equals("open")){
            if(e.prefs.getInt("policy",1)==0)throw new Cloud.Issue("Только чтение.");
            e.store.begin(e.job.id,"Открытие приложения");
            return AppCapabilities.open(e,arg);
        }
        if(name.equals("ask"))return e.waitFor(arg,false,"");
        boolean write=!name.matches("apps|tree|read|grep|diff|run|js|list|find|scene|photos");
        String detail=keys.length==0?"":arg;
        if(keys.length>1)for(int i=1;i<keys.length;i++)detail+="\n"+a.getString(keys[i]);
        if(detail.length()>32000)throw new IllegalArgumentException();
        if(name.equals("write")&&Workspace.safe(w.root,arg).toFile().exists())detail="Заменить файл\n"+detail;
        e.broker.approve("/"+name,detail,write,name.matches("apps|js|run|undo|scene|photos|write|pack|movie"));
        e.guard();
        String call=UUID.randomUUID().toString();
        e.record("Инструмент • "+name+" • "+call);
        e.state("Выполняю "+name);
        if(write)e.store.begin(e.job.id,name+" "+call);
        switch(name){
            case "apps":return AppCapabilities.discover(e);
            case "tree":return w.search("");
            case "grep":return w.search(arg);
            case "read":return w.read(arg);
            case "write":return w.write(arg,a.getString("text"));
            case "diff":return w.diff(arg);
            case "undo":return w.undo(arg);
            case "run":return Sandbox.run(e,w.read(arg));
            case "js":return Sandbox.run(e,arg);
            case "scene":return Photos.scene(e,arg,a.getString("query"));
            case "photos":return Photos.find(e,arg);
            case "pack":return Artifacts.pack(e,w);
            case "pdf":return Artifacts.pdf(e,w.read(arg));
            case "avatar":return Artifacts.avatar(e,arg);
            case "unpack":return new Files(e).unpack(w,arg,a.getString("folder"));
            case "movie":
                e.foreground(true);
                return new Files(e).movie(arg,a.getString("title"),a.getString("subtitles"));
            default:
                String[] parsed=Protocol.parse("/"+name+" "+arg);
                if(name.matches("join|mute"))e.foreground(true);
                return new Files(e).run(parsed[0],parsed[1]);
        }
    }
}
