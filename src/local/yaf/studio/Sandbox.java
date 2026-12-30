package local.yaf.studio;

import android.app.Service;
import android.content.*;
import android.os.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;

public final class Sandbox extends Service {
    private static native byte[] evaluate(byte[] program);
    private static native void cancel();
    private boolean running;
    public IBinder onBind(Intent intent) {
        System.loadLibrary("studio");
        Handler handler=new Handler(Looper.getMainLooper(), message -> {
            if(message.what==2){cancel();return true;}
            byte[] program=message.getData().getByteArray("program");
            Messenger reply=message.replyTo;
            if(running || program==null || program.length>131072 || reply==null)return true;
            running=true;
            new Thread(()->{
                byte[] result=evaluate(program);
                Message response=Message.obtain(null,1);
                response.getData().putByteArray("result",result);
                try{reply.send(response);}catch(RemoteException ignored){}
                finally{android.os.Process.killProcess(android.os.Process.myPid());}
            },"js").start();
            return true;
        });
        return new Messenger(handler).getBinder();
    }

    static String run(Context ctx,String script)throws Exception{
        byte[] source=script.getBytes(StandardCharsets.UTF_8);
        if(source.length>131072)throw new IllegalArgumentException("128 KiB");
        long start=SystemClock.elapsedRealtime();
        BlockingQueue<byte[]> queue=new ArrayBlockingQueue<>(1);
        Messenger reply=new Messenger(new Handler(Looper.getMainLooper(),m->{
            byte[] data=m.getData().getByteArray("result");
            queue.offer(data==null?new byte[0]:data);
            return true;
        }));
        class Link implements ServiceConnection {
            volatile Messenger service;
            volatile boolean closed;
            public void onServiceConnected(ComponentName n,IBinder b){
                if(closed)return;
                service=new Messenger(b);
                Message task=Message.obtain(null,1);
                task.replyTo=reply;
                task.getData().putByteArray("program",source);
                try{service.send(task);}catch(RemoteException ex){queue.offer(new byte[0]);}
            }
            public void onServiceDisconnected(ComponentName n){queue.offer(new byte[0]);}
        }
        Link link=new Link();
        if(!ctx.bindIsolatedService(new Intent(ctx,Sandbox.class),Context.BIND_AUTO_CREATE,
                "js"+java.util.UUID.randomUUID().toString().replace("-",""),ctx.getMainExecutor(),link))
            throw new Cloud.Issue("Не удалось запустить изолированный процесс.");
        try{
            byte[] data=queue.poll(25,TimeUnit.SECONDS);
            if(data==null||data.length==0)throw new Cloud.Issue("Процесс остановлен или превышен лимит времени.");
            int code=data[0]&255;
            return "exit "+code+" • "+(SystemClock.elapsedRealtime()-start)+" мс"+
                (code==124?" • время истекло":code==125?" • лимит вывода":"")+"\n"+
                new String(data,1,data.length-1,StandardCharsets.UTF_8);
        }finally{
            link.closed=true;
            if(link.service!=null)try{link.service.send(Message.obtain(null,2));}catch(RemoteException ignored){}
            ctx.unbindService(link);
        }
    }
}
