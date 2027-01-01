package local.yaf.studio;

import java.io.IOException;

/** One command, one dispatch at most. Read back the same session before declaring success. */
final class Playback {
    static final int PLAY=1, PAUSE=2, SEEK=4;
    static final class State {
        final String state;
        final long position;
        final int capabilities;
        State(String state,long position,int capabilities){
            this.state=state;this.position=position;this.capabilities=capabilities;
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
            else if(text.matches("seek (0|[1-9][0-9]{0,5})"))action=SEEK;
            else throw new IllegalArgumentException("play, pause, seek SECONDS");
            ms=action==SEEK?Long.parseLong(text.substring(5))*1000:0;
        }
        boolean matches(State s){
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
        port.dispatch(cmd.action,cmd.ms);
        for(int i=0;i<16;i++){
            port.waitForUpdate();
            State state=port.read();
            if(cmd.matches(state))return new Verified(state,true);
        }
        throw new IOException("Команда отправлена, но плеер не подтвердил состояние. Не повторяй автоматически.");
    }
}
