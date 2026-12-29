package org.duo.lower;
import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;
import android.view.Gravity;
import android.graphics.Color;

public final class SwitcherActivity extends Activity {
    private Lower owner;
    private FrameLayout body;
    public void onCreate(Bundle state){
        super.onCreate(state);
        owner=Lower.running;
        if(owner==null||getDisplay().getDisplayId()!=owner.display){finish();return;}
        body=new FrameLayout(this);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setNavigationBarContrastEnforced(false);
        if(android.os.Build.VERSION.SDK_INT>=34){
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN,0,0);
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE,0,0);
        }
        body.setBackgroundColor(Color.TRANSPARENT);
        body.setOnClickListener(v->{
            if(owner.activity==this && owner.sheet!=null)owner.sheet.leave();
        });
        setContentView(body);
        long pending=owner.pendingHomeUntil,first=owner.firstSwipeDown;
        owner.reset();
        owner.pendingHomeUntil=pending;owner.firstSwipeDown=first;
        owner.activity=this;
        owner.show();
    }
    void present(Lower.Panel content){
        FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(owner.WIDTH,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        params.bottomMargin=42;
        body.addView(content,params);
    }
    public void onStop(){
        super.onStop();
        if(owner!=null&&owner.activity==this)owner.reset();
        if(!isFinishing())finish();
    }
    public void onDestroy(){
        if(owner!=null&&owner.activity==this)owner.reset();
        super.onDestroy();
    }
}
