package local.yaf.studio;

import android.app.*;
import android.content.*;
import androidx.work.*;

// Connectivity can return while the app is backgrounded. Require a user tap
// before starting a foreground service and rechecking the saved scope.
public final class ResumeWorker extends Worker {
    public ResumeWorker(Context context,WorkerParameters params){super(context,params);}
    static void schedule(Context c,long id){
        OneTimeWorkRequest request=new OneTimeWorkRequest.Builder(ResumeWorker.class)
            .setInputData(new Data.Builder().putLong("task",id).build())
            .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build();
        WorkManager.getInstance(c).enqueueUniqueWork("resume-"+id,ExistingWorkPolicy.KEEP,request);
    }
    public Result doWork(){
        Context c=getApplicationContext();
        long id=getInputData().getLong("task",-1);
        if(!TaskStore.get(c).canNotify(id))return Result.success();
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        if(!manager.areNotificationsEnabled())return Result.success();
        PendingIntent open=PendingIntent.getActivity(c,(int)id,new Intent(c,Desk.class).putExtra("showTask",id),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        manager.notify("network",(int)id,new Notification.Builder(c,"asks")
            .setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("Связь восстановлена")
            .setContentText("Проверить и продолжить задачу #"+id).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_SECRET).setAutoCancel(true).build());
        return Result.success();
    }
}
