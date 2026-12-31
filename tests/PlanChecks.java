package local.yaf.studio;

import java.io.*;
import java.util.*;

public class PlanChecks implements PlanProgress.Executor {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    String saved;
    int begins;
    boolean stop=true;
    List<Integer> writes=new ArrayList<>();
    public void begin(int index){begins++;}
    public PlanProgress perform(int index,String[] step)throws Exception{
        writes.add(index);
        return new PlanProgress(index,"content://fixture/tree/root/document/"+index,"Yaf-"+index+".txt",new byte[32]);
    }
    public void save(String value)throws Exception{
        saved=value;
        if(stop)throw new InterruptedException();
    }
    public static void main(String[] args)throws Exception{
        PlanChecks test=new PlanChecks();
        Plan plan=new Plan("/plan\n/note demo\n/zip $prev\n/copy $prev");
        try{PlanProgress.execute(plan,null,test);throw new AssertionError();}
        catch(InterruptedException expected){}
        PlanProgress state=PlanProgress.decode(test.saved,plan);
        check(state.done==1&&state.name.equals("Yaf-1.txt")&&state.digest.length==32);
        test.stop=false;
        PlanProgress.execute(plan,state,test);
        check(test.writes.equals(Arrays.asList(1,2,3)));
        PlanProgress.execute(plan,PlanProgress.decode(test.saved,plan),test);
        check(test.begins==3);
        for(String bad:new String[]{"file:///bad","content://fixture"}){
            try{
                new PlanProgress(1,bad,bad.startsWith("file:")?"Yaf-1":"Yaf-../bad",new byte[32]);
                throw new AssertionError();
            }catch(IOException expected){}
        }
        try{PlanProgress.decode(test.saved,new Plan("/plan\n/note a\n/zip $prev"));throw new AssertionError();}
        catch(IOException expected){}
        System.out.println("PASS plan checkpoint: resume after 1, no replay after 3, invalid URI/name/index rejected");
    }
}
