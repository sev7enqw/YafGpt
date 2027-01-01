package local.yaf.studio;
import java.util.concurrent.*;
public class GateChecks {
    public static void main(String[] args)throws Exception{
        DispatchGate closed=new DispatchGate();
        if(!closed.retireBeforeSend()||closed.claim()||!closed.retireBeforeSend())throw new AssertionError();
        DispatchGate sent=new DispatchGate();
        if(!sent.claim()||sent.retireBeforeSend()||sent.claim())throw new AssertionError();
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try{
            for(int i=0;i<2000;i++){
                DispatchGate gate=new DispatchGate();
                CountDownLatch start=new CountDownLatch(1);
                Future<Boolean> submit=pool.submit(()->{start.await();return gate.claim();});
                Future<Boolean> retry=pool.submit(()->{start.await();return gate.retireBeforeSend();});
                start.countDown();
                if(submit.get().equals(retry.get())||gate.claim())throw new AssertionError(i);
            }
        }finally{pool.shutdownNow();}
        System.out.println("PASS dispatch: 2000 concurrent timeout/submission races, no repeated claim");
    }
}
