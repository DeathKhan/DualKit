package org.duo.lower;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.PowerManager;
import android.os.Handler;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/** Lower-edge navigation and optional speaker volume. No window content or gesture injection. */
public final class SwipeService extends AccessibilityService {
    static SwipeService connected;
    DuoPointer pointer;
    private boolean up,down;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final VolumeHold hold=new VolumeHold();
    private final Runnable repeat=this::repeatStep;
    private void cancelRepeat(){
        ui.removeCallbacks(repeat);
        hold.cancel();
    }
    private boolean available(Lower owner){
        return owner!=null && getSystemService(PowerManager.class).isInteractive() &&
            !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private void repeatStep(){
        Lower owner=Lower.running;
        if(!hold.ready(SystemClock.uptimeMillis()) || !available(owner) || owner.move!=null || owner.busy){
            cancelRepeat();return;
        }
        int next=owner.speakerStep(hold.direction,hold.expected);
        hold.advanced(next,SystemClock.uptimeMillis());
        if(next!=0)owner.showLevel(next);
        if(hold.direction!=0)ui.postDelayed(repeat,VolumeHold.INTERVAL);
    }
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        connected=this;
        pointer=new DuoPointer(this);
        configureVolume();
        refresh();
    }
    boolean filtersVolume(){
        AccessibilityServiceInfo info=getServiceInfo();
        return info!=null&&(info.flags&AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS)!=0;
    }
    void configureVolume(){
        cancelRepeat();
        AccessibilityServiceInfo info=getServiceInfo();
        if(info==null)return;
        int flag=AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        if(Build.VERSION.SDK_INT>=34)
            info.setMotionEventSources(pointer!=null&&pointer.active()?android.view.InputDevice.SOURCE_JOYSTICK:0);
        boolean enabled=getSharedPreferences("placement",0).getBoolean("enabled",true);
        boolean wantSpeakers=Panels.retroid()&&getSharedPreferences("placement",0).getBoolean("speakers",true);
        boolean wantPointer=Panels.handheld()&&getSharedPreferences("placement",0).getBoolean("duoPointer",true);
        if(enabled&&(wantSpeakers||wantPointer))info.flags|=flag;
        else {info.flags&=~flag;up=down=false;}
        setServiceInfo(info);
    }
    @Override public void onMotionEvent(android.view.MotionEvent event){
        if(pointer!=null)pointer.motion(event);
    }
    @Override protected boolean onKeyEvent(KeyEvent event){
        if(pointer!=null&&pointer.key(event))return true;
        int key=event.getKeyCode();
        if(key!=KeyEvent.KEYCODE_VOLUME_UP&&key!=KeyEvent.KEYCODE_VOLUME_DOWN)return false;
        boolean raise=key==KeyEvent.KEYCODE_VOLUME_UP;
        boolean held=raise?up:down;
        int step=raise?1:-1;
        if(event.getAction()==KeyEvent.ACTION_UP||event.isCanceled()){
            hold.release(step);
            if(hold.direction==0)ui.removeCallbacks(repeat);
            if(raise)up=false;else down=false;
            return held;
        }
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        if(event.getRepeatCount()>0)return held;
        cancelRepeat();
        if(raise)up=false;else down=false;
        Lower owner=Lower.running;
        if(!available(owner))return false;
        int result=owner.speakerStep(step,0);
        if(result==0)return false;
        if(raise)up=true;else down=true;
        owner.showLevel(result);
        hold.start(step,result,SystemClock.uptimeMillis());
        if(hold.direction!=0)ui.postDelayed(repeat,VolumeHold.DELAY);
        return true;
    }
    private void refresh(){
        Lower owner=Lower.running;
        if(owner!=null)owner.remountEdge();
    }
    private void disconnected(){
        cancelRepeat();up=down=false;
        if(connected==this){connected=null;refresh();}
        if(pointer!=null)pointer.dispose();
    }
    @Override public boolean onUnbind(Intent intent){
        disconnected();
        return super.onUnbind(intent);
    }
    @Override public void onDestroy(){disconnected();super.onDestroy();}
    @Override public void onAccessibilityEvent(AccessibilityEvent ignored){}
    @Override public void onInterrupt(){cancelRepeat();if(pointer!=null)pointer.stop();}
}
