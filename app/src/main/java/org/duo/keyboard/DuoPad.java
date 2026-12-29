// SPDX-License-Identifier: GPL-3.0-only
package org.duo.keyboard;

import android.content.Context;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.OverScroller;

final class DuoPad extends LinearLayout {
    private static final int MOVE=1, LEFT=2, RIGHT=3, UP=4, END=6, PAN=7, PAN_END=8;
    private final IBinder bridge;
    private final Binder lifetime;
    private final IBinder.DeathRecipient lost;
    private boolean closed,down,tracking,moving,two,ignore;
    private float x,y,originX,originY,scroll;
    private boolean panning,braking;
    private final PadMotion motion;
    private final OverScroller coast;
    private VelocityTracker velocity;
    private long lastTravel;
    private int coastY;
    private final Runnable glide=new Runnable(){
        @Override public void run(){
            if(closed||!panning)return;
            if(coast.computeScrollOffset()){
                int next=coast.getCurrY();
                if(next!=coastY)send(PAN,0,next-coastY);
                coastY=next;
                if(!coast.isFinished()){postOnAnimation(this);return;}
            }
            finishPan();
        }
    };
    private final int slop;
    private final Runnable hold=()->{
        if(tracking&&!braking&&!moving&&!two&&!ignore){
            press(LEFT);
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
    };

    static DuoPad connect(Context context,Runnable dismiss){
        try{
            Binder token=new Binder();
            Bundle request=new Bundle();
            request.putBinder("lifetime",token);
            Bundle response=context.getContentResolver().call(Uri.parse("content://org.dualkit.app.focus"),"trackpad",null,request);
            IBinder bridge=response==null?null:response.getBinder("trackpad");
            return bridge==null?null:new DuoPad(context,bridge,token,dismiss);
        }catch(RuntimeException|RemoteException unavailable){return null;}
    }
    private DuoPad(Context ctx,IBinder bridge,Binder token,Runnable dismiss)throws RemoteException{
        super(ctx);
        this.bridge=bridge;lifetime=token;
        motion=new PadMotion(getResources().getDisplayMetrics().density);
        coast=new OverScroller(ctx);
        coast.setFriction(ViewConfiguration.getScrollFriction()*1.15f);
        lost=()->post(()->{if(!closed)dismiss.run();});
        bridge.linkToDeath(lost,0);
        slop=ViewConfiguration.get(ctx).getScaledTouchSlop();
        setOrientation(VERTICAL);
        setBackgroundColor(0xff151619);
        setMotionEventSplittingEnabled(true);
        TextView surface=new TextView(ctx);
        surface.setGravity(Gravity.CENTER);
        surface.setTextSize(0,29);
        surface.setTextColor(0xffb4b8bf);
        surface.setText("Tap to click    ·    Hold to drag    ·    Scroll with two fingers");
        surface.setContentDescription("Upper screen trackpad");
        surface.setOnTouchListener((v,e)->touch(e));
        addView(surface,new LayoutParams(-1,0,1));
        LinearLayout buttons=new LinearLayout(ctx);
        buttons.setBackgroundColor(0xff3a3c40);
        buttons.setPadding(0,2,0,0);
        buttons.setMotionEventSplittingEnabled(true);
        button(buttons,"Left click",LEFT);
        button(buttons,"Right click",RIGHT);
        addView(buttons,new LayoutParams(-1,108));
        send(MOVE,0,0);
    }
    private View keys;
    private MotionEvent second;
    private boolean eligible,scrollingKeys,draining;
    private float startX,startY;
    private final Runnable resumeTyping=()->releaseSecond(true);

    void useSurfaceOnly(View keyboard){
        keys=keyboard;
        keys.setOnTouchListener(this::overKeys);
        getChildAt(1).setVisibility(GONE);
        TextView area=(TextView)getChildAt(0);
        area.setText("Tap to click    ·    Hold to drag    ·    Two fingers to scroll");
        area.setSingleLine(true);
        area.setAutoSizeTextTypeUniformWithConfiguration(14,29,1,android.util.TypedValue.COMPLEX_UNIT_PX);
    }
    private void releaseSecond(boolean type){
        if(second==null)return;
        keys.removeCallbacks(resumeTyping);
        MotionEvent saved=second;
        second=null;
        try{
            // onTouchEvent bypasses this listener and preserves pointer IDs and down time.
            if(type)keys.onTouchEvent(saved);
        }finally{saved.recycle();}
    }
    private boolean overKeys(View view,MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            releaseSecond(false);
            draining=scrollingKeys=false;
            eligible=!tracking&&e.getToolType(0)==MotionEvent.TOOL_TYPE_FINGER;
            startX=e.getX();startY=e.getY();
            if(!tracking)finishPan();
            return false;
        }
        if(draining)return true;
        if(scrollingKeys){
            if(action==MotionEvent.ACTION_MOVE&&e.getPointerCount()==2){
                if(velocity!=null)velocity.addMovement(e);
                move(e);
            }else{
                if(action==MotionEvent.ACTION_POINTER_UP&&(e.getFlags()&MotionEvent.FLAG_CANCELED)==0)lift(e);
                else finishPan();
                scrollingKeys=false;draining=true;
            }
            return true;
        }
        if(second!=null){
            if(action==MotionEvent.ACTION_CANCEL){releaseSecond(false);return false;}
            if(action==MotionEvent.ACTION_MOVE&&e.getPointerCount()==2&&!tracking){
                KeySwipe.Decision decision=KeySwipe.decide(
                    e.getX(0)-second.getX(0),e.getY(0)-second.getY(0),
                    e.getX(1)-second.getX(1),e.getY(1)-second.getY(1),Math.max(4,slop*.6f));
                if(decision==KeySwipe.Decision.WAIT)return true;
                if(decision==KeySwipe.Decision.SCROLL){
                    MotionEvent cancel=MotionEvent.obtainNoHistory(second);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    try{view.onTouchEvent(cancel);}finally{cancel.recycle();}
                    beginScroll(second);
                    releaseSecond(false);
                    scrollingKeys=true;
                    velocity.addMovement(e);
                    move(e);
                    return true;
                }
            }
            releaseSecond(true);
            return false;
        }
        if(eligible&&action==MotionEvent.ACTION_MOVE&&Math.hypot(e.getX()-startX,e.getY()-startY)>slop)
            eligible=false;
        if(eligible&&action==MotionEvent.ACTION_POINTER_DOWN){
            eligible=false;
            if(e.getPointerCount()!=2||tracking||e.getToolType(1)!=MotionEvent.TOOL_TYPE_FINGER||
               e.getEventTime()-e.getDownTime()>KeySwipe.JOIN_MS)return false;
            second=MotionEvent.obtainNoHistory(e);
            keys.postDelayed(resumeTyping,KeySwipe.DECIDE_MS);
            return true;
        }
        return false;
    }
    private void beginScroll(MotionEvent e){
        finishPan();
        two=true;
        lastTravel=0;
        motion.reset(e.getEventTime());
        velocity=VelocityTracker.obtain();
        velocity.addMovement(e);
        y=(e.getY(0)+e.getY(1))/2;
    }
    private void button(LinearLayout parent,String label,int code){
        TextView button=new TextView(getContext());
        button.setGravity(Gravity.CENTER);
        button.setText(label);button.setTextSize(0,30);button.setTextColor(0xffebedf1);
        button.setBackgroundColor(0xff27292d);
        button.setOnTouchListener((v,e)->{
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN){
                removeCallbacks(hold);
                finishPan();
                press(code);
                v.setBackgroundColor(0xff354a63);
            }else if(a==MotionEvent.ACTION_CANCEL||a==MotionEvent.ACTION_UP){
                release();
                v.setBackgroundColor(0xff27292d);
            }
            return true;
        });
        LayoutParams lp=new LayoutParams(0,-1,1);
        if(code==RIGHT)lp.leftMargin=2;
        parent.addView(button,lp);
    }
    private void send(int op,float dx,float dy){
        if(closed)return;
        Parcel parcel=Parcel.obtain();
        try{
            parcel.writeFloat(dx);parcel.writeFloat(dy);
            if(!bridge.transact(op,parcel,null,IBinder.FLAG_ONEWAY))lost.binderDied();
        }catch(RemoteException failure){lost.binderDied();}
        finally{parcel.recycle();}
    }
    private void press(int code){
        if(!down){send(code,0,0);down=true;}
    }
    private void release(){
        if(down){send(UP,0,0);down=false;}
    }
    private float pan(float dy,long time){
        float gain=motion.scroll(dy,time);
        if(Math.abs(dy)>.25f)lastTravel=time;
        if(!panning){
            scroll+=dy;
            float threshold=Math.max(2,slop*.22f);
            if(Math.abs(scroll)<threshold)return 0;
            dy=scroll-Math.copySign(threshold,scroll);
            panning=moving=true;
        }
        return dy*gain;
    }
    private void lift(MotionEvent e){
        if(velocity!=null&&panning&&e.getPointerCount()==2){
            velocity.addMovement(e);
            velocity.computeCurrentVelocity(1000,5000);
            int speed=motion.release(velocity.getYVelocity(e.getPointerId(0)),
                    velocity.getYVelocity(e.getPointerId(1)),e.getEventTime()-lastTravel);
            if(speed!=0){
                recycleVelocity();
                coastY=0;
                coast.fling(0,0,0,speed,0,0,-1800,1800);
                postOnAnimation(glide);
                return;
            }
        }
        finishPan();
    }
    // Use every timed sample to estimate speed, but cross Binder once per batch.
    private void move(MotionEvent e){
        float outX=0,outY=0;
        int count=e.getHistorySize();
        if(two&&e.getPointerCount()!=2)return;
        for(int i=0;i<=count;i++){
            long time=i<count?e.getHistoricalEventTime(i):e.getEventTime();
            float py=i<count?e.getHistoricalY(0,i):e.getY(0);
            if(two){
                float second=i<count?e.getHistoricalY(1,i):e.getY(1);
                float center=(py+second)*.5f;
                outY+=pan(center-y,time);
                y=center;
            }else{
                float px=i<count?e.getHistoricalX(0,i):e.getX(0);
                float dx=px-x,dy=py-y;
                if(!moving&&!down){
                    float distance=(float)Math.hypot(dx,dy);
                    float threshold=Math.max(2,slop*.28f);
                    if(distance<=threshold)continue;
                    float fraction=(distance-threshold)/distance;
                    dx*=fraction;dy*=fraction;
                }
                if(dx==0&&dy==0)continue;
                if(!moving){moving=true;removeCallbacks(hold);}
                float gain=motion.pointer(dx,dy,time);
                outX+=dx*gain;outY+=dy*gain;
                x=px;y=py;
            }
        }
        if(outX!=0||outY!=0)send(two?PAN:MOVE,outX,outY);
    }
    private void recycleVelocity(){
        if(velocity!=null){velocity.recycle();velocity=null;}
    }
    private void finishPan(){
        recycleVelocity();
        removeCallbacks(glide);
        coast.forceFinished(true);
        if(panning)send(PAN_END,0,0);
        panning=false;scroll=0;
    }
    private boolean heldByButton;
    private boolean touch(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            if(scrollingKeys){scrollingKeys=false;draining=true;}
            getParent().requestDisallowInterceptTouchEvent(true);
            braking=!coast.isFinished();
            finishPan();
            motion.reset(e.getEventTime());
            tracking=true;two=moving=ignore=false;
            x=originX=e.getX();y=originY=e.getY();scroll=0;
            heldByButton=down;
            if(!down&&!braking)postDelayed(hold,420);
        }else if(action==MotionEvent.ACTION_POINTER_DOWN){
            removeCallbacks(hold);
            if(e.getPointerCount()!=2||down){finishPan();ignore=true;return true;}
            beginScroll(e);
        }else if(action==MotionEvent.ACTION_MOVE&&!ignore){
            if(velocity!=null)velocity.addMovement(e);
            move(e);
        }else if(action==MotionEvent.ACTION_POINTER_UP){
            if(two&&!ignore){
                if((e.getFlags()&MotionEvent.FLAG_CANCELED)!=0)finishPan();
                else{
                    lift(e);
                    if(!braking&&!moving&&e.getEventTime()-e.getDownTime()<250){press(RIGHT);release();}
                }
            }
            ignore=true;
        }else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            removeCallbacks(hold);tracking=false;
            if(action==MotionEvent.ACTION_CANCEL||!two)finishPan();
            if(action==MotionEvent.ACTION_UP&&!braking&&!ignore&&!moving&&!two&&!down&&!heldByButton)press(LEFT);
            if(!heldByButton)release();
        }
        return true;
    }
    void disconnect(){
        releaseSecond(false);
        if(keys!=null){keys.setOnTouchListener(null);keys=null;}
        removeCallbacks(hold);
        finishPan();release();send(END,0,0);closed=true;
        bridge.unlinkToDeath(lost,0);
    }
}
