package org.duo.lower;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import static android.view.WindowManager.LayoutParams.*;
import static org.duo.lower.EdgeScale.*;

/** Separate top-edge gesture and transient feedback on each built-in display. */
final class EdgeBrightness implements View.OnTouchListener {
    final Lower owner;
    final SwipeService service;
    final int screen;
    static final long LINGER=2500;
    boolean linked;
    boolean synced;
    final Context host;
    final WindowManager wm;
    final View strip;
    final float density,slop;
    final Runnable hide=this::hideMeter;
    final Runnable restore=()->touchable(true);
    private boolean pointerPassing;
    private final Runnable endPointer=()->{
        if(pointerPassing){pointerPassing=false;touchable(true);}
    };
    boolean yieldToPointer(float y){
        if(y>strip.getHeight()+dp(16)){
            endPointer.run();
            return false;
        }
        if(closed||kind!=CANCEL||passing&&!pointerPassing)return false;
        boolean first=!pointerPassing;
        if(first&&!touchable(false))return false;
        pointerPassing=true;
        owner.ui.removeCallbacks(endPointer);
        owner.ui.postDelayed(endPointer,1500);
        return first;
    }
    Meter meter;
    int kind=CANCEL;
    long startTime,lastWrite;
    float x,y,start,minimum,last;
    boolean closed,passing;
    int drags;
    private final EdgeScale.Swipe swipe=new EdgeScale.Swipe();

    EdgeBrightness(Lower owner,SwipeService service,Display panel){
        this.owner=owner;this.service=service;screen=panel.getDisplayId();linked=owner.linkedLight();
        host=service.createWindowContext(panel,TYPE_ACCESSIBILITY_OVERLAY,null);
        wm=host.getSystemService(WindowManager.class);
        density=host.getResources().getDisplayMetrics().density;
        slop=ViewConfiguration.get(host).getScaledTouchSlop();
        strip=new View(host);
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        strip.setOnTouchListener(this);
        wm.addView(strip,params(true));
    }
    int dp(int n){return Math.round(n*density);}
    WindowManager.LayoutParams params(boolean active){
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(-1,dp(stripDp(screen,owner.sessionOnTop)),TYPE_ACCESSIBILITY_OVERLAY,
            FLAG_NOT_FOCUSABLE|FLAG_NOT_TOUCH_MODAL|FLAG_LAYOUT_IN_SCREEN|FLAG_LAYOUT_NO_LIMITS|
            (active?0:FLAG_NOT_TOUCHABLE),PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.START;p.setFitInsetsTypes(0);
        p.layoutInDisplayCutoutMode=LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        if(screen!=0&&owner.lightWidth>0){
            p.gravity=Gravity.TOP|Gravity.LEFT;
            p.x=owner.lightStart;p.width=owner.lightWidth;
        }
        p.windowAnimations=0;p.setTitle("Duo brightness edge");
        return p;
    }
    void close(){
        closed=true;finishDrag();owner.ui.removeCallbacks(endPointer);
        owner.ui.removeCallbacks(restore);owner.ui.removeCallbacks(hide);
        hideMeter();
        try{wm.removeViewImmediate(strip);}catch(RuntimeException ignored){}
    }
    boolean access(boolean write,float value){
        IBinder bridge=owner.tasks;
        if(bridge==null||closed)return false;
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInt(owner.display);in.writeInt(screen);in.writeInt(!write?0:linked?2:1);
            if(write)in.writeFloat(value);
            if(!bridge.transact(IBinder.FIRST_CALL_TRANSACTION+2,in,out,0))return false;
            if(!write){
                last=out.readFloat();minimum=out.readFloat();
                if(!Float.isFinite(last)||last<0||last>1||minimum<0||minimum>=1)return false;
                start=level(last,minimum);
            }
            return true;
        }catch(RemoteException|RuntimeException gone){return false;}
        finally{in.recycle();out.recycle();}
    }
    void finishDrag(){
        if(owner.draggingLight==this)owner.draggingLight=null;
        kind=CANCEL;
    }
    private void beginLight(float origin){
        if(locked()||(linked&&owner.draggingLight!=null)||!access(false,0)){
            finishDrag();
            return;
        }
        if(linked)owner.draggingLight=this;
        swipe.begin(start,origin);
        kind=LIGHT;synced=false;x=origin;lastWrite=0;drags++;
        owner.ui.removeCallbacks(hide);
        // Feedback belongs to the gesture, even if the panel is already at its limit.
        showMeter(start);
    }
    boolean locked(){return host.getSystemService(KeyguardManager.class).isKeyguardLocked();}
    @Override public boolean onTouch(View v,MotionEvent e){
        if(closed||passing)return true;
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_DOWN){
            finishDrag();
            x=e.getRawX();y=e.getRawY();startTime=e.getEventTime();
            kind=locked()?CANCEL:WAIT;
        }else if(a==MotionEvent.ACTION_POINTER_DOWN||a==MotionEvent.ACTION_CANCEL){
            if(kind==LIGHT)linger();
            finishDrag();
        }else if(a==MotionEvent.ACTION_MOVE){
            if(kind==WAIT){
                kind=classify(e.getRawX()-x,e.getRawY()-y,slop);
                if(kind==SHADE){
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
                }else if(kind==LIGHT){
                    beginLight(e.getRawX());
                }
            }else if(kind==LIGHT){
                // A turn can fall between two screen refreshes.
                float offset=e.getRawX()-e.getX();
                for(int i=0;i<e.getHistorySize();i++)swipe.move(e.getHistoricalX(i)+offset,host.getResources().getDisplayMetrics().widthPixels);
                drag(e.getRawX(),false);
            }
        }else if(a==MotionEvent.ACTION_UP){
            float dx=e.getRawX()-x;
            if(kind==WAIT&&releasedSwipe(dx,e.getRawY()-y,slop)){
                beginLight(x+Math.copySign(slop,dx));
            }
            if(kind==LIGHT){
                drag(e.getRawX(),true);
                linger();
            }else if(kind==WAIT && e.getEventTime()-startTime<350 && !locked() &&
                Math.abs(e.getRawX()-x)<slop && Math.abs(e.getRawY()-y)<slop)passTap();
            finishDrag();
        }
        return true;
    }
    void drag(float at,boolean end){
        float fraction=swipe.move(at,host.getResources().getDisplayMetrics().widthPixels);
        showMeter(fraction);
        float raw=brightness(fraction,minimum);
        long now=SystemClock.uptimeMillis();
        // A swipe toward a limit can still bring the other panel to that limit.
        boolean syncAtLimit=linked&&!synced&&at!=x;
        if((!syncAtLimit&&Math.abs(last-raw)<.00001f)||(!end&&now-lastWrite<30))return;
        if(access(true,linked?fraction:raw)){synced=true;last=raw;lastWrite=now;}
        else {finishDrag();hideMeter();}
    }
    boolean touchable(boolean enabled){
        if(closed||!strip.isAttachedToWindow())return false;
        try{wm.updateViewLayout(strip,params(enabled));passing=!enabled;return true;}
        catch(RuntimeException gone){return false;}
    }
    // Only replay a short single tap, at its original position on its original display.
    void passTap(){
        if(!touchable(false))return;
        final float px=x,py=y;
        strip.postOnAnimation(()->{
            if(closed||!passing||locked()){restore.run();return;}
            Path path=new Path();path.moveTo(px,py);
            try{
                GestureDescription tap=new GestureDescription.Builder().setDisplayId(screen)
                    .addStroke(new GestureDescription.StrokeDescription(path,0,40)).build();
                boolean sent=service.dispatchGesture(tap,new AccessibilityService.GestureResultCallback(){
                    void done(){owner.ui.removeCallbacks(restore);owner.ui.post(restore);}
                    @Override public void onCompleted(GestureDescription g){done();}
                    @Override public void onCancelled(GestureDescription g){done();}
                },owner.ui);
                if(!sent)restore.run();
            }catch(RuntimeException failed){restore.run();}
        });
        owner.ui.removeCallbacks(restore);owner.ui.postDelayed(restore,500);
    }
    void linger(){
        owner.ui.removeCallbacks(hide);
        owner.ui.postDelayed(hide,owner.getSharedPreferences("placement",0).getInt("linger",2500));
    }
    void setLinked(boolean enabled){
        linked=enabled;
        if(meter!=null){
            meter.mode(enabled?"Duo":screen==0?"Top":"Bottom");
            linger();
        }
    }
    void toggle(){
        if(closed||locked()||meter==null||!owner.toggleBrightnessMode())return;
        meter.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        meter.announceForAccessibility(linked?"Both screens":"Per screen");
    }
    void hideMeter(){
        owner.ui.removeCallbacks(hide);
        if(meter!=null)try{wm.removeViewImmediate(meter);}catch(RuntimeException ignored){}
        meter=null;
    }
    void showMeter(float value){
        if(meter==null){
            WindowManager.LayoutParams p=params(true);
            p.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;p.x=0;p.y=dp(28);
            p.width=dp(252);p.height=dp(48);p.setTitle("Duo brightness");
            try{
                meter=new Meter(host);
                meter.mode(linked?"Duo":screen==0?"Top":"Bottom");
                meter.setOnClickListener(v->toggle());
                wm.addView(meter,p);
            }
            catch(RuntimeException gone){meter=null;return;}
        }
        meter.fraction=value;meter.invalidate();
    }
    final class Meter extends View{
        final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        float fraction,pressX,pressY;
        String label;
        boolean tapping;
        Meter(Context ctx){
            super(ctx);ink.setTextSize(14);
            ink.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        }
        void mode(String name){
            label=name;
            setContentDescription(name+" brightness");
            setStateDescription(linked?"Both screens":"Per screen");
            invalidate();
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                owner.ui.removeCallbacks(hide);
                pressX=e.getX();pressY=e.getY();tapping=true;
                setPressed(true);invalidate();break;
            case MotionEvent.ACTION_MOVE:
                if(Math.hypot(e.getX()-pressX,e.getY()-pressY)>slop){
                    tapping=false;setPressed(false);invalidate();
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean click=tapping && e.getActionMasked()==MotionEvent.ACTION_UP
                    && e.getEventTime()-e.getDownTime()<600 && Math.hypot(e.getX()-pressX,e.getY()-pressY)<=slop;
                tapping=false;setPressed(false);invalidate();
                if(click)performClick();
                if(kind!=LIGHT)linger();
                break;
            }
            return true;
        }
        @Override protected void onDraw(Canvas c){
            c.scale(getWidth()/252f,getHeight()/48f);
            ink.setColor(isPressed()?0xff353a43:0xf2202124);
            c.drawRoundRect(0,2,252,46,22,22,ink);
            float baseline=24-(ink.descent()+ink.ascent())/2;
            ink.setTextAlign(Paint.Align.CENTER);ink.setColor(0xffb3caff);
            c.drawText(label,39,baseline,ink);
            ink.setColor(0xff505256);c.drawRoundRect(76,21,193,27,3,3,ink);
            ink.setColor(0xffb3caff);c.drawRoundRect(76,21,76+117*fraction,27,3,3,ink);
            ink.setColor(Color.WHITE);ink.setTextAlign(Paint.Align.RIGHT);
            int percent=Math.round(fraction*100);
            c.drawText(percent==0?"Min":percent+"%",237,baseline,ink);
        }
    }
}
