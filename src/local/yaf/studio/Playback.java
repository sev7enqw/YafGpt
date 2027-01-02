package local.yaf.studio;

import java.io.IOException;

/** One command, one dispatch at most. Read back the same session before declaring success. */
final class Playback {
    static final int PLAY=1, PAUSE=2, SEEK=4,NEXT=8,PREVIOUS=16;
    static long adjacent(long[] queue,long active,int direction){
        if(active==-1||queue==null||queue.length>1000||Math.abs(direction)!=1)return -1;
        java.util.Set<Long> unique=new java.util.HashSet<>();
        long target=-1;
        for(int i=0;i<queue.length;i++){
            if(queue[i]==-1||!unique.add(queue[i]))return -1;
            if(queue[i]==active&&i+direction>=0&&i+direction<queue.length)target=queue[i+direction];
        }
        return target;
    }
    static final class State {
        final String state;
        final long position;
        final int capabilities;
        State(String state,long position,int capabilities){
            this(state,position,capabilities,-1,null);
        }
        final long active,next,previous;
        State(String state,long position,int capabilities,long active,long[] queue){
            this.active=active;
            next=adjacent(queue,active,1);
            previous=adjacent(queue,active,-1);
            this.state=state;this.position=position;
            this.capabilities=capabilities|(next!=-1?NEXT:0)|(previous!=-1?PREVIOUS:0);
        }
    }
    interface Port {
        State read()throws Exception;
        void dispatch(int action,long ms)throws Exception;
        void waitForUpdate()throws Exception;
    }
    static final class Command {
        final int action;
        final long ms;
        Command(String text){
            if(text.equals("play"))action=PLAY;
            else if(text.equals("pause"))action=PAUSE;
            else if(text.equals("next"))action=NEXT;
            else if(text.equals("previous"))action=PREVIOUS;
            else if(text.matches("seek (0|[1-9][0-9]{0,5})"))action=SEEK;
            else throw new IllegalArgumentException("play, pause, next, previous, seek SECONDS");
            ms=action==SEEK?Long.parseLong(text.substring(5))*1000:0;
        }
        boolean queue(){return action==NEXT||action==PREVIOUS;}
        boolean matches(State s){
            if(queue())return false;
            if(action==SEEK)return s.position>=0&&Math.abs(s.position-ms)<=1000;
            return s.state.equals(action==PLAY?"playing":"paused");
        }
    }
    static final class Verified {
        final State state;
        final boolean sent;
        Verified(State state,boolean sent){this.state=state;this.sent=sent;}
    }
    static Verified execute(Command cmd,Port port)throws Exception{
        State initial=port.read();
        if(cmd.matches(initial))return new Verified(initial,false);
        if((initial.capabilities&cmd.action)==0||cmd.action==SEEK&&initial.position<0)
            throw new IOException("Операция недоступна в этой медиасессии.");
        long target=cmd.action==NEXT?initial.next:cmd.action==PREVIOUS?initial.previous:cmd.ms;
        if(cmd.queue()&&target==-1)throw new IOException("Нет соседнего элемента.");
        port.dispatch(cmd.action,target);
        for(int i=0;i<16;i++){
            port.waitForUpdate();
            State state=port.read();
            if(cmd.queue()?state.active==target:cmd.matches(state))return new Verified(state,true);
        }
        throw new IOException("Команда отправлена, но плеер не подтвердил состояние. Не повторяй автоматически.");
    }
}
