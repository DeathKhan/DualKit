package org.duo.lower;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.os.Bundle;
public final class RouteActivity extends Activity {
    public void onCreate(Bundle state){
        super.onCreate(state);
        Lower owner=Lower.running;
        if(owner!=null&&owner.display>0){
            try{
                Intent launch=new Intent(this,SwitcherActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS|Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(launch,ActivityOptions.makeBasic().setLaunchDisplayId(owner.display).toBundle());
            }catch(IllegalArgumentException|SecurityException unavailable){
                android.widget.Toast.makeText(this,"The lower display is unavailable",android.widget.Toast.LENGTH_SHORT).show();
            }
        }
        finish();
    }
}
