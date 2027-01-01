package org.duo.lower;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.hardware.HardwareBuffer;

/** A touch pointer for the Duo's own controller. Never rebinds Android's mouse. */
final class DuoPointer implements Choreographer.FrameCallback {
    private final SwipeService service;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Choreographer frames=Choreographer.getInstance();
    private SurfaceControl.Transaction transaction;
    private int shown=-1,lastX=-1,lastY=-1;
    private final Tip[] tips=new Tip[2];
    private PointerMotion p;
    private boolean left,right,queued,pressed;
    private long lastFrame,nextScroll,downAt;
    private float dx,dy,sx,sy,downX,downY;
    private int lower=-1,crossings;
    private int deviceId=-1;
    private float hatX,hatY,gas,brake;
    private final Runnable chord=()->{if(left&&right)toggle();};
    private final Runnable hide=()->{if(active()&&!pressed)present(-1,0,0);};
    private final Runnable timeout=this::stop;

    DuoPointer(SwipeService service){this.service=service;}
    boolean enabled(){
        return Panels.handheld()&&Build.VERSION.SDK_INT>=34&&service.getSharedPreferences("placement",0).getBoolean("duoPointer",true)
            &&android.provider.Settings.System.getInt(service.getContentResolver(),"global_gamepad_to_mouse_mode",0)==0;
    }
    boolean active(){return p!=null;}
    String status(){
        return active()?"screen="+screen()+" x="+Math.round(p.x)+" y="+Math.round(p.y)+" crossings="+crossings:"off";
    }
    private int screen(){return p.side==0?0:lower;}
    private boolean available(){
        Lower owner=Lower.running;
        return owner!=null&&owner.display>0&&owner.tasks!=null&&owner.tasks.isBinderAlive()&&
            service.getSystemService(PowerManager.class).isInteractive()&&
            !service.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private boolean pad(InputEvent e){
        InputDevice d=e.getDevice();
        return builtIn(d);
    }
    static boolean builtIn(InputDevice d){
        if(d==null)return false;
        if(d.getVendorId()==0x2022&&d.getProductId()==0x3001&&
            ("Retroid Pocket Controller".equals(d.getName())||"Duo Controls".equals(d.getName())))return true;
        return Panels.anbernicRgDs()&&!d.isExternal()&&
            (d.getSources()&InputDevice.SOURCE_GAMEPAD)==InputDevice.SOURCE_GAMEPAD;
    }
    boolean key(KeyEvent e){
        int k=e.getKeyCode();
        if(!KeyEvent.isGamepadButton(k)||!pad(e))return false;
        boolean down=e.getAction()==KeyEvent.ACTION_DOWN&&!e.isCanceled();
        if(k==KeyEvent.KEYCODE_BUTTON_THUMBL||k==KeyEvent.KEYCODE_BUTTON_THUMBR){
            if(e.getRepeatCount()==0){
                if(k==KeyEvent.KEYCODE_BUTTON_THUMBL)left=down;else right=down;
                ui.removeCallbacks(chord);
                if(left&&right&&enabled())ui.postDelayed(chord,3000);
            }
            // Preserve matching down/up events for games using either stick click.
            return false;
        }
        if(!active())return false;
        if(!available()){stop();return false;}
        if(k!=KeyEvent.KEYCODE_BUTTON_A&&k!=KeyEvent.KEYCODE_BUTTON_B&&
           k!=KeyEvent.KEYCODE_BUTTON_X&&k!=KeyEvent.KEYCODE_BUTTON_Y)return false;
        if(e.getRepeatCount()>0)return true;
        if(e.isCanceled()){pressed=false;return true;}
        if(k==KeyEvent.KEYCODE_BUTTON_A){
            if(down){pressed=true;downAt=SystemClock.uptimeMillis();downX=p.x;downY=p.y;p.resetEdge();}
            else if(pressed){
                pressed=false;
                boolean drag=Math.hypot(p.x-downX,p.y-downY)>9;
                long dt=SystemClock.uptimeMillis()-downAt;
                touch(downX,downY,p.x,p.y,drag?Math.max(100,Math.min(550,dt)):dt>=500?620:48);
            }
        }else if(down&&!pressed){
            if(k==KeyEvent.KEYCODE_BUTTON_Y){p.flip();crossings++;}
            if(k==KeyEvent.KEYCODE_BUTTON_X){if(p.side==0)p.flip();Lower.running.show();}
            if(k==KeyEvent.KEYCODE_BUTTON_B)back();
        }
        draw();return true;
    }
    void toggle(){
        if(active()){stop();return;}
        if(!enabled()||!available())return;
        Lower owner=Lower.running;
        if(lower!=owner.display)releaseLayers();
        lower=owner.display;
        try{
            if(transaction==null)transaction=new SurfaceControl.Transaction();
            Point[] bounds={new Point(),new Point()};
            for(int i=0;i<2;i++){
                Display display=owner.screens.getDisplay(i==0?0:lower);
                if(display==null||display.getState()!=Display.STATE_ON){stop();return;}
                display.getRealSize(bounds[i]);
                if(tips[i]==null){
                    tips[i]=new Tip();
                    tips[i].attach(service.createDisplayContext(display),display.getDisplayId());
                }
            }
            p=new PointerMotion(bounds[0].x,bounds[0].y,bounds[1].x,bounds[1].y);
            crossings=0;nextScroll=0;
            service.configureVolume();
            draw();
        }catch(RuntimeException failure){android.util.Log.w("DuoPointer","Cannot start pointer",failure);dispose();}
    }
    void stop(){
        if(deviceId>=0)forward(deviceId,0,0,0,0);
        deviceId=-1;hatX=hatY=gas=brake=0;
        boolean was=active();p=null;queued=pressed=left=right=false;
        dx=dy=sx=sy=0;lastFrame=0;
        ui.removeCallbacks(chord);ui.removeCallbacks(timeout);ui.removeCallbacks(hide);
        frames.removeFrameCallback(this);
        // Android holds accessibility overlay parents for the service lifetime.
        // Reuse one pair and hide their children across off/on cycles.
        if(shown>=0){
            try{transaction.setVisibility(tips[shown].arrow,false).apply();}
            catch(RuntimeException gone){releaseLayers();}
            shown=-1;
        }
        if(was&&SwipeService.connected==service)service.configureVolume();
    }
    void dispose(){stop();releaseLayers();}
    private void releaseLayers(){
        if(transaction!=null){
            transaction.close();transaction=null;
            try(SurfaceControl.Transaction detach=new SurfaceControl.Transaction()){
                for(Tip tip:tips)if(tip!=null){
                    for(SurfaceControl layer:new SurfaceControl[]{tip.dot,tip.arrow,tip.root})
                        if(layer!=null&&layer.isValid())detach.setVisibility(layer,false).reparent(layer,null);
                }
                detach.apply();
            }catch(RuntimeException ignored){}
            for(int i=0;i<2;i++){
                if(tips[i]!=null)tips[i].release();
                tips[i]=null;
            }
        }
    }
    void motion(MotionEvent e){
        if(!active()||!e.isFromSource(InputDevice.SOURCE_JOYSTICK)||!pad(e))return;
        // Android diverts the entire joystick source. Return the four axes
        // unused by the pointer, including taps batched in a single frame.
        for(int i=0;i<=e.getHistorySize();i++){
            int pos=i==e.getHistorySize()?-1:i;
            if(!forward(e.getDeviceId(),axis(e,MotionEvent.AXIS_HAT_X,pos),axis(e,MotionEvent.AXIS_HAT_Y,pos),
                        axis(e,MotionEvent.AXIS_GAS,pos),axis(e,MotionEvent.AXIS_BRAKE,pos))){
                stop();return;
            }
        }
        dx=e.getAxisValue(MotionEvent.AXIS_X);dy=e.getAxisValue(MotionEvent.AXIS_Y);
        sx=e.getAxisValue(MotionEvent.AXIS_Z);sy=e.getAxisValue(MotionEvent.AXIS_RZ);
        if(!queued){lastFrame=0;schedule();}
    }
    private static float axis(MotionEvent e,int axis,int pos){
        return pos<0?e.getAxisValue(axis):e.getHistoricalAxisValue(axis,pos);
    }
    private boolean forward(int id,float hx,float hy,float g,float b){
        if(hx==hatX&&hy==hatY&&g==gas&&b==brake)return true;
        Lower owner=Lower.running;
        IBinder bridge=owner==null?null:owner.tasks;
        if(bridge==null)return false;
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInt(id);in.writeFloat(hx);in.writeFloat(hy);in.writeFloat(g);in.writeFloat(b);
            if(!bridge.transact(IBinder.FIRST_CALL_TRANSACTION+6,in,out,0))return false;
            deviceId=id;hatX=hx;hatY=hy;gas=g;brake=b;
            return true;
        }catch(RemoteException failure){return false;}
        finally{in.recycle();out.recycle();}
    }
    private void schedule(){queued=true;frames.postFrameCallback(this);}
    @Override public void doFrame(long nowNs){
        queued=false;
        if(!active())return;
        Lower owner=Lower.running;
        if(owner==null||owner.display!=lower){stop();return;}
        long now=nowNs/1000000L;
        float sec=lastFrame==0?.012f:Math.max(0,now-lastFrame)*.001f;lastFrame=now;
        boolean moving=Math.abs(dx)>.16f||Math.abs(dy)>.16f;
        boolean scroll=!pressed&&(Math.abs(sx)>.32f||Math.abs(sy)>.32f);
        if(p.move(dx,dy,sec*service.getSharedPreferences("placement",0).getInt("speed",100)/100f,now,pressed))crossings++;
        if(scroll&&now>=nextScroll){
            nextScroll=now+210;
            float a=Math.abs(sx)>Math.abs(sy)?sx:0,b=a==0?sy:0;
            touch(p.x,p.y,PointerMotion.limit(p.x-a*310,p.w[p.side]),PointerMotion.limit(p.y-b*310,p.h[p.side]),155);
        }
        if(moving||scroll){draw();schedule();}
    }
    private final Runnable fadePad=()->{if(!active())present(-1,0,0);};
    void trackpad(boolean visible,int x,int y){
        ui.removeCallbacks(fadePad);
        if(active())return;
        if(!visible){present(-1,0,0);return;}
        try{
            if(transaction==null)transaction=new SurfaceControl.Transaction();
            if(tips[0]==null){
                tips[0]=new Tip();
                tips[0].attach(service.createDisplayContext(Lower.running.screens.getDisplay(0)),0);
            }
            present(0,x,y);
            ui.postDelayed(fadePad,2700);
        }catch(RuntimeException failure){releaseLayers();}
    }
    private void draw(){
        if(!active())return;
        present(p.side,Math.round(p.x),Math.round(p.y));
        if(!active())return;
        ui.removeCallbacks(hide);ui.postDelayed(hide,p.side==1?15000:5000);
        ui.removeCallbacks(timeout);ui.postDelayed(timeout,300000);
    }
    private void touch(float x,float y,float x2,float y2,long duration){
        if(!available())return;
        Path path=new Path();path.moveTo(x,y);
        if(Math.hypot(x-x2,y-y2)>9)path.lineTo(x2,y2);
        GestureDescription gesture=new GestureDescription.Builder().setDisplayId(screen())
            .addStroke(new GestureDescription.StrokeDescription(path,0,duration)).build();
        service.dispatchGesture(gesture,null,null);
    }
    private void back(){
        Lower owner=Lower.running;
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInt(screen());
            owner.tasks.transact(IBinder.FIRST_CALL_TRANSACTION+5,in,out,0);
        }catch(RemoteException ignored){}finally{in.recycle();out.recycle();}
    }
    // Both displays are part of one SurfaceFlinger transaction. The old
    // cursor cannot be repainted later by a separate window traversal.
    private void present(int side,int x,int y){
        if(side==shown&&(side<0||(lastX==x&&lastY==y)))return;
        try{
            if(shown>=0&&side!=shown)transaction.setVisibility(tips[shown].arrow,false);
            if(side>=0){
                Tip tip=tips[side];
                int margin=p==null?99:Math.min(p.w[side]-1-x,p.h[side]-1-y);
                transaction.setPosition(tip.arrow,x-tip.hotX,y-tip.hotY)
                    .setAlpha(tip.dot,Math.max(0,1-margin/tip.fade))
                    .setVisibility(tip.arrow,true);
            }
            transaction.apply();
            shown=side;lastX=x;lastY=y;
        }catch(RuntimeException failure){
            android.util.Log.w("DuoPointer","Could not position pointer",failure);
            dispose();
        }
    }
    private final class Tip {
        SurfaceControl root,arrow,dot;
        int hotX,hotY;
        float fade;
        void attach(Context ctx,int displayId){
            android.content.res.Resources res=ctx.getResources();
            int id=res.getIdentifier("pointer_arrow_vector","drawable","android");
            android.content.res.Resources.Theme theme=res.newTheme();
            theme.applyStyle(res.getIdentifier("PointerIconVectorStyleFillBlack","style","android"),true);
            theme.applyStyle(res.getIdentifier("PointerIconVectorStyleStrokeWhite","style","android"),true);
            android.graphics.drawable.Drawable icon=res.getDrawable(id,theme).mutate();
            int size=icon.getIntrinsicWidth();
            float density=res.getDisplayMetrics().density;
            hotX=Math.round(4.5f*density);hotY=Math.round(3.5f*density);fade=8*density;
            // Attach an empty parent only once. Its children have immutable
            // images and never receive input or change Android's mouse routing.
            root=new SurfaceControl.Builder().setName("Duo pointer "+displayId).setHidden(false).build();
            service.attachAccessibilityOverlayToDisplay(displayId,root);
            arrow=layer(root,size,"Duo arrow "+displayId);
            dot=layer(arrow,size,"Duo edge "+displayId);
            Bitmap image=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
            icon.setBounds(0,0,size,size);icon.draw(new Canvas(image));
            upload(arrow,image);
            image.eraseColor(Color.TRANSPARENT);
            Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            Canvas c=new Canvas(image);
            paint.setColor(Color.WHITE);c.drawCircle(hotX,hotY,3.6f*density,paint);
            paint.setColor(Color.BLACK);c.drawCircle(hotX,hotY,2.6f*density,paint);
            upload(dot,image);
            transaction.setLayer(dot,1).setAlpha(dot,0).setVisibility(dot,true);
        }
        private SurfaceControl layer(SurfaceControl parent,int size,String name){
            return new SurfaceControl.Builder().setName(name).setParent(parent).setBufferSize(size,size)
                .setFormat(PixelFormat.RGBA_8888).setOpaque(false).setHidden(true).build();
        }
        private void upload(SurfaceControl layer,Bitmap pixels){
            Bitmap texture=pixels.copy(Bitmap.Config.HARDWARE,false);
            if(texture==null)throw new IllegalStateException("No cursor texture");
            try(HardwareBuffer buffer=texture.getHardwareBuffer()){
                if(buffer==null)throw new IllegalStateException("No cursor buffer");
                transaction.setBuffer(layer,buffer);
            }
        }
        void release(){
            if(dot!=null)dot.release();
            if(arrow!=null)arrow.release();
            if(root!=null)root.release();
        }
    }
}
