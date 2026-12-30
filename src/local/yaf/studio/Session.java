package local.yaf.studio;

// Access under the Engine monitor. Old callbacks cannot end a newer idle period.
final class Session {
    private long generation;
    private boolean running;
    boolean begin(){
        if(running) return false;
        generation++;
        running=true;
        return true;
    }
    long finish(){
        running=false;
        return generation;
    }
    boolean idle(long ticket){return !running && ticket==generation;}
}
