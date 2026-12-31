package local.yaf.studio;

import org.json.JSONObject;
import java.io.IOException;
import java.util.Base64;

/** A checkpoint belongs to a single immutable task and its original SAF tree. */
final class PlanProgress {
    final int done;
    final String uri,name;
    final byte[] digest;
    PlanProgress(int done,String uri,String name,byte[] digest)throws IOException{
        if(done<1||done>6||!uri.startsWith("content://")||uri.length()>8192||
           !name.startsWith("Yaf-")||name.contains("/")||name.contains("\\")||
           name.matches("(?s).*\\p{Cntrl}.*")||digest.length!=32)throw new IOException("invalid plan checkpoint");
        this.done=done;this.uri=uri;this.name=name;this.digest=digest.clone();
    }
    String encode()throws Exception{
        return new JSONObject().put("version",1).put("done",done).put("uri",uri)
            .put("name",name).put("hash",Base64.getEncoder().encodeToString(digest)).toString();
    }
    static PlanProgress decode(String data,Plan plan)throws Exception{
        JSONObject row=new JSONObject(data);
        if(row.getInt("version")!=1||row.getInt("done")>plan.steps.size())throw new IOException("plan mismatch");
        return new PlanProgress(row.getInt("done"),row.getString("uri"),row.getString("name"),
            Base64.getDecoder().decode(row.getString("hash")));
    }
    interface Executor {
        void begin(int index)throws Exception;
        PlanProgress perform(int index,String[] step)throws Exception;
        void save(String data)throws Exception;
    }
    static PlanProgress execute(Plan plan,PlanProgress progress,Executor executor)throws Exception{
        for(int i=progress==null?0:progress.done;i<plan.steps.size();i++){
            executor.begin(i+1);
            progress=executor.perform(i+1,plan.steps.get(i));
            if(progress.done!=i+1)throw new IOException("wrong step");
            executor.save(progress.encode());
        }
        return progress;
    }
}
