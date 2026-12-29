package org.duo.lower;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;

/** A regular, short-lived destination window for moves started in Settings. */
public final class ArrivalActivity extends Activity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        Lower service=Lower.running;
        Lower.Move transfer=service==null?null:service.move;
        if(transfer==null||getDisplay().getDisplayId()!=0||transfer.committed||
                transfer.sequence!=getIntent().getIntExtra("sequence",-1)||
                transfer.destination==null||transfer.page!=null){
            finish();return;
        }
        if(Build.VERSION.SDK_INT>=34){
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN,0,0);
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE,0,0);
        }
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setNavigationBarContrastEnforced(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        transfer.page=this;
        Lower.Curtain view=service.new Curtain(this,transfer.destination,false);
        transfer.top=view;
        setContentView(view);
        view.postOnAnimation(()->{
            if(service.move==transfer&&!isFinishing()){
                view.enter();
                transfer.ready();
            }
        });
        view.postDelayed(()->{if(!isFinishing())finish();},900);
    }
}
