package local.yaf.studio;

import java.io.IOException;

/** Retry a failed initial read only, before handing any value to its consumer. */
final class ProviderRetry {
    static final class Disconnected extends IOException {
        Disconnected(Throwable cause){super("Сервис данных недоступен. Проверь подключение.",cause);}
    }
    interface Read<T> {T open()throws Exception;}
    interface Guard {void check()throws Exception;}
    static <T> T read(Guard gate,Read<T> action)throws Exception{
        gate.check();
        try{return action.open();}
        catch(Disconnected unavailable){
            gate.check();
            Thread.sleep(250);
            gate.check();
            return action.open();
        }
    }
}
