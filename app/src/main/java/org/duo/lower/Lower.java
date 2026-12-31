package org.duo.lower;
import android.net.*;
import java.io.*;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.display.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import android.animation.*;
import android.view.animation.PathInterpolator;
import java.util.concurrent.*;
import org.duo.keyboard.PanelService;
import static android.view.WindowManager.LayoutParams.*;

/** The local helper validates tasks and resolves media output without exposing playback metadata. */
public final class Lower extends Service implements DisplayManager.DisplayListener {
    static volatile Lower running;
    SwitcherActivity activity;
    DisplayManager screens;
    final Handler ui = new Handler(Looper.getMainLooper());
    WindowManager wm, edgeManager;
    boolean accessibleEdge;
    void remountEdge(){
        if(running!=this || screens==null)return;
        detach();
        attach();
    }
    Context ctx;
    int display=-1;
    View edge, handle, marker;
    Panel sheet;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    int generation, anchor, mounts, releases;
    boolean loading, busy;
    int WIDTH=1104, MAX_HEIGHT=536, mid=640; static final int HANDLE_WIDTH=296, GRIP=160;
    static final int PANEL=0xff000000, DIVIDER=0xff292929;
    static final PathInterpolator EASE=new PathInterpolator(.2f,0,.15f,1);
    static final PathInterpolator EXIT=new PathInterpolator(.4f,0,1,1);
    int opened,swipes,taps,homes;
    long edgeDownTime=-1;
    String lastAction="Waiting";
    long lastOpen;
    void remove(View v) {
        if(v==null || wm==null)return;
        try{wm.removeViewImmediate(v);}catch(IllegalArgumentException | WindowManager.InvalidDisplayException gone){}
    }
    void detach(){
        clearLevel();
        if(move!=null)move.clear();
        reset();removeEdge();
    }
    EdgeBrightness upperLight,lowerLight,draggingLight;
    KeyboardPad keyboardPad;
    boolean sessionOnTop;
    private int padTarget=-1;
    final Messenger edgeMode=new Messenger(new Handler(Looper.getMainLooper(),message->{
        if((message.sendingUid!=2000&&message.sendingUid!=0) )return false;
        if(message.what==3){if(running==this)Rules.enteringHome();return true;}
        if(message.what==2){if(running==this)Rules.changed(this,message.getData());return true;}
        if(message.what!=1)return false;
        if(keyboardPad!=null&&sessionOnTop!=(message.arg1==1))keyboardPad.targetChanged();
        sessionOnTop=message.arg1==1;
        if(upperLight!=null&&!upperLight.passing)upperLight.touchable(true);
        return true;
    }));
    boolean linkedLight(){return Rules.linked(this);}
    boolean toggleBrightnessMode(){
        if((upperLight!=null&&upperLight.kind==EdgeScale.LIGHT)||
           (lowerLight!=null&&lowerLight.kind==EdgeScale.LIGHT))return false;
        boolean enabled=!linkedLight();
        Rules.link(this,enabled);
        if(upperLight!=null)upperLight.setLinked(enabled);
        if(lowerLight!=null)lowerLight.setLinked(enabled);
        return true;
    }
    void removeBrightness(){
        if(upperLight!=null)upperLight.close();
        if(lowerLight!=null)lowerLight.close();
        upperLight=lowerLight=null;
    }
    EdgeBrightness brightnessEdge(int screen){
        SwipeService service=SwipeService.connected;
        if(!accessibleEdge||service==null||display<=0||!getSharedPreferences("placement",0)
            .getBoolean(screen==0?"lightTop":"lightBottom",true))return null;
        try{return new EdgeBrightness(this,service,screens.getDisplay(screen));}
        catch(RuntimeException gone){android.util.Log.w("DuoLower","Brightness edge unavailable",gone);return null;}
    }
    int lightStart,lightWidth;
    public static void keyboardGap(int start,int width){
        Lower service=running;
        if(service==null||service.lightStart==start&&service.lightWidth==width)return;
        service.lightStart=start;
        service.lightWidth=width;
        if(service.lowerLight!=null&&!service.lowerLight.passing)service.lowerLight.touchable(true);
    }
    void updateBrightness(){
        removeBrightness();
        upperLight=brightnessEdge(0);lowerLight=brightnessEdge(display);
    }
    DuoPointer pointer(){return SwipeService.connected==null?null:SwipeService.connected.pointer;}
    void removeEdge(){
        if(pointer()!=null)pointer().stop();
        removeBrightness();
        if(edgeManager!=null)for(View view:new View[]{edge,handle}){
            if(view!=null)try{edgeManager.removeViewImmediate(view);}
            catch(IllegalArgumentException|WindowManager.InvalidDisplayException gone){}
        }
        accessibleEdge=false;edgeManager=null;
        edge=handle=marker=null;display=-1;wm=null;ctx=null;
    }
    protected void dump(java.io.FileDescriptor fd,PrintWriter out,String[] args){
        out.println("Lower display="+display+" attached="+(edge!=null&&edge.isAttachedToWindow())
            +" bridge="+(tasks!=null&&tasks.isBinderAlive())+" panel="+(sheet!=null));
        out.println("Navigation="+(accessibleEdge?"accessibility":"app")+" activity="+(activity!=null));
        DuoPointer cursor=pointer();
        out.println("Duo pointer="+(cursor==null?"unavailable":cursor.status())+" enabled="+(cursor!=null&&cursor.enabled()));
        out.println("Session on top="+sessionOnTop);
        out.println("Keyboard trackpad="+(keyboardPad!=null)+" resumePending="+resume.pending());
        out.println("Brightness edges top="+(upperLight==null?"off":upperLight.drags)+" bottom="+(lowerLight==null?"off":lowerLight.drags)+" linked="+linkedLight());
        out.println("Anchor="+anchor+" mounts="+mounts+" releases="+releases+" busy="+busy+" loading="+loading);
        out.println("Moves="+moves+" arrivals="+arrivals+" transition="+(move!=null));
        out.println("Upper arrivals drawn="+upwardFrames);
        out.println("Speaker controls="+followMedia()+" filter="+(SwipeService.connected!=null&&SwipeService.connected.filtersVolume()));
        if(args!=null&&Arrays.asList(args).contains("snapshot"))
            out.println("Speaker target and level="+speakerStep(0,0));
        if(args!=null&&Arrays.asList(args).contains("snapshot")){
            try{
                List<Entry> entries=snapshot(display);
                int shared=0,upper=0,background=0;
                for(Entry e:entries){if(e.both)shared++;else if(e.top&&e.background)background++;else if(e.top)upper++;}
                out.println("Top="+upper+" bottom="+(entries.size()-shared-upper-background)+" both="+shared+" close="+entries.size()+" background="+background);
            }catch(Exception failed){out.println("Snapshot unavailable");}
        }
        out.println("Home requests="+homes);
        out.println("Opened="+opened+" swipes="+swipes+" taps="+taps+" last="+lastAction
            +" ageMs="+(lastOpen==0?-1:SystemClock.elapsedRealtime()-lastOpen));
    }
    static final int WHITE=0xfffafafa, MUTED=0xffbdbdbd, BLUE=0xffa9d9ff;
    public IBinder onBind(Intent i){return null;}
    private final PanelResume resume=new PanelResume();
    public static void manualMode(int id,String mode){
        Lower service=running;
        if(service!=null&&id==service.display&&service.unlocked())service.resume.opened(id,mode);
    }
    public static void manualClosed(){
        if(running!=null)running.resume.clear();
    }
    private boolean unlocked(){
        KeyguardManager lock=getSystemService(KeyguardManager.class);
        return getSystemService(PowerManager.class).isInteractive()&&!lock.isKeyguardLocked()&&!lock.isDeviceLocked();
    }
    private final Runnable restoreInput=()->{
        if(!resume.pending()||!unlocked()||display<=0||busy||this.sheet!=null||this.tasks==null)return;
        Display primary=screens.getDisplay(0),lower=Panels.lower(this);
        boolean ready=primary!=null&&primary.getState()==Display.STATE_ON&&lower!=null&&
                lower.getDisplayId()==display&&lower.getState()==Display.STATE_ON;
        String mode=resume.take(display,true,ready);
        if(mode==null)return;
        String selected=android.provider.Settings.Secure.getString(getContentResolver(),
                android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);
        ComponentName ime=selected==null?null:ComponentName.unflattenFromString(selected);
        if(ime!=null&&"org.dualkit.app".equals(ime.getPackageName())){
            if(!org.duo.keyboard.DuoIME.resumeAfterUnlock(display,mode))
                sendControls(generation,display,mode,false);
        }
    };
    private void queueRestore(){
        org.duo.keyboard.DuoIME.onDisplayWake();
        if(!resume.pending())return;
        ui.removeCallbacks(restoreInput);
        ui.post(restoreInput);
    }
    private final BroadcastReceiver sleepEvents=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction())){
                ui.removeCallbacks(restoreInput);
                resume.sleep();
                Rules.forgetOwner();
            }else{
                queueRestore();
                IBinder bridge=tasks;
                if(bridge!=null){
                    Parcel request=Parcel.obtain();
                    try{bridge.transact(IBinder.FIRST_CALL_TRANSACTION+10,request,null,IBinder.FLAG_ONEWAY);}
                    catch(RemoteException ignored){}
                    finally{request.recycle();}
                }
            }
        }
    };
    public void onCreate(){
        super.onCreate();running=this;
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("gesture","Lower screen",NotificationManager.IMPORTANCE_MIN));
        startForeground(1,new Notification.Builder(this,"gesture").setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
            .setContentTitle("Bottom screen gestures").setContentText("Swipe up to switch apps").build());
        screens=getSystemService(DisplayManager.class);
        IntentFilter wake=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        wake.addAction(Intent.ACTION_SCREEN_ON);
        wake.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(sleepEvents,wake,Context.RECEIVER_NOT_EXPORTED);
        screens.registerDisplayListener(this,ui);attach();
    }
    public void onDestroy(){
        org.duo.keyboard.DuoIME.clearSleepingWindow();
        unregisterReceiver(sleepEvents);
        if(running==this){running=null;Rules.forgetOwner();}
        if(keyboardPad!=null)keyboardPad.stop();
        screens.unregisterDisplayListener(this);ui.removeCallbacksAndMessages(null);detach();
        worker.shutdownNow();super.onDestroy();
    }
    public void onDisplayRemoved(int id){
        if(id==display){
            org.duo.keyboard.DuoIME.clearSleepingWindow();
            resume.clear();
            if(keyboardPad!=null)keyboardPad.stop();
            if(pointer()!=null)pointer().dispose();
            detach();ui.postDelayed(this::attach,300);
        }
    }
    public void onDisplayChanged(int id){
        if(display==-1){attach();return;}
        if(id==0||id==display){
            Display changed=screens.getDisplay(id);
            if(changed!=null&&changed.getState()==Display.STATE_ON)queueRestore();
            if(changed==null||changed.getState()!=Display.STATE_ON){
                resume.sleep();
                if(keyboardPad!=null)keyboardPad.stop();
                if(pointer()!=null)pointer().stop();
            }
        }
        if(id!=display)return;
        Display d=screens.getDisplay(id);
        if(d==null || !d.isValid()){detach();return;}
        if(d.getState()==Display.STATE_OFF){if(move!=null)move.clear();reset();return;}
        Point current=new Point();d.getRealSize(current);if(edge==null||current.x/2!=mid||!edge.isAttachedToWindow()){detach();attach();}
    }
    public void onDisplayAdded(int id){if(edge==null)attach();}
    WindowManager.LayoutParams params(int width,int height) {
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(width,height,TYPE_APPLICATION_OVERLAY,
                FLAG_NOT_FOCUSABLE|FLAG_LAYOUT_IN_SCREEN|FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;
        p.windowAnimations=0;p.packageName=getPackageName();p.setTitle("Duo lower switcher");p.setFitInsetsTypes(0);
        return p;
    }
    void position(int center,boolean save){
        anchor=Math.max(160,Math.min(mid*2-160,center));
        WindowManager.LayoutParams p=(WindowManager.LayoutParams)handle.getLayoutParams();
        p.x=anchor-mid;
        edgeManager.updateViewLayout(handle,p);
        if(save)getSharedPreferences("placement",0).edit().putInt("x",anchor).apply();
    }
    final class Gesture implements View.OnTouchListener {
        final boolean grip;
        float x,y;
        int origin;
        boolean down,sliding,opening;
        Panel previous;
        Gesture(boolean grip){this.grip=grip;}
        public boolean onTouch(View v,MotionEvent e){

            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN){
                if(getSystemService(KeyguardManager.class).isKeyguardLocked())return true;
                edgeDownTime=e.getEventTime();
                previous=sheet;
                opening=loading&&previous==null;
                if(busy||(previous!=null&&previous.leaving)){down=false;return true;}
                down=true;sliding=false;origin=anchor;x=e.getRawX();y=e.getRawY();
                if(grip)marker.animate().scaleX(1.1f).alpha(1).setDuration(85).start();
                return true;
            }
            if(!down)return true;
            boolean cancel=a==MotionEvent.ACTION_CANCEL||a==MotionEvent.ACTION_POINTER_DOWN;
            if(cancel||a==MotionEvent.ACTION_UP){
                down=false;
                if(grip)marker.animate().scaleX(1).alpha(.84f).setDuration(100).start();
            }
            if(cancel){if(sliding)position(origin,false);return true;}
            float dx=e.getRawX()-x,dy=y-e.getRawY();
            if(opening){
                if(dy>=48&&dy>Math.abs(dx)){
                    down=false;swipes++;
                    if(!SwitchPolicy.secondSwipe(firstSwipeDown,e.getDownTime()))firstSwipeDown=e.getDownTime();
                    else if(sheet!=null)sheet.toLauncher();
                    else if(loading)pendingHomeUntil=SystemClock.uptimeMillis()+1500;
                }
                return true;
            }
            if(sheet!=previous||loading||busy)return true;
            if(previous!=null){
                if(dy>=48 && dy>Math.abs(dx)){
                    down=false;swipes++;
                    if(SwitchPolicy.secondSwipe(firstSwipeDown,e.getDownTime()))previous.toLauncher();
                    else firstSwipeDown=e.getDownTime();
                }else if(!down&&Math.abs(dx)<24&&Math.abs(dy)<24)previous.leave();
                return true;
            }
            if(grip && !sliding && Math.abs(dx)>36 && Math.abs(dx)>Math.abs(dy)*1.8f){
                sliding=true;
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            if(sliding){
                int target=origin+Math.round(dx);
                if(Math.abs(target-mid)<40)target=mid;
                position(target,!down);
            }else if(dy>=39 && dy>Math.abs(dx)*.75f){
                down=false;swipes++;lastAction="swipe";
                marker.animate().scaleX(1).alpha(.84f).setDuration(100).start();
                firstSwipeDown=e.getDownTime();show();
            }else if(!down && grip && Math.abs(dx)<24 && Math.abs(dy)<24){
                DuoPointer cursor=pointer();
                if(e.getEventTime()-e.getDownTime()>=650&&cursor!=null&&(cursor.active()||cursor.enabled()))
                    cursor.toggle();
                else v.performClick();
            }
            return true;
        }
    }
    View grip(Context host){
        View line=new View(host);
        GradientDrawable bar=round(0xffebebeb,6);bar.setStroke(1,0x99121820);
        line.setBackground(bar);line.setAlpha(.84f);
        return line;
    }
    void attach(){
        if(edge!=null)return;
        for(Display d:screens.getDisplays()){
            Point size=new Point();d.getRealSize(size);
            Display target=Panels.lower(this);
            if(target==null||d.getDisplayId()!=target.getDisplayId())continue;
            mid=size.x/2; WIDTH=Math.min(1104,size.x-24); MAX_HEIGHT=Math.min(536,size.y-68);
            try{
                display=d.getDisplayId();
                ctx=createDisplayContext(d).createWindowContext(TYPE_APPLICATION_OVERLAY,null);
                wm=ctx.getSystemService(WindowManager.class);
                SwipeService service=SwipeService.connected;
                if(service!=null){
                    try{
                        mountTargets(service.createWindowContext(d,TYPE_ACCESSIBILITY_OVERLAY,null),true);
                        return;
                    }catch(RuntimeException unavailable){
                        android.util.Log.w("DuoLower","Navigation service unavailable",unavailable);
                        removeEdge();
                        display=d.getDisplayId();
                        ctx=createDisplayContext(d).createWindowContext(TYPE_APPLICATION_OVERLAY,null);
                        wm=ctx.getSystemService(WindowManager.class);
                    }
                }
                mountTargets(ctx,false);
                return;
            }catch(WindowManager.InvalidDisplayException lost){
                detach();ui.postDelayed(this::attach,500);return;
            }
        }
    }
    // Navigation and brightness targets use the accessibility service.
    // Panels and move animations keep their ordinary app window types.
    void mountTargets(Context host,boolean accessible){
        edgeManager=host.getSystemService(WindowManager.class);
        accessibleEdge=accessible;
        WindowManager.LayoutParams lip=params(-1,18),box=params(HANDLE_WIDTH,48);
        if(accessible)lip.type=box.type=TYPE_ACCESSIBILITY_OVERLAY;
        edge=new View(host);edge.setOnTouchListener(new Gesture(false));
        if(!getSharedPreferences("placement",0).getBoolean("wide",true))edge.setVisibility(View.GONE);
        edgeManager.addView(edge,lip);
        FrameLayout area=new FrameLayout(host);handle=area;
        marker=grip(host);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(GRIP,9,Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM);
        lp.bottomMargin=9;area.addView(marker,lp);
        area.setContentDescription("Show apps. Drag sideways to reposition.");
        area.setOnClickListener(v->{if(sheet==null&&!loading){taps++;lastAction="tap";show();}});
        area.setOnTouchListener(new Gesture(true));
        anchor=getSharedPreferences("placement",0).getInt("x",mid);
        box.x=anchor-mid;edgeManager.addView(handle,box);
        if(accessible)updateBrightness();
    }
    boolean openInActivity(List<Entry> entries){
        if(activity!=null||!accessibleEdge||entries==null)return false;
        SwipeService service=SwipeService.connected;
        if(service==null)return false;
        for(Entry e:entries){
            if(!e.settingsVisible)continue;
            // Settings suppresses ordinary overlays across both displays.
            // Bring a real activity to the lower display on this user gesture.
            try{
                Intent launch=new Intent(service,SwitcherActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS|Intent.FLAG_ACTIVITY_NO_ANIMATION);
                service.startActivity(launch,ActivityOptions.makeBasic().setLaunchDisplayId(display).toBundle());
                return true;
            }catch(IllegalArgumentException|SecurityException denied){
                android.util.Log.w("DuoLower","Cannot open navigation activity",denied);
                return false;
            }
        }
        return false;
    }
    GradientDrawable round(int color,int r){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(r);return g;}
    TextView text(String s,int size,int color){
        TextView v=new TextView(ctx);v.setText(s);v.setSingleLine(true);v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);v.setTextSize(0,size);v.setEllipsize(android.text.TextUtils.TruncateAt.END);return v;
    }

    volatile IBinder tasks;
    boolean followMedia(){return Panels.retroid()&&getSharedPreferences("placement",0).getBoolean("speakers",true);}
    int speakerStep(int delta,int expected){
        IBinder bridge=tasks;
        if(bridge==null||display<=0||!followMedia())return 0;
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInt(display);in.writeInt(delta);in.writeInt(expected);
            return bridge.transact(IBinder.FIRST_CALL_TRANSACTION+1,in,out,0)?out.readInt():0;
        }catch(RemoteException|RuntimeException unavailable){return 0;}
        finally{in.recycle();out.recycle();}
    }
    WindowManager levelManager;
    Level level;
    private final Runnable hideLevel=this::clearLevel;
    void clearLevel(){
        ui.removeCallbacks(hideLevel);
        if(level!=null){
            try{levelManager.removeViewImmediate(level);}catch(RuntimeException ignored){}
            level=null;levelManager=null;
        }
    }
    void showLevel(int result){
        int screen=SpeakerPolicy.panel(result/100)==SpeakerPolicy.TOP?0:display;
        try{
            if(level==null||level.screen!=screen){
                clearLevel();
                Display d=screens.getDisplay(screen);
                if(d==null||d.getState()!=Display.STATE_ON)return;
                Context c=createDisplayContext(d).createWindowContext(TYPE_APPLICATION_OVERLAY,null);
                levelManager=c.getSystemService(WindowManager.class);
                level=new Level(c,screen);
                int w=Math.round(48*c.getResources().getDisplayMetrics().density);
                WindowManager.LayoutParams p=params(w,w*4);
                p.flags|=FLAG_NOT_TOUCHABLE;
                p.gravity=Gravity.END|Gravity.CENTER_VERTICAL;
                p.x=w/3;p.setTitle("Duo media volume");p.setFitInsetsTypes(WindowInsets.Type.systemBars());
                levelManager.addView(level,p);
            }
            level.call=SpeakerPolicy.call(result/100);
            level.value=result%100;
            level.invalidate();
            ui.removeCallbacks(hideLevel);
            ui.postDelayed(hideLevel,1400);
        }catch(RuntimeException gone){clearLevel();}
    }
    static final class Level extends View{
        final int screen;
        boolean call;
        int value;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path speaker=new Path();
        Level(Context c,int screen){
            super(c);this.screen=screen;
            speaker.moveTo(13,165);speaker.lineTo(18,165);speaker.lineTo(24,160);
            speaker.lineTo(24,176);speaker.lineTo(18,171);speaker.lineTo(13,171);speaker.close();
        }
        protected void onDraw(Canvas c){
            c.scale(getWidth()/48f,getHeight()/192f);
            paint.setStyle(Paint.Style.FILL);paint.setColor(0xf2202124);
            c.drawRoundRect(0,0,48,192,24,24,paint);
            paint.setColor(0xff505256);c.drawRoundRect(18,15,30,147,6,6,paint);
            if(value>0){paint.setColor(0xffb3caff);c.drawRoundRect(18,147-12-8*value,30,147,6,6,paint);}
            paint.setColor(WHITE);
            if(call){
                paint.setTextSize(14);paint.setTextAlign(Paint.Align.CENTER);
                c.drawText("Call",24,173,paint);
                return;
            }
            c.drawPath(speaker,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2);paint.setStrokeCap(Paint.Cap.ROUND);
            if(value==0){c.drawLine(29,165,35,171,paint);c.drawLine(35,165,29,171,paint);}
            else{
                c.drawArc(19,162,31,174,-42,84,false,paint);
                if(value>7)c.drawArc(15,158,35,178,-43,86,false,paint);
            }
        }
    }
    private String homePackage(){
        ResolveInfo home=getPackageManager().resolveActivity(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY);
        return home==null||home.activityInfo==null?null:home.activityInfo.packageName;
    }
    void updateWatchLayout(){
        IBinder current=tasks;
        if(current==null)return;
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInt(getSharedPreferences("placement",0).getBoolean("youtubeLandscape",false)?1:0);
            in.writeStrongBinder(edgeMode.getBinder());
            in.writeString(homePackage());
            if(!current.transact(IBinder.FIRST_CALL_TRANSACTION+4,in,out,0))
                android.util.Log.w("DuoLower","YouTube layout unavailable");
        }catch(RemoteException disconnected){android.util.Log.w("DuoLower","Task service disconnected");}
        finally{in.recycle();out.recycle();}
    }
    public int onStartCommand(Intent intent,int flags,int startId){
        if(!getSharedPreferences("placement",0).getBoolean("enabled",true)||intent==null || intent.getExtras()==null){stopSelf();return START_NOT_STICKY;}
        tasks=intent.getExtras().getBinder("tasks");
        if(tasks==null){stopSelf();return START_NOT_STICKY;}
        IBinder current=tasks;
        try{current.linkToDeath(()->ui.post(()->{if(tasks==current)stopSelf();}),0);}catch(RemoteException e){stopSelf();}
        updateWatchLayout();
        return START_REDELIVER_INTENT;
    }
    private void openDrawer(int screen){
        Context host=activity!=null?activity:SwipeService.connected!=null?SwipeService.connected:this;
        Intent intent=new Intent(host,AppDrawer.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_USER_ACTION|
            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS|Intent.FLAG_ACTIVITY_NO_ANIMATION);
        host.startActivity(intent,ActivityOptions.makeBasic().setLaunchDisplayId(screen).toBundle());
    }
    List<Entry> request(int screen,int action,int task,String base)throws Exception{
        return request(screen,action,task,base,null);
    }
    List<Entry> request(int screen,int action,int task,String base,Entry peer)throws Exception{
        List<Entry> result=new ArrayList<>();
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInt(screen);in.writeInt(action);in.writeInt(task);in.writeString(base);
            in.writeString(homePackage());
            if(action==3||action==4||action==5)in.writeInt(followMedia()?1:0);
            if(action==5||action==10){in.writeInt(peer.id);in.writeString(peer.component.flattenToString());}
            if(tasks==null||!tasks.transact(IBinder.FIRST_CALL_TRANSACTION,in,out,0))throw new IOException();
            int count=out.readInt();
            if(count<0||count>128)throw new IOException();
            for(int i=0;i<count;i++){
                int id=out.readInt();
                ComponentName app=ComponentName.unflattenFromString(out.readString());
                int placement=out.readInt();
                if(app==null||id<0||!SwitchPolicy.valid(placement))throw new IOException();
                result.add(new Entry(getPackageManager(),id,app,placement));
            }
        }finally{in.recycle();out.recycle();}
        return result;
    }
    static final class Entry {
        final int id;
        final ComponentName component;
        final boolean top,both,settingsVisible,background,canSwap;
        int uid=-1;
        String label;
        Drawable icon;
        Entry(PackageManager pm,int id,ComponentName component,int placement){
            this.id=id;this.component=component;
            background=(placement&SwitchPolicy.BACKGROUND)!=0;settingsVisible=(placement&SwitchPolicy.SETTINGS)!=0;
            top=(placement&3)!=0;both=(placement&3)==SwitchPolicy.BOTH;
            canSwap=SwitchPolicy.partner(top,both,background)&&(placement&SwitchPolicy.NOT_PARTNER)==0;
            label=component.getPackageName();
            try{
                ApplicationInfo app=pm.getApplicationInfo(label,0);
                uid=app.uid;
                icon=app.loadIcon(pm);
                label=app.loadLabel(pm).toString();
            }catch(PackageManager.NameNotFoundException ignored){}
        }
    }
    List<Entry> snapshot(int screen)throws Exception{
        return request(screen,0,0,"");
    }
    void openTrackpad(){openInput("pad");}
    void openInput(String inputMode){
        if(busy||display<=0||tasks==null||getSystemService(KeyguardManager.class).isKeyguardLocked())return;
        String selected=android.provider.Settings.Secure.getString(getContentResolver(),
            android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);
        ComponentName ime=selected==null?null:ComponentName.unflattenFromString(selected);
        if(ime==null||!"org.dualkit.app".equals(ime.getPackageName())||
            getPackageManager().checkSignatures(getPackageName(),ime.getPackageName())!=PackageManager.SIGNATURE_MATCH){
            if(sheet!=null)sheet.message("Select DualKit as your keyboard");
            else Access.note(this,"Select DualKit as your keyboard first.");
            return;
        }
        final int screen=display;
        boolean page=activity!=null;
        reset();
        lastAction="keyboard";
        final int ticket=generation;
        worker.execute(()->{
            if(ticket!=generation||getSystemService(KeyguardManager.class).isKeyguardLocked())return;
            boolean focused;
            try{request(screen,8,0,"");focused=true;}catch(Exception noChange){focused=false;}
            ui.postDelayed(()->sendControls(ticket,screen,inputMode,false),page||focused?220:0);
        });
    }
    void sendControls(int ticket,int screen,String inputMode,boolean retry){
        if(ticket!=generation||screen!=display||sheet!=null||getSystemService(KeyguardManager.class).isKeyguardLocked())return;
        Intent launch=new Intent("org.dualkit.app.OPEN_PAD").putExtra("mode",inputMode).setPackage("org.dualkit.app")
            .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY|Intent.FLAG_RECEIVER_FOREGROUND);
        sendOrderedBroadcast(launch,"org.dualkit.app.PANEL_FOCUS",new BroadcastReceiver(){
            public void onReceive(Context context,Intent result){
                if(getResultCode()==Activity.RESULT_OK||ticket!=generation||sheet!=null)return;
                if(!retry&&!getSystemService(KeyguardManager.class).isKeyguardLocked()){
                    try{
                        Intent ready=new Intent(Lower.this,InputReady.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|
                            Intent.FLAG_ACTIVITY_NO_ANIMATION|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
                        startActivity(ready,ActivityOptions.makeBasic().setLaunchDisplayId(0).toBundle());
                        ui.postDelayed(()->sendControls(ticket,screen,inputMode,true),1050);
                        return;
                    }catch(RuntimeException ignored){}
                }
                Toast.makeText(Lower.this,"Tap a text field to connect the keyboard.",Toast.LENGTH_SHORT).show();
            }
        },ui,Activity.RESULT_CANCELED,null,null);
    }
    long pendingHomeUntil,firstSwipeDown=-1;
    void show(){
        if(display<0||ctx==null||sheet!=null||loading)return;
        loading=true;
        final int ticket=++generation,screen=display;
        worker.execute(()->{
            List<Entry> entries;
            try{entries=snapshot(screen);}
            catch(Exception e){android.util.Log.e("DuoLower","List failed",e);entries=null;}
            final List<Entry> result=entries;
            ui.post(()->{
                if(ticket!=generation||screen!=display)return;
                loading=false;
                if(getSystemService(KeyguardManager.class).isKeyguardLocked()){reset();return;}
                if(openInActivity(result)){
                    return;
                }
                Panel panel=new Panel(result);
                sheet=panel;
                WindowManager.LayoutParams lp=params(WIDTH,-2);
                // Only the open sheet takes keys. Leave the editor connected to its IME.
                lp.flags=(lp.flags&~FLAG_NOT_FOCUSABLE)|FLAG_WATCH_OUTSIDE_TOUCH|FLAG_ALT_FOCUSABLE_IM;
                lp.y=42;
                try{
                    if(activity!=null)activity.present(panel);else wm.addView(panel,lp);
                    mounts++;opened++;lastOpen=SystemClock.elapsedRealtime();
                    if(pendingHomeUntil>SystemClock.uptimeMillis())panel.post(panel::toLauncher);
                    pendingHomeUntil=0;
                }catch(WindowManager.InvalidDisplayException gone){detach();ui.postDelayed(this::attach,500);}
            });
        });
    }
    void reset(){
        generation++;busy=false;loading=false;pendingHomeUntil=0;firstSwipeDown=-1;
        if(move!=null&&!move.committed)move.clear();
        SwitcherActivity page=activity;activity=null;
        Panel old=sheet;sheet=null;
        if(old!=null){
            old.animate().cancel();
            if(old.collapse!=null)old.collapse.cancel();
            if(page==null)remove(old);
            else if(old.getParent() instanceof ViewGroup)((ViewGroup)old.getParent()).removeView(old);
            releases++;
        }
        if(page!=null&&!page.isFinishing())page.finish();
    }
    // Pass the app's icon across the hinge without copying either screen's contents.
    // The short black fade starts before Android reparents the task.
    Move move;
    int moves, arrivals, sequences, upwardFrames;
    final class Curtain extends FrameLayout {
        final WindowManager owner;
        final ImageView icon;
        final boolean source;
        Curtain(Context context,Entry entry,boolean source){
            super(context);this.source=source;
            owner=context.getSystemService(WindowManager.class);
            setBackgroundColor(Color.BLACK);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            icon=new ImageView(context);
            Drawable art=entry.icon;
            if(art!=null && art.getConstantState()!=null)
                icon.setImageDrawable(art.getConstantState().newDrawable(context.getResources()).mutate());
            if(icon.getDrawable()==null)icon.setImageDrawable(getPackageManager().getDefaultActivityIcon());
            int size=source?96:144;
            LayoutParams lp=new LayoutParams(size,size,source?Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM:Gravity.CENTER);
            if(source)lp.bottomMargin=24;
            addView(icon,lp);
            icon.setTranslationY(source?-68:540);
            icon.setAlpha(source?1f:0f);
            setAlpha(0);
        }
        void mount(){
            WindowManager.LayoutParams p=params(-1,-1);
            p.flags|=FLAG_NOT_TOUCHABLE|FLAG_NOT_FOCUSABLE;
            p.alpha=source?.64f:1f;
            p.setTitle("Duo app transition");
            owner.addView(this,p);
            mounted=true;
            enter();
        }
        boolean mounted;
        void enter(){
            animate().alpha(1).setDuration(110).setInterpolator(EASE).start();
            if(source)icon.animate().translationY(120).setDuration(135).setInterpolator(EXIT).start();
            else{
                icon.animate().alpha(1).translationY(0).setStartDelay(28)
                    .setDuration(228).setInterpolator(EASE).start();
                getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
                    public boolean onPreDraw(){
                        if(icon.getAlpha()>.3f&&getAlpha()>.3f){
                            getViewTreeObserver().removeOnPreDrawListener(this);
                            upwardFrames++;
                        }
                        return true;
                    }
                });
            }
        }
        void reveal(boolean success,long settle){
            animate().alpha(0).setStartDelay(success?(source?32:settle):0).setDuration(160).setInterpolator(EASE).start();
        }
        void dispose(){
            animate().cancel();icon.animate().cancel();
            if(mounted&&(isAttachedToWindow()||getParent()!=null))try{owner.removeViewImmediate(this);}
            catch(IllegalArgumentException|WindowManager.InvalidDisplayException ignored){}
        }
    }
    final class Move {
        final int sequence=++sequences;
        Curtain top;
        Entry destination;
        ArrivalActivity page;
        Runnable pending;
        final Runnable commit=()->{
            Runnable action=pending;
            pending=null;
            if(move==this&&action!=null)action.run();
        };
        void schedule(Runnable action){
            pending=action;
            ui.postDelayed(commit,destination!=null?380:top!=null&&!top.source?158:128);
        }
        void ready(){
            if(pending==null)return;
            ui.removeCallbacks(commit);
            ui.postDelayed(commit,185);
        }
        Presentation handoff;
        FrameLayout stage;
        ImageView icon;
        boolean committed;
        long started;
        final Runnable expire=this::clear;
        void start(Entry entry,Entry peer){
            if(move!=null)move.clear();
            move=this;
            try{
                Display lower=screens.getDisplay(display);
                if(lower==null||!lower.isValid())throw new IllegalStateException("Lower display unavailable");
                handoff=new Presentation(Lower.this,lower,android.R.style.Theme_Material_NoActionBar_Fullscreen);
                Window window=handoff.getWindow();
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setWindowAnimations(0);
                window.setDecorFitsSystemWindows(false);
                window.setNavigationBarContrastEnforced(false);
                window.clearFlags(FLAG_DIM_BEHIND);
                window.addFlags(FLAG_NOT_FOCUSABLE|FLAG_NOT_TOUCHABLE);
                window.setTitle("Duo screen transfer");
                stage=new FrameLayout(handoff.getContext());
                stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                stage.setBackgroundColor(Color.BLACK);
                stage.setAlpha(0);
                icon=new ImageView(handoff.getContext());
                // Each screen shows its own incoming app during an exchange.
                Drawable image=peer==null?entry.icon:peer.icon;
                if(image!=null&&image.getConstantState()!=null)
                    icon.setImageDrawable(image.getConstantState().newDrawable(getResources()).mutate());
                else icon.setImageDrawable(getPackageManager().getDefaultActivityIcon());
                stage.addView(icon,new FrameLayout.LayoutParams(120,120,Gravity.CENTER));
                icon.setTranslationY(peer!=null?-480:entry.top?-104:0);
                handoff.setContentView(stage);
                handoff.show();
                started=SystemClock.uptimeMillis();
                stage.animate().alpha(1).setDuration(112).setInterpolator(EASE).start();
                if(entry.top||peer!=null)icon.animate().translationY(0).setDuration(280).setInterpolator(EASE).start();
                else icon.animate().translationY(-550).setDuration(165).setInterpolator(EXIT).start();
                if(!entry.top&&activity!=null){
                    destination=entry;
                    Intent launch=new Intent(Lower.this,ArrivalActivity.class)
                        .putExtra("sequence",sequence)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION|
                                  Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
                    activity.startActivity(launch,ActivityOptions.makeBasic().setLaunchDisplayId(0).toBundle());
                }else if(activity==null){
                    Context upper=createDisplayContext(screens.getDisplay(0)).createWindowContext(TYPE_APPLICATION_OVERLAY,null);
                    top=new Curtain(upper,entry,entry.top);
                    top.mount();
                }
                moves++;
                ui.postDelayed(expire,1000);
            }catch(RuntimeException e){clear();android.util.Log.w("DuoLower","Skipping transition",e);}
        }
        void finish(boolean ok){
            if(move!=this)return;
            if(ok)arrivals++;
            // Task visibility precedes the first frame at the new resolution.
            long settle=ok?Math.max(top!=null&&!top.source?175:70,365-(SystemClock.uptimeMillis()-started)):0;
            if(top!=null)top.reveal(ok,settle);
            stage.animate().alpha(0).setStartDelay(settle).setDuration(160).setInterpolator(EASE)
                .withEndAction(this::clear).start();
        }
        void clear(){
            if(move!=this)return;
            ui.removeCallbacks(expire);
            ui.removeCallbacks(commit);pending=null;
            move=null;
            if(page!=null&&!page.isFinishing())page.finish();
            if(top!=null)top.dispose();
            if(stage!=null)stage.animate().cancel();
            if(icon!=null)icon.animate().cancel();
            if(handoff!=null&&handoff.isShowing())handoff.dismiss();
        }
    }
    void act(Entry item,int action){
        Panel current=sheet;
        if(current==null||busy||current.leaving)return;
        busy=true;
        final int screen=display,ticket=generation;
        Entry peer=action==5?current.partner():action==10?current.displaced(item):null;
        if(action==10&&peer==null){busy=false;current.message("Screen changed. Reopen the switcher.");return;}
        if(action==5&&peer==null){busy=false;return;}
        boolean moving=action==3||action==4||action==5;
        boolean closing=action==2||action==6;
        Move transition=moving && getSharedPreferences("placement",0).getBoolean("motion",true) && ValueAnimator.areAnimatorsEnabled()?new Move():null;
        if(transition!=null)transition.start(item,peer);
        Runnable submit=()->{
            if(screen!=display||ticket!=generation||sheet!=current)return;
            if(transition!=null)transition.committed=true;
            worker.execute(()->{
            boolean success=false;
            try{
                request(screen,action,item.id,item.component.flattenToString(),peer);
                success=true;
            }catch(Exception e){android.util.Log.w("DuoLower","Task action failed",e);}
            final boolean ok=success;
            ui.post(()->{
                if(ok&&action==10)PanelService.restored(item.uid,screen);
                if(transition!=null)transition.finish(ok);
                if(ticket!=generation||current!=sheet)return;
                if(!ok){
                    busy=false;
                    current.message(action==5?"Couldn’t swap apps. Reopen the switcher.":moving?"Couldn’t move this app":closing?"Couldn’t close this window":"App no longer available");
                }else if(closing)current.erase(item);
                else current.postDelayed(()->{
                    if(sheet==current){busy=false;current.leave();}
                },(action==1||action==9)?45:transition==null?0:95);
            });
            });
        };
        if(transition!=null&&move==transition)transition.schedule(submit);
        else submit.run();
    }
    void press(View v){
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x326981fa),
                null,round(Color.WHITE,20)));
    }
    final class Glyph extends View {
        final int dir;
        final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(int dir,int color){
            super(ctx);this.dir=dir;ink.setColor(color);ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeCap(Paint.Cap.ROUND);ink.setStrokeJoin(Paint.Join.ROUND);ink.setStrokeWidth(4f);
        }
        protected void onDraw(Canvas c){
            c.translate(getWidth()/2f,getHeight()/2f);
            if(dir==0){c.drawLine(-12,-12,12,12,ink);c.drawLine(-12,12,12,-12,ink);}
            else if(dir==2){
                for(int i=0;i<2;i++){
                    c.drawLine(9,-15,9,15,ink);
                    c.drawLine(1,7,9,15,ink);c.drawLine(17,7,9,15,ink);
                    c.rotate(180);
                }
            }else if(dir==3||dir==4){
                if(dir==3)c.translate(0,9.5f);
                c.drawRoundRect(-16,-17,16,-2,3,3,ink);
                if(dir==4)c.drawRoundRect(-16,3,16,18,3,3,ink);
            }else{
                c.scale(1,dir);
                c.drawLine(0,-15,0,15,ink);
                c.drawLine(-12,3,0,15,ink);c.drawLine(12,3,0,15,ink);
            }
        }
    }
    final class Panel extends LinearLayout {
        final LinearLayout rows=new LinearLayout(ctx);
        final ScrollView scroll=new ScrollView(ctx);
        final TextView heading=text("Switch apps",41,WHITE);
        final ArrayList<View> shortcuts=new ArrayList<>();
        final List<Entry> list;
        ValueAnimator collapse;
        boolean leaving,drag,rising,allowRise;
        float startY,startX;
        long startTime;
        static final int ROW=134;
        Panel(List<Entry> entries){
            super(ctx);list=entries;
            setFocusableInTouchMode(true);
            setOrientation(VERTICAL);
            setPadding(24,10,24,14);
            GradientDrawable shell=round(PANEL,38);shell.setStroke(2,0xff383838);
            setBackground(shell);setClipToOutline(true);
            LinearLayout bar=new LinearLayout(ctx);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            View modes=LayoutInflater.from(ctx).inflate(helium314.keyboard.latin.R.layout.duo_modes,bar,false);
            int target=Math.min(100,Math.max(56,(WIDTH-215)/6));
            for(int id:new int[]{helium314.keyboard.latin.R.id.duo_typing,helium314.keyboard.latin.R.id.duo_trackpad,helium314.keyboard.latin.R.id.duo_combined}){
                ImageButton choice=modes.findViewById(id);
                choice.getLayoutParams().width=target;
                String mode=id==helium314.keyboard.latin.R.id.duo_typing?"keys":
                    id==helium314.keyboard.latin.R.id.duo_combined?"both":"pad";
                choice.setOnClickListener(v->openControls(mode));
                PadFocus.mark(choice);shortcuts.add(choice);
            }
            bar.addView(modes,3*target,-1);
            heading.setGravity(Gravity.CENTER);
            if(WIDTH<790){heading.setText(WIDTH<610?"Apps":"Switch apps");heading.setTextSize(0,28);}
            bar.addView(heading,new LinearLayout.LayoutParams(0,-1,1));
            TextView done=text("Done",34,BLUE);done.setGravity(Gravity.CENTER);
            done.setOnClickListener(v->leave());press(done);FrameLayout end=new FrameLayout(ctx);
            PadFocus.mark(done);shortcuts.add(done);
            end.addView(done,new FrameLayout.LayoutParams(Math.min(180,target*2),-1,Gravity.END));
            bar.addView(end,3*target,-1);
            addView(bar,-1,96);
            View divider=new View(ctx);divider.setBackgroundColor(DIVIDER);addView(divider,-1,2);
            rows.setOrientation(VERTICAL);
            scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
            scroll.addView(rows);
            if(entries==null)addEmpty("Couldn’t load apps");
            else if(entries.isEmpty())addEmpty("No apps open");
            else for(Entry e:entries)rows.addView(row(e),-1,ROW);
            addView(scroll,-1,Math.min(MAX_HEIGHT-122,ROW*rows.getChildCount()));
            setAlpha(0f);
            setTranslationY(64);
            addOnLayoutChangeListener(new OnLayoutChangeListener(){
                public void onLayoutChange(View v,int l,int t,int r,int b,int a,int d,int f,int g){
                    removeOnLayoutChangeListener(this);
                    if(sheet==Panel.this&&!leaving&&!drag)settle();
                }
            });
        }
        void addEmpty(String title){
            TextView empty=text(title,33,MUTED);empty.setPadding(20,0,8,0);
            rows.addView(empty,-1,ROW);
        }
        Entry displaced(Entry item){
            if(!item.top||item.background||item.both||!PanelService.canRestore(item.uid,display))return null;
            for(Entry e:list)if(!e.top&&!e.background)return e;
            return null;
        }
        Entry partner(){
            for(Entry other:list)if(other.canSwap)return other;
            return null;
        }
        View row(Entry e){
            LinearLayout row=new LinearLayout(ctx);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(18,0,4,0);
            ImageView icon=new ImageView(ctx);
            if(e.icon!=null)icon.setImageDrawable(e.icon);
            else icon.setImageDrawable(ctx.getPackageManager().getDefaultActivityIcon());
            if(WIDTH>=710)row.addView(icon,78,78);
            LinearLayout labels=new LinearLayout(ctx);labels.setOrientation(VERTICAL);
            labels.setPadding(26,0,10,0);labels.setGravity(Gravity.CENTER_VERTICAL);
            TextView name=text(e.label,35,WHITE);
            name.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            labels.addView(name,-1,49);
            String location=e.both?"Both screens":e.background?(e.top?"Top":"Bottom")+" · Bring to front":e.top?"Top screen":"Bottom screen";
            boolean restore=displaced(e)!=null;
            boolean modes=(e.top||e.both)&&!e.background&&PanelService.offersScreenModes(e.uid,display);
            labels.addView(text(location,27,MUTED),-1,38);
            row.addView(labels,new LinearLayout.LayoutParams(0,-1,1));
            if(!e.both){
                row.setOnClickListener(v->act(e,restore?10:e.top?9:1));press(row);
            }
            if(modes||restore){
                boolean both=!e.both;
                String label=both?"Use both screens":"Use top only";
                LinearLayout button=new LinearLayout(ctx);
                button.setGravity(Gravity.CENTER_VERTICAL);
                button.setContentDescription(label+" for "+e.label);
                button.addView(new Glyph(both?4:3,BLUE),54,54);
                int buttonWidth=78;
                if(WIDTH>=710){
                    TextView caption=text(label,32,BLUE);
                    button.addView(caption,new LinearLayout.LayoutParams(0,-1,1));
                    buttonWidth=54+(int)Math.ceil(caption.getPaint().measureText("Use both screens"))+24;
                }
                button.setOnClickListener(v->{
                    if(sheet!=this||busy||leaving)return;
                    if(restore){act(e,10);return;}
                    if(PanelService.requestScreenMode(e.uid,display,both))leave();
                    else message("Screen changed. Reopen the switcher.");
                });
                press(button);
                row.addView(button,buttonWidth,100);
            }else if(!e.both){
                LinearLayout move=new LinearLayout(ctx);move.setGravity(Gravity.CENTER_VERTICAL);
                Entry peer=e.top?null:partner();
                move.setContentDescription(peer!=null?"Swap "+e.label+" with "+peer.label:
                    "Move "+e.label+" to the "+(e.top?"bottom":"top")+" screen");
                move.addView(new Glyph(peer!=null?2:e.top?1:-1,BLUE),54,54);
                if(WIDTH>=710)move.addView(text(peer!=null?"Swap":e.top?"Move down":"Move up",32,BLUE),-2,-1);
                move.setOnClickListener(v->act(e,peer!=null?5:e.top?4:3));press(move);
                row.addView(move,WIDTH<710?78:246,100);
            }
            Glyph close=new Glyph(0,MUTED);
            close.setContentDescription("Close "+e.label+" on "+(e.both?"both screens":e.top?"the top screen":"the bottom screen"));
            close.setOnClickListener(v->act(e,e.top?6:2));press(close);
            row.addView(close,WIDTH<710?78:108,100);
            if(row.isClickable())PadFocus.mark(row);
            for(int i=0;i<row.getChildCount();i++){
                View child=row.getChildAt(i);
                if(child.isClickable())PadFocus.mark(child);
            }
            return row;
        }
        void message(String msg){
            heading.setTextSize(0,32);heading.setText(msg);heading.setTextColor(0xffffbea7);
            heading.postDelayed(()->{
                heading.setText("Switch apps");heading.setTextSize(0,41);heading.setTextColor(WHITE);
            },1700);
        }
        void settle(){
            animate().cancel();
            animate().translationY(0).alpha(1).setDuration(185).setInterpolator(EASE).start();
        }
        void openControls(String inputMode){
            if(sheet!=this||leaving||busy||getSystemService(KeyguardManager.class).isKeyguardLocked())return;
            openInput(inputMode);
        }
        void toLauncher(){
            if(sheet!=this||busy||leaving||getSystemService(KeyguardManager.class).isKeyguardLocked())return;
            busy=true;
            final int screen=display,ticket=generation;
            final boolean overlay=activity==null;
            worker.execute(()->{
                try{
                    // A Settings window can hide an attached overlay. In that case the
                    // user is opening the visible switcher for the first time.
                    if(overlay){
                        for(Entry entry:snapshot(screen))if(entry.settingsVisible){
                            ui.post(()->{if(ticket==generation&&sheet==this){reset();show();}});
                            return;
                        }
                    }
                    if(ticket!=generation||screen!=display||sheet!=this||
                       getSystemService(KeyguardManager.class).isKeyguardLocked()){
                        ui.post(()->{if(sheet==this){busy=false;settle();}});
                        return;
                    }
                    ui.post(()->{
                        if(ticket!=generation||sheet!=this||display!=screen)return;
                        if(getSystemService(KeyguardManager.class).isKeyguardLocked()){reset();return;}
                        try{openDrawer(screen);}catch(RuntimeException denied){
                            busy=false;settle();message("Couldn’t open apps");return;
                        }
                        homes++;lastAction="drawer";
                        busy=false;leaving=true;
                        animate().cancel();
                        animate().translationY(-78).alpha(0).setDuration(145).setInterpolator(EXIT)
                            .withEndAction(()->{if(sheet==this)reset();}).start();
                    });
                }catch(Exception failed){
                    ui.post(()->{
                        if(ticket!=generation||sheet!=this)return;
                        busy=false;settle();message("Couldn’t open apps");
                    });
                }
            });
        }
        void leave(){
            if(sheet!=this||leaving||busy)return;
            leaving=true;
            animate().cancel();
            animate().translationY(move!=null?22:Math.max(90,getTranslationY()+54)).alpha(0)
                .setDuration(145).setInterpolator(EXIT).withEndAction(()->{
                    if(sheet==this)reset();
                }).start();
        }
        void erase(Entry e){
            int index=list.indexOf(e);
            if(index<0||list.size()==1){busy=false;leave();return;}
            View victim=rows.getChildAt(index);
            final int from=scroll.getHeight(),to=Math.min(MAX_HEIGHT-122,(list.size()-1)*ROW);
            collapse=ValueAnimator.ofFloat(0,1);
            collapse.setDuration(205);collapse.setInterpolator(EASE);
            collapse.addUpdateListener(a->{
                float t=(Float)a.getAnimatedValue();
                victim.setAlpha(Math.max(0,1-2*t));
                victim.setTranslationX(36*t);
                victim.getLayoutParams().height=Math.round(ROW*(1-t));
                scroll.getLayoutParams().height=Math.round(from+(to-from)*t);
                victim.requestLayout();scroll.requestLayout();
            });
            collapse.addListener(new AnimatorListenerAdapter(){
                public void onAnimationEnd(Animator a){
                    if(sheet!=Panel.this)return;
                    rows.removeView(victim);list.remove(e);collapse=null;
                    if(e.top||!e.background){
                        // Closing a foreground app can reveal another window or Home.
                        worker.execute(()->{
                            List<Entry> refreshed;
                            try{refreshed=snapshot(display);}
                            catch(Exception error){ui.post(()->{if(sheet==Panel.this){busy=false;leave();}});return;}
                            ui.post(()->{
                                if(sheet!=Panel.this)return;
                                busy=false;
                                if(refreshed.isEmpty()){leave();return;}
                                list.clear();list.addAll(refreshed);rows.removeAllViews();
                                for(Entry entry:list)rows.addView(row(entry),-1,ROW);
                                scroll.getLayoutParams().height=Math.min(MAX_HEIGHT-122,ROW*list.size());
                                scroll.requestLayout();
                            });
                        });
                    }else busy=false;
                }
            });
            collapse.start();
        }
        @Override public boolean dispatchKeyEvent(KeyEvent event){
            int key=event.getKeyCode();
            boolean back=PadFocus.back(key)||key==KeyEvent.KEYCODE_BACK;
            if(!back&&!PadFocus.confirm(key)&&!PadFocus.arrow(key))return super.dispatchKeyEvent(event);
            if(leaving||busy||event.isCanceled()||event.getAction()!=KeyEvent.ACTION_DOWN||
                (event.getRepeatCount()>0&&!PadFocus.arrow(key)))return true;
            if(back){leave();return true;}
            ArrayList<List<View>> grid=new ArrayList<>();
            grid.add(shortcuts);
            for(int i=0;i<rows.getChildCount();i++){
                if(!(rows.getChildAt(i) instanceof LinearLayout row))continue;
                ArrayList<View> actions=new ArrayList<>();
                if(row.isClickable())actions.add(row);
                for(int j=0;j<row.getChildCount();j++){
                    View child=row.getChildAt(j);
                    if(child.isClickable())actions.add(child);
                }
                if(!actions.isEmpty())grid.add(actions);
            }
            View focus=findFocus();
            int r=0,c=-1;
            for(;r<grid.size();r++){
                c=grid.get(r).indexOf(focus);
                if(c>=0)break;
            }
            if(c<0){
                r=key==KeyEvent.KEYCODE_DPAD_UP?0:Math.min(1,grid.size()-1);
                c=0;
            }else if(PadFocus.confirm(key)){focus.performClick();return true;}
            else if(key==KeyEvent.KEYCODE_DPAD_UP)r=Math.max(0,r-1);
            else if(key==KeyEvent.KEYCODE_DPAD_DOWN)r=Math.min(grid.size()-1,r+1);
            else c+=key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1;
            List<View> controls=grid.get(r);
            PadFocus.select(controls.get(Math.max(0,Math.min(c,controls.size()-1))));
            return true;
        }
        public boolean dispatchTouchEvent(MotionEvent ev){
            int a=ev.getActionMasked();
            if(a==MotionEvent.ACTION_OUTSIDE){
                // The second edge swipe is also an outside touch for the overlay.
                long time=ev.getEventTime();
                postDelayed(()->{if(sheet==this&&edgeDownTime!=time)leave();},55);
                return true;
            }
            if(busy||leaving)return true;
            if(a==MotionEvent.ACTION_DOWN){
                startY=ev.getRawY();startX=ev.getRawX();startTime=ev.getEventTime();drag=false;
                allowRise=SwitchPolicy.secondSwipe(firstSwipeDown,ev.getDownTime())&&(ev.getY()<scroll.getTop()||!scroll.canScrollVertically(1));
            }
            float dy=ev.getRawY()-startY;
            if(!drag && a==MotionEvent.ACTION_MOVE && Math.abs(dy)>18 &&
                    Math.abs(dy)>1.25f*Math.abs(ev.getRawX()-startX) &&
                    (dy<0?allowRise:!scroll.canScrollVertically(-1))){
                drag=true;rising=dy<0;animate().cancel();
                MotionEvent cancel=MotionEvent.obtain(ev);cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);cancel.recycle();
            }
            if(drag){
                float distance=Math.max(0,(rising?-dy:dy)-12);
                setTranslationY(rising?-Math.min(56,distance*.38f):distance*.8f);
                setAlpha(Math.max(rising?.76f:.25f,1-distance/420));
                if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){
                    drag=false;
                    float travel=rising?-dy:dy;
                    if(a==MotionEvent.ACTION_UP && (travel>105||(travel>50&&ev.getEventTime()-startTime<180))){
                        if(rising)toLauncher();else leave();
                    }else settle();
                }
                return true;
            }
            return super.dispatchTouchEvent(ev);
        }
        public boolean onTouchEvent(MotionEvent e){return true;}
    }
}
