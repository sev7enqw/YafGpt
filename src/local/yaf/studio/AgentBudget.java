package local.yaf.studio;

/** A grant is valid only for the original Auto session and a bounded time window. */
final class AgentBudget {
    static final int REQUESTS=48, RESTARTS=3, RETRIES=7;
    static final long TTL=30*60_000L;
    final String permit;
    final long wall,elapsed;
    int used,restarts;
    AgentBudget(String permit,long wall,long elapsed,int used,int restarts){
        this.permit=permit;this.wall=wall;this.elapsed=elapsed;this.used=used;this.restarts=restarts;
    }
    boolean valid(String current,long now,long uptime){
        return !permit.isEmpty()&&permit.equals(current)&&wall>0&&elapsed>=0&&now>=wall&&uptime>=elapsed
            &&now-wall<TTL&&uptime-elapsed<TTL&&Math.abs((now-wall)-(uptime-elapsed))<=60000;
    }
    boolean canRecover(String current,long now,long uptime){
        return valid(current,now,uptime)&&used>=0&&used<REQUESTS&&restarts>=0&&restarts<RESTARTS;
    }
    static long delay(int failure){
        if(failure<0||failure>=RETRIES)throw new IllegalArgumentException();
        return Math.min(30000L,1500L<<failure);
    }
}
