package org.duo.lower;

import android.app.KeyguardManager;
import android.content.ComponentName;
import android.graphics.Point;
import android.os.*;
import android.provider.Settings;
import android.view.Display;

/** One connection from the selected, signature-matched IME. Coordinates stay on display 0. */
final class KeyboardPad extends Binder implements IBinder.DeathRecipient {
    static final int MOVE=1, LEFT=2, RIGHT=3, UP=4, SCROLL=5, END=6, PAN=7, PAN_END=8;
    private final Lower owner;
    private final int uid;
    private final IBinder token;
    private final Point size=new Point();
    private static float x=-1,y;
    private boolean pressed,closed,panning;
    // AXIS_VSCROLL is a floating-point wheel distance. Never round to detents.
    private final float wheelPixels;
    private boolean blockedPan;
    void targetChanged(){
        if(!panning)return;
        blockedPan=true;
        owner.ui.removeCallbacks(endPan);
        send(PAN_END,0);
        panning=false;
    }
    private final Runnable endPan=()->event(PAN_END,0,0);
    private long lastMotion;
    private final Runnable edgeReturn=this::repeatHover;
    private final Runnable replayHover=this::repeatHover;
    private void repeatHover(){
        if(!closed&&!pressed&&owner.keyboardPad==this&&available()&&owner.sessionOnTop)send(MOVE,0);
    }
    private final Runnable release=()->event(UP,0,0);
    KeyboardPad(Lower owner,int uid,IBinder token){
        wheelPixels=android.view.ViewConfiguration.get(owner).getScaledVerticalScrollFactor();
        this.owner=owner;this.uid=uid;this.token=token;
    }
    boolean available(){
        if(owner!=Lower.running||owner.display<=0||owner.tasks==null||!owner.tasks.isBinderAlive()||
            owner.getSystemService(KeyguardManager.class).isKeyguardLocked())return false;
        Display top=owner.screens.getDisplay(0),bottom=owner.screens.getDisplay(owner.display);
        return top!=null&&bottom!=null&&top.getState()==Display.STATE_ON&&bottom.getState()==Display.STATE_ON;
    }
    boolean start(){
        if(token==null||!available())return false;
        String selected=Settings.Secure.getString(owner.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
        ComponentName ime=selected==null?null:ComponentName.unflattenFromString(selected);
        if(ime==null||!"org.dualkit.app".equals(ime.getPackageName()))return false;
        try{token.linkToDeath(this,0);}catch(RemoteException dead){return false;}
        owner.ui.post(()->{
            if(owner.keyboardPad!=null)owner.keyboardPad.stop();
            if(!available()){stop();return;}
            owner.keyboardPad=this;
            owner.screens.getDisplay(0).getRealSize(size);
            if(x<0){x=size.x/2f;y=size.y/2f;}
        });
        return true;
    }
    @Override public void binderDied(){owner.ui.post(this::stop);}
    @Override protected boolean onTransact(int op,Parcel data,Parcel reply,int flags){
        if(getCallingUid()!=uid||op<MOVE||op>PAN_END||data.dataAvail()!=8)return false;
        float dx=data.readFloat(),dy=data.readFloat();
        if(!(Math.abs(dx)<=4096&&Math.abs(dy)<=4096))return false;
        owner.ui.post(()->event(op,dx,dy));
        return true;
    }
    private void event(int op,float dx,float dy){
        if(closed||owner.keyboardPad!=this)return;
        if(op==END||!available()){stop();return;}
        owner.ui.removeCallbacks(replayHover);
        boolean pendingWake=owner.ui.hasCallbacks(edgeWake);
        owner.ui.removeCallbacks(edgeWake);
        owner.ui.removeCallbacks(edgeReturn);
        if(op!=PAN){
            owner.ui.removeCallbacks(endPan);
            if(panning&&owner.sessionOnTop)send(PAN_END,0);
            panning=blockedPan=false;
        }
        if(op==PAN_END)return;
        float distance=0;
        if(op==PAN){
            if(pressed||blockedPan)return;
            panning=true;
            owner.ui.removeCallbacks(endPan);
            owner.ui.postDelayed(endPan,300);
            if(owner.sessionOnTop){
                distance=Math.max(-480,Math.min(480,-dy*1.4f));
            }else{
                op=SCROLL;
                dy=dy*1.85f/Math.max(1,wheelPixels);
            }
        }
        if(op==SCROLL)distance=Math.max(-10,Math.min(10,dy));
        boolean repeat=false;
        if(op==MOVE){
            long now=SystemClock.uptimeMillis();
            repeat=EdgeScale.repeatEdge(owner.sessionOnTop,pressed,y,dy,now-lastMotion);
            lastMotion=now;
            x=Math.max(0,Math.min(size.x-1,x+dx));
            y=Math.max(0,Math.min(size.y-1,y+dy));
        }
        if(owner.sessionOnTop&&owner.upperLight!=null&&owner.upperLight.yieldToPointer(y)&&op==MOVE)
            owner.ui.postDelayed(replayHover,36);
        if(op==LEFT||op==RIGHT){
            if(pressed)return;
            pressed=true;
        }
        if(op==UP){if(!pressed)return;pressed=false;}
        owner.ui.removeCallbacks(release);
        if(pressed)owner.ui.postDelayed(release,10000);
        // A compositor suppresses repeated absolute coordinates after the pointer goes idle.
        if(repeat||(pendingWake&&op==MOVE&&y==0&&dy<0)){
            owner.ui.postDelayed(edgeWake,55);
        }
        if(!send(op,distance)){stop();return;}
        DuoPointer pointer=owner.pointer();
        if(pointer!=null)pointer.trackpad(!owner.sessionOnTop,Math.round(x),Math.round(y));
    }
    private final Runnable edgeWake=this::wakePointer;
    private void wakePointer(){
        if(!closed&&!pressed&&y==0&&owner.keyboardPad==this&&available()&&owner.sessionOnTop){
            send(MOVE,0,x+6<size.x?x+6:x-6);
            owner.ui.removeCallbacks(edgeReturn);
            owner.ui.postDelayed(edgeReturn,50);
        }
    }
    private boolean send(int op,float distance){return send(op,distance,x);}
    private boolean send(int op,float distance,float atX){
        IBinder tasks=owner.tasks;
        if(tasks==null)return false;
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInt(op);in.writeFloat(atX);in.writeFloat(owner.sessionOnTop?Math.max(.5f,y):y);in.writeFloat(distance);
            return tasks.transact(FIRST_CALL_TRANSACTION+7,in,out,0)&&out.readInt()==1;
        }catch(RemoteException unavailable){return false;}
        finally{in.recycle();out.recycle();}
    }
    void stop(){
        if(closed)return;
        closed=true;
        owner.ui.removeCallbacks(edgeWake);owner.ui.removeCallbacks(edgeReturn);
        owner.ui.removeCallbacks(replayHover);
        token.unlinkToDeath(this,0);
        owner.ui.removeCallbacks(release);
        if(owner.keyboardPad!=this)return;
        owner.keyboardPad=null;
        owner.ui.removeCallbacks(endPan);
        if(panning)send(PAN_END,0);
        if(pressed)send(END,0);
        DuoPointer pointer=owner.pointer();
        if(pointer!=null)pointer.trackpad(false,0,0);
    }
}
