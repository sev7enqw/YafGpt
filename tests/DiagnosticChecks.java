package local.yaf.studio;
import org.json.*;

public class DiagnosticChecks {
    static void check(boolean yes){if(!yes)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        for(int variant=0;variant<5;variant++){
            int mode=variant;
            int[] turns={0};
            AgentDiagnostic d=new AgentDiagnostic("fixture",(m,h,t)->{
                check(t.length()==1&&t.getJSONObject(0).getJSONArray("tools").length()==1);
                if(++turns[0]==1){
                    check(h.length()==1&&!h.toString().contains("271"));
                    if(mode==1)return new JSONArray("[{type:message,content:[{text:'584'}]}]");
                    return LoopChecks.call(1,mode==2?"read":"sample_numbers",mode==3?"{bad:'input'}":"{}");
                }
                check(turns[0]==2);
                check(h.toString().contains("[271,313]")==(mode==0||mode==4));
                return new JSONArray("[{type:message,content:[{text:'"+(mode==4?"585":"584")+"'}]}]");
            },()->{},271,313);
            try{check(d.verify().contains("пройдена"));check(mode==0);}
            catch(AgentOrchestrator.Failure ex){check(mode!=0);}
        }
        System.out.println("PASS two-turn GPT diagnostic contract, guessed reply, unexpected call, invalid arguments and incorrect sum");
    }
}
