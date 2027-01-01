package local.yaf.studio;

import java.util.concurrent.atomic.AtomicInteger;

/** A bind timeout may retry only after it has excluded all late submissions. */
final class DispatchGate {
    private static final int WAITING=0, CLAIMED=1, RETIRED=2;
    private final AtomicInteger state=new AtomicInteger(WAITING);
    boolean claim(){return state.compareAndSet(WAITING,CLAIMED);}
    boolean retireBeforeSend(){
        state.compareAndSet(WAITING,RETIRED);
        return state.get()==RETIRED;
    }
}
