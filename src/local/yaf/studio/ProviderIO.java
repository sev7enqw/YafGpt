package local.yaf.studio;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.DeadObjectException;
import java.io.IOException;

/** An external provider must not take Studio down with it. Hold the client for the cursor lifetime. */
final class ProviderIO {
    static ContentProviderClient connect(ContentResolver resolver,Uri uri)throws IOException{
        ContentProviderClient client=resolver.acquireUnstableContentProviderClient(uri);
        if(client==null)throw new ProviderRetry.Disconnected(null);
        return client;
    }
    static final class Rows implements AutoCloseable {
        private final ContentProviderClient client;
        final Cursor cursor;
        Rows(ContentProviderClient client,Cursor cursor){this.client=client;this.cursor=cursor;}
        public void close(){
            try{cursor.close();}finally{client.close();}
        }
    }
    static Rows query(Context context,Uri uri,String[] fields,String filter,String[] args)throws Exception{
        return ProviderRetry.read(()->{
            if(context instanceof Engine)((Engine)context).broker.scope();
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
        },()->{
            ContentProviderClient client=connect(context.getContentResolver(),uri);
            boolean ready=false;
            Cursor cursor=null;
            try{
                cursor=client.query(uri,fields,filter,args,null);
                if(cursor==null)throw new IOException("Сервис не вернул данные.");
                cursor.getCount();
                Rows rows=new Rows(client,cursor);
                ready=true;
                return rows;
            }catch(DeadObjectException died){
                throw new ProviderRetry.Disconnected(died);
            }finally{
                if(!ready){
                    try{if(cursor!=null)cursor.close();}finally{client.close();}
                }
            }
        });
    }
}
