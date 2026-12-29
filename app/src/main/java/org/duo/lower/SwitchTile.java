package org.duo.lower;
import android.app.*;
import android.content.*;
import android.service.quicksettings.*;
import android.os.Build;

public final class SwitchTile extends TileService {
    public void onClick(){
        super.onClick();
        if(isLocked()){unlockAndRun(this::open);return;}
        open();
    }
    private void open(){
        Lower svc=Lower.running;
        if(svc==null||svc.display<=0||svc.tasks==null||!svc.tasks.isBinderAlive()){
            android.widget.Toast.makeText(this,"Open the lower display and try again",android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        Intent launch=new Intent(this,RouteActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        ActivityOptions opts=ActivityOptions.makeBasic();
        if(Build.VERSION.SDK_INT>=35)opts.setPendingIntentCreatorBackgroundActivityStartMode(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE);
        PendingIntent pi=PendingIntent.getActivity(this,svc.display,launch,
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_CANCEL_CURRENT,opts.toBundle());
        if(Build.VERSION.SDK_INT>=34)startActivityAndCollapse(pi);
        else startActivityAndCollapse(launch);
    }
}
