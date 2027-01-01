package local.yaf.studio;

import android.app.Service;
import android.content.*;
import android.os.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;

public final class Sandbox extends Service {
    private static native byte[] evaluate(byte[] program);
    private static native void cancel();
    private static native byte[] wasm(byte[] source,int[] args);
    private static native byte[] python(byte[] source);
    private boolean running;
    private volatile boolean loaded;
    public IBinder onBind(Intent intent) {
        Handler handler=new Handler(Looper.getMainLooper(), message -> {
            if(message.what==2){if(loaded)cancel();else android.os.Process.killProcess(android.os.Process.myPid());return true;}
            byte[] program=message.getData().getByteArray("program");
            int[] args=message.getData().getIntArray("args");
            Messenger reply=message.replyTo;
            if(running || program==null || program.length>131072 || reply==null)return true;
            running=true;
            boolean py=message.what==3,module=message.what==4;
            if(py||module)new Handler(Looper.getMainLooper()).postDelayed(
                ()->android.os.Process.killProcess(android.os.Process.myPid()),5000);
            new Thread(()->{
                byte[] result;
                try{
                    if(module){
                        System.loadLibrary("yafwasm");
                        try{
                            WasmProgram.check(program);
                            if(args==null||args.length>WasmProgram.MAX_ARGS)throw new java.io.IOException();
                            result=wasm(program,args);
                        }
                        catch(java.io.IOException invalid){result=new byte[]{1};}
                    }else if(py){
                        System.loadLibrary("pythonstudio");
                        result=python(program);
                    }else{
                        System.loadLibrary("studio");
                        loaded=true;
                        result=evaluate(program);
                    }
                }catch(LinkageError ex){result=new byte[0];}
                Message response=Message.obtain(null,1);
                response.getData().putByteArray("result",result);
                try{reply.send(response);}catch(RemoteException ignored){}
                finally{android.os.Process.killProcess(android.os.Process.myPid());}
            },module?"wasm":py?"python":"js").start();
            return true;
        });
        return new Messenger(handler).getBinder();
    }

    static String run(Context ctx,String script)throws Exception{
        return execute(ctx,script).report();
    }
    static LocalProgram.Result execute(Context ctx,String script)throws Exception{
        return execute(ctx,script,false);
    }
    static LocalProgram.Result execute(Context ctx,String script,boolean py)throws Exception{
        return executeBytes(ctx,script.getBytes(StandardCharsets.UTF_8),py?3:1);
    }
    static LocalProgram.Result executeBytes(Context ctx,byte[] source,int kind)throws Exception{
        return executeBytes(ctx,source,kind,new int[0]);
    }
    static LocalProgram.Result executeBytes(Context ctx,byte[] source,int kind,int[] args)throws Exception{
        if(args.length>WasmProgram.MAX_ARGS||(kind!=4&&args.length!=0))throw new IllegalArgumentException();
        if(kind==4)WasmProgram.check(source);
        if(source.length>131072)throw new IllegalArgumentException("128 KiB");
        long start=SystemClock.elapsedRealtime();
        for(int attempt=0;attempt<2;attempt++){
            if(Thread.interrupted())throw new InterruptedException();
            LocalProgram.Result result=attempt(ctx,source,kind,start,args);
            if(result!=null)return result;
            if(attempt==0)Thread.sleep(350);
        }
        throw new Cloud.Issue("Android не запустил изолированную службу за две попытки. Скрипт не передан.");
    }
    private static LocalProgram.Result attempt(Context ctx,byte[] source,int kind,long start,int[] args)throws Exception{
        DispatchGate gate=new DispatchGate();
        BlockingQueue<byte[]> queue=new ArrayBlockingQueue<>(1);
        Messenger reply=new Messenger(new Handler(Looper.getMainLooper(),m->{
            byte[] data=m.getData().getByteArray("result");
            queue.offer(data==null?new byte[0]:data);
            return true;
        }));
        class Link implements ServiceConnection {
            volatile Messenger service;

            final CountDownLatch bound=new CountDownLatch(1);
            public void onServiceConnected(ComponentName n,IBinder b){
                if(!gate.claim())return;
                service=new Messenger(b);
                Message task=Message.obtain(null,kind);
                task.replyTo=reply;
                task.getData().putByteArray("program",source);
                if(kind==4)task.getData().putIntArray("args",args);
                try{service.send(task);}catch(RemoteException ex){queue.offer(new byte[0]);}
                finally{bound.countDown();}
            }
            public void onServiceDisconnected(ComponentName n){gate.retireBeforeSend();queue.offer(new byte[0]);bound.countDown();}
            public void onNullBinding(ComponentName n){onServiceDisconnected(n);}
            public void onBindingDied(ComponentName n){onServiceDisconnected(n);}
        }
        Link link=new Link();
        if(!ctx.bindIsolatedService(new Intent(ctx,Sandbox.class),Context.BIND_AUTO_CREATE,
                (kind==4?"wasm":kind==3?"py":"js")+java.util.UUID.randomUUID().toString().replace("-",""),ctx.getMainExecutor(),link))
            {gate.retireBeforeSend();return null;}
        try{
            if(!link.bound.await(25,TimeUnit.SECONDS)||link.service==null){
                if(gate.retireBeforeSend())return null;
                throw new Cloud.Issue("Передача скрипта не подтверждена. Повтор остановлен.");
            }
            byte[] data=queue.poll(15,TimeUnit.SECONDS);
            if(data==null||data.length==0)throw new Cloud.Issue("Процесс остановлен или превышен лимит времени.");
            return new LocalProgram.Result(data,SystemClock.elapsedRealtime()-start);
        }finally{
            gate.retireBeforeSend();
            if(link.service!=null)try{link.service.send(Message.obtain(null,2));}catch(RemoteException ignored){}
            ctx.unbindService(link);
        }
    }
}
