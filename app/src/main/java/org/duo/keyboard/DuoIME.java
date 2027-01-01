// SPDX-License-Identifier: GPL-3.0-only
package org.duo.keyboard;

import android.app.Dialog;
import android.app.KeyguardManager;
import android.app.Presentation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import org.duo.lower.Rules;
import org.duo.lower.Lower;
import helium314.keyboard.latin.BuildConfig;
import helium314.keyboard.latin.LatinIME;
import helium314.keyboard.latin.R;
import helium314.keyboard.keyboard.KeyboardSwitcher;

/** The same LatinIME view, input logic and editor connection serve both displays. */
public final class DuoIME extends LatinIME implements DisplayManager.DisplayListener {
    // ResourceUtils and the layout parser read these on the IME's UI thread.
    public static int panelWidth, keyHeight;
    public static boolean expanded;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private DisplayManager screens;
    private static DuoIME current;
    public static boolean resumeAfterUnlock(int display,String mode){
        DuoIME ime=current;
        if(ime==null)return false;
        Display target=ime.lower();
        if(target==null||target.getDisplayId()!=display)return false;
        ime.manual.start(display);
        ime.chooseMode(mode);
        ime.beginPanel(mode,0);
        if(ime.input!=null&&ime.dock!=null){
            ime.active=true;
            ime.explicitHide=false;
            ime.openQuickPad.run();
        }
        return true;
    }
    private Dialog panel;
    private static final java.util.ArrayDeque<String> transitions=new java.util.ArrayDeque<>();
    private static void trace(String event){
        if(transitions.size()>=32)transitions.removeFirst();
        transitions.addLast(android.os.SystemClock.uptimeMillis()+" "+event);
    }
    private FrameLayout dock, remote;
    private View input;
    private LinearLayout frame, cursor;
    private boolean active, below;
    private DuoPad pad;
    private Boolean override;
    private int side;
    private final Runnable refresh = () -> { if(active) arrange(true); };
    private final Runnable idleTrim = () -> {
        if(!this.active&&!this.quickPad&&!this.manual.open())trimIdleMemory();
    };

    private final Runnable panelPolicyChanged=()->{
        if(!active||panel==null)return;
        boolean overlay=useOverlay();
        if((panel instanceof Presentation)!=overlay)return;
        Display target=lower();
        if(target==null){schedule();return;}
        Dialog previous=panel;
        FrameLayout content=remote;
        if(!showPanel(target,overlay))return;
        trace("Window priority changed overlay="+overlay);
        previous.setOnDismissListener(null);
        // Keep the last frame until the replacement window has submitted its first one.
        content.getViewTreeObserver().addOnPreDrawListener(()->false);
        Runnable retire=()->{if(previous.isShowing())previous.dismiss();};
        remote.getViewTreeObserver().registerFrameCommitCallback(retire);
        ui.postDelayed(retire,350);
        arrange(true);
    };

    private static final ManualPanel.Handoff handoff=new ManualPanel.Handoff();
    private boolean quickPad,combined;
    private String requestedMode;
    // A non-editing video window can acknowledge the IME request without showing it.
    // Only finish a pending, user-requested switcher launch on an unlocked lower display.
    private final Runnable ensureManualView=()->{
        if(!quickPad||active||lower()==null||!getCurrentInputStarted())return;
        try{showWindow(true);}catch(WindowManager.BadTokenException stale){/* Rebinding. */}
    };
    private final Runnable resumePanel=()->{
        if(!quickPad||lower()==null)return;
        if(active)tryQuickPad();
        else{
            requestShowSelf(0);
            ui.removeCallbacks(ensureManualView);
            ui.postDelayed(ensureManualView,350);
        }
    };
    @Override public void onStartInput(EditorInfo info,boolean restarting){
        ui.removeCallbacks(idleTrim);
        super.onStartInput(info,restarting);
        Display target=lower();
        String mode=handoff.take(target==null?-1:target.getDisplayId(),android.os.SystemClock.elapsedRealtime());
        if(mode!=null&&!manual.open()&&!quickPad){
            // The launcher can finish its first editor before the posted view setup runs.
            manual.start(target.getDisplayId());
            chooseMode(mode);
            beginPanel(mode,0);
        }
    }
    private void beginPanel(String mode,int delay){
        requestedMode=mode;
        quickPad=true;
        ui.removeCallbacks(cancelQuickPad);
        ui.removeCallbacks(resumePanel);
        ui.postDelayed(cancelQuickPad,1500);
        ui.postDelayed(resumePanel,delay);
    }
    private final ManualPanel manual=new ManualPanel();
    private void chooseMode(String mode){
        manual.select(mode);
        Display target=lower();
        if(target!=null&&manual.retain(target.getDisplayId()))Lower.manualMode(target.getDisplayId(),mode);
    }
    private final Runnable openQuickPad=()->{
        Display target=lower();
        if(!quickPad||!active||input==null||target==null)return;
        manual.start(target.getDisplayId());
        chooseMode(requestedMode);
        if(pad!=null&&(!manual.wantsPad()||manual.combined()!=combined))closePad();
        below=true;
        override=true;
        arrange(true);
        ImageButton button=input.findViewById(R.id.duo_trackpad);
        if(button!=null&&button.getVisibility()==View.VISIBLE){
            quickPad=false;
        }
    };
    private final Runnable cancelQuickPad=()->{
        if(!quickPad)return;
        quickPad=false;manual.clear();Lower.manualClosed();
        Toast.makeText(this,"Tap a text field to open DualKit",Toast.LENGTH_SHORT).show();
    };
    private void tryQuickPad(){
        if(!quickPad)return;
        ui.removeCallbacks(openQuickPad);
        ui.post(openQuickPad);
    }
    private final BroadcastReceiver quickControl=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent request){
            if(lower()==null||!isOrderedBroadcast()||
                getPackageManager().checkSignatures("org.dualkit.app",getPackageName())!=
                    android.content.pm.PackageManager.SIGNATURE_MATCH)return;
            setResultCode(android.app.Activity.RESULT_OK);
            beginPanel(request.getStringExtra("mode")==null?"pad":request.getStringExtra("mode"),0);
        }
    };

    @Override public void onCreate(){
        super.onCreate();
        screens=getSystemService(DisplayManager.class);
        screens.registerDisplayListener(this,ui);
        current=this;
        registerReceiver(quickControl,new IntentFilter("org.dualkit.app.OPEN_PAD"),
            "org.dualkit.app.PANEL_FOCUS",ui,Context.RECEIVER_EXPORTED);
    }
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public boolean onEvaluateInputViewShown(){return true;}

    @Override public void setInputView(View view){
        super.setInputView(view);
        helium314.keyboard.latin.utils.ViewLayoutUtils.updateLayoutHeightOf(dock, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    @Override protected View inputHost(View view){
        cancelRepeat();
        closePad();
        if(input!=null && input.getParent() instanceof ViewGroup parent)parent.removeView(input);
        dock=new FrameLayout(this);
        // The IME can be mounted on a different display from the editor.
        dock.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(active&&v==dock&&(r-l!=or-ol||b-t!=ob-ot))schedule();
        });
        input=view;
        View.OnLayoutChangeListener gap=(v,l,t,r,b,ol,ot,or,ob)->{
            if(input==view&&active&&v.isShown())updateBrightnessGap();
        };
        view.findViewById(R.id.duo_edit_tools).addOnLayoutChangeListener(gap);
        view.findViewById(R.id.duo_pad_title).addOnLayoutChangeListener(gap);
        frame=view.findViewById(R.id.main_keyboard_frame);
        // The frame reserves the navigation area below the editing row. Do
        // not let LatinIME reserve it a second time inside the letter keys.
        frame.setOnApplyWindowInsetsListener((v,wi)->{
            int nav=wi.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
            if(active&&v==frame&&v.getPaddingBottom()!=navigationSpace(nav,panelWidth>0))schedule();
            return WindowInsets.CONSUMED;
        });
        cursor=new LinearLayout(this);
        frame.addView(cursor,new LinearLayout.LayoutParams(-1,80));
        dock.addView(view,-1,-1);
        if(active)schedule();
        return dock;
    }

    private int focusedSide(){
        if(getSystemService(KeyguardManager.class).isKeyguardLocked())return 0;
        try{
            Bundle result=getContentResolver().call(Uri.parse("content://org.dualkit.app.focus"),"side",null,null);
            return result==null?0:result.getInt("side",0);
        }catch(RuntimeException missing){return 0;}
    }
    @Override public void onStartInputView(EditorInfo info,boolean restarting){
        ui.removeCallbacks(idleTrim);
        if(!manual.open()&&(!active||!restarting)){closePad();override=null;}
        active=true;
        explicitHide=false;
        side=focusedSide();
        below=manual.open()||org.duo.lower.Rules.below(this,info==null?null:info.packageName);
        arrange(false);
        super.onStartInputView(info,restarting);
        tryQuickPad();
        schedule();
    }
    @Override public void onWindowShown(){super.onWindowShown();schedule();tryQuickPad();}
    private boolean retainManual(){
        if(!manual.open())return false;
        Display current=lower();
        return current!=null&&manual.retain(current.getDisplayId());
    }
    private void parkAutomaticPanel(){
        if(panel!=null&&active&&side==1&&!explicitHide&&lower()!=null)parkPanel(false);
    }
    private void editorEnded(){
        cancelRepeat();
        if(!retainManual()){
            parkAutomaticPanel();
            stopPanel();return;
        }
        // Android still finishes composition and releases the old InputConnection.
        // Keep only the secure, non-focusable lower display presentation alive.
        clearDetachedEditorSuggestions();
        schedule();
    }
    @Override public void onWindowHidden(){super.onWindowHidden();editorEnded();}
    @Override public void onFinishInputView(boolean finishing){super.onFinishInputView(finishing);editorEnded();}
    @Override public void onFinishInput(){super.onFinishInput();editorEnded();}
    private boolean explicitHide;
    @Override public void requestHideSelf(int flags){
        explicitHide=true;
        if(manual.open()||quickPad){
            if(lower()!=null)Lower.manualClosed();
            ui.removeCallbacks(cancelQuickPad);ui.removeCallbacks(openQuickPad);
            quickPad=false;
            stopPanel();
        }
        super.requestHideSelf(flags);
    }
    private void parkPanel(boolean requested){
        trace("park manual="+requested);
        panel.setOnDismissListener(null);
        if(input!=null)mount(dock);
        PanelBridge.park(panel,remote,requested);
        panel=null;remote=null;
    }
    @Override public void onDestroy(){
        if(current==this)current=null;
        Rules.unwatchPanel(panelPolicyChanged);
        Display target=quickPad?lower():null;
        if(retainManual()){
            handoff.save(manual,android.os.SystemClock.elapsedRealtime());
            if(panel!=null)parkPanel(true);
        }else if(target!=null){
            manual.start(target.getDisplayId());
            chooseMode(requestedMode);
            handoff.save(manual,android.os.SystemClock.elapsedRealtime());
        }
        parkAutomaticPanel();
        ui.removeCallbacks(resumePanel);
        ui.removeCallbacks(ensureManualView);
        unregisterReceiver(quickControl);
        ui.removeCallbacks(cancelQuickPad);
        ui.removeCallbacks(openQuickPad);
        ui.removeCallbacks(idleTrim);
        if(screens!=null)screens.unregisterDisplayListener(this);
        stopPanel();super.onDestroy();
    }
    @Override public void onTrimMemory(int level){
        super.onTrimMemory(level);
        if(!active&&!quickPad&&!manual.open()&&level>=TRIM_MEMORY_UI_HIDDEN){
            ui.removeCallbacks(idleTrim);
            trimIdleMemory();
        }
    }
    private void stopPanel(){
        if(panel!=null&&manual.open()&&!explicitHide&&lower()==null&&
                !getSystemService(KeyguardManager.class).isDeviceSecure()&&
                org.duo.lower.Panels.lower(this)!=null){
            panel.setOnDismissListener(null);
            if(input!=null)mount(dock);
            PanelBridge.sleep(panel,remote);
            panel=null;remote=null;
        }
        closePad();
        active=false;manual.clear();override=null;
        PanelService.panel(-1);
        Lower.keyboardGap(0,0);
        ui.removeCallbacks(refresh);cancelRepeat();
        dismissPanel();
        panelWidth=keyHeight=0;expanded=false;
        ui.removeCallbacks(idleTrim);
        ui.postDelayed(idleTrim,20_000L);
    }
    private void schedule(){ui.removeCallbacks(refresh);ui.post(refresh);}
    private void mount(FrameLayout parent){
        if(input.getParent()==parent)return;
        if(input.getParent() instanceof ViewGroup old)old.removeView(input);
        parent.addView(input,-1,-1);
    }
    private void dismissPanel(){
        Rules.unwatchPanel(panelPolicyChanged);
        Dialog old=panel;panel=null;remote=null;
        if(old!=null){
            if(input!=null)mount(dock);
            old.setOnDismissListener(null);
            if(old.isShowing()){
                trace("Dismiss active="+active+" manual="+manual.open()+" pending="+quickPad+" side="+side);
                old.dismiss();
            }
        }
    }
    private Display lower(){
        if(screens==null||getSystemService(KeyguardManager.class).isKeyguardLocked()||
                getSystemService(KeyguardManager.class).isDeviceLocked()||
                !getSystemService(android.os.PowerManager.class).isInteractive())return null;
        Display match=org.duo.lower.Panels.lower(this);
        return match!=null&&match.getState()==Display.STATE_ON?match:null;
    }
    @Override public void onDisplayChanged(int id){if(active&&panel!=null&&lower()==null)schedule();}
    @Override public void onDisplayAdded(int id){schedule();}
    @Override public void onDisplayRemoved(int id){schedule();}
    public static void clearSleepingWindow(){
        PanelBridge bridge=PanelBridge.pending;
        if(bridge!=null&&bridge.sleeping)bridge.run();
    }
    public static void onDisplayWake(){
        PanelBridge bridge=PanelBridge.pending;
        if(bridge!=null&&bridge.sleeping){
            bridge.timer.removeCallbacks(bridge);
            bridge.timer.postDelayed(bridge,1500);
        }
    }
    // Keep the secure surface during a display rebind, never the old editor or its views.
    private static final class PanelBridge implements ViewTreeObserver.OnPreDrawListener,Runnable {
        static PanelBridge pending;
        boolean sleeping;
        final Dialog dialog;
        final FrameLayout body;
        final Handler timer=new Handler(Looper.getMainLooper());
        PanelBridge(Dialog dialog,FrameLayout body){
            this.dialog=dialog;this.body=body;
        }
        static void sleep(Dialog dialog,FrameLayout body){
            if(pending!=null)pending.run();
            PanelBridge bridge=pending=new PanelBridge(dialog,body);
            bridge.sleeping=true;
            body.removeAllViews();
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            trace("empty sleep window");
        }
        static void park(Dialog dialog,FrameLayout body,boolean requested){
            if(pending!=null)pending.run();
            PanelBridge bridge=pending=new PanelBridge(dialog,body);
            body.getViewTreeObserver().addOnPreDrawListener(bridge);
            bridge.timer.postDelayed(bridge,requested?1500:500);
        }
        @Override public boolean onPreDraw(){return false;}
        void release(){
            pending=null;
            timer.removeCallbacks(this);
            body.getViewTreeObserver().removeOnPreDrawListener(this);
        }
        @Override public void run(){
            if(pending!=this)return;
            release();
            if(dialog.isShowing()){
                trace("Releasing unclaimed window");
                dialog.dismiss();
            }
        }
    }
    private void attachPanel(Dialog next,FrameLayout body){
        next.setOnDismissListener(dialog->{
            if(panel==next){
                trace("Window dismissed externally");
                if(manual.open())stopPanel();
                else {dismissPanel();below=false;schedule();}
            }
        });
        panel=next;remote=body;
        Rules.watchPanel(panelPolicyChanged);
        body.post(this::schedule);
    }
    private boolean useOverlay(){
        return Rules.needsOverlay()&&android.provider.Settings.canDrawOverlays(this);
    }
    private void openPanel(Display target){
        PanelBridge bridge=PanelBridge.pending;
        if(bridge!=null){
            trace("claim showing="+bridge.dialog.isShowing()+" attached="+bridge.body.isAttachedToWindow()+" overlay="+useOverlay());
            if(bridge.dialog.isShowing()&&bridge.body.isAttachedToWindow()
                    &&bridge.body.getDisplay().getDisplayId()==target.getDisplayId()){
                bridge.release();
                if(bridge.sleeping)bridge.dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
                attachPanel(bridge.dialog,bridge.body);
                bridge.body.post(panelPolicyChanged);
                return;
            }
            bridge.run();
        }
        if(useOverlay()&&showPanel(target,true))return;
        if(!showPanel(target,false))below=false;
    }
    private boolean showPanel(Display target,boolean overlay){
        try{
            // A launcher can replace another presentation whenever it resumes.
            int theme=android.R.style.Theme_Material_NoActionBar_Fullscreen;
            int type=WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
            Dialog next=overlay?new Dialog(getApplicationContext().createWindowContext(target,type,null),theme)
                               :new Presentation(getApplicationContext(),target,theme);
            Window window=next.getWindow();
            if(overlay)window.setType(type);
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            if(!BuildConfig.DUO_TEST_DISPLAY)window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setWindowAnimations(0);
            window.setDecorFitsSystemWindows(false);
            FrameLayout body=new FrameLayout(next.getContext());
            body.setBackgroundColor(Color.BLACK);
            next.setContentView(body);
            trace("new overlay="+overlay);
            next.show();
            window.setWindowAnimations(0);
            attachPanel(next,body);
            return true;
        }catch(WindowManager.InvalidDisplayException|WindowManager.BadTokenException|SecurityException unavailable){
            return false;
        }
    }

    private boolean fixedKeyboard(){
        try{return android.provider.Settings.System.getInt(getContentResolver(),"ime_fixed",0)==1;}
        catch(SecurityException unavailable){return false;}
    }
    private boolean onLowerPanel(Display origin,Display lower){
        if(lower==null)return false;
        if(origin.getDisplayId()==lower.getDisplayId())return true;
        // Some firmware reports the editor display even when the IME is pinned elsewhere.
        if(fixedKeyboard())try{
            if(android.provider.Settings.System.getInt(getContentResolver(),"ime_show_on_second",0)==1)return true;
        }catch(SecurityException ignored){}
        if(!dock.isAttachedToWindow()||origin.getDisplayId()!=Display.DEFAULT_DISPLAY)return false;
        Point size=new Point(),primary=new Point();
        lower.getRealSize(size);origin.getRealSize(primary);
        return PanelGeometry.lowerHost(dock.getWidth(),dock.getHeight(),size.x,size.y,primary.x,primary.y);
    }
    @Override protected void dump(java.io.FileDescriptor fd,java.io.PrintWriter out,String[] args){
        if(args!=null&&args.length==1&&"duo-transitions".equals(args[0])){
            for(String event:transitions)out.println(event);
            return;
        }
        if(args!=null&&args.length==1&&"duo-layout".equals(args[0])){
            out.println("hostType="+(panel==null?"ime":panel instanceof Presentation?"presentation":"overlay"));
            out.println("active="+active+" editor="+side+" expanded="+expanded+" presentation="+(panel!=null)+" mode="+(below?"bottom":"follow")+
                " host="+(dock==null?"none":dock.getWidth()+"x"+dock.getHeight())+
                " keys="+keyHeight+" frame="+(frame==null?"none":frame.getTop()+"+"+frame.getHeight()));
            out.println("trackpad="+(pad!=null)+" pending="+quickPad+" quick="+manual.open()+" visible="+(input!=null&&input.isShown())+" combined="+combined+" padHeight="+(pad==null?0:pad.getHeight()));
            if(active&&input!=null){
                View action=input.findViewById(R.id.duo_fullscreen);
                if(action!=null){
                    int[] pos=new int[2];action.getLocationOnScreen(pos);
                    out.println("actions="+PanelService.action(0)+","+PanelService.action(1)+" shown="+action.isShown()+" at="+(pos[0]+action.getWidth()/2)+","+(pos[1]+action.getHeight()/2));
                }
                View toggle=input.findViewById(R.id.duo_placement);
                ViewGroup pinned=input.findViewById(R.id.pinned_keys);
                if(toggle!=null&&pinned!=null){
                    int[] xy=new int[2];toggle.getLocationOnScreen(xy);
                    out.print("placement="+toggle.isShown()+" center="+(xy[0]+toggle.getWidth()/2)+","+(xy[1]+toggle.getHeight()/2)+" tools=");
                    for(int i=0;i<pinned.getChildCount();i++){
                        View tool=pinned.getChildAt(i);
                        if(tool.isShown())out.print(tool.getTag()+" ");
                    }
                    out.println();
                }
            }
            return;
        }
        super.dump(fd,out,args);
    }

    private int navigationSpace(int inset,boolean lower){
        if(!lower)return inset;
        Context host=remote!=null?remote.getContext():this;
        return Math.max(inset,Math.round(22*host.getResources().getDisplayMetrics().density));
    }
    private void arrange(boolean reload){
        if(!active||input==null)return;
        Display origin=getWindow().getWindow().getDecorView().getDisplay();
        if(origin==null)origin=getDisplay();
        Display lower=lower();
        if(manual.open()&&(lower==null||!manual.retain(lower.getDisplayId()))){stopPanel();return;}
        boolean pinned=onLowerPanel(origin,lower);
        boolean send=lower!=null&&PanelGeometry.separate(manual.open()||quickPad,pinned,side,
                Boolean.FALSE.equals(override),below,origin.getDisplayId()==Display.DEFAULT_DISPLAY);
        if(panel!=null&&(!send||panel.getContext().getDisplay().getDisplayId()!=lower.getDisplayId()))dismissPanel();
        if(send&&panel==null)openPanel(lower);
        if(manual.open()&&panel==null){Lower.manualClosed();stopPanel();return;}
        boolean split=(combined||manual.combined())&&(pinned||panel!=null);
        boolean full=split||panel!=null||(pinned&&(override!=null?override:side==1));
        mount(panel!=null?remote:dock);
        Display display=(pinned||panel!=null)?lower:origin;
        Point size=new Point();display.getRealSize(size);
        Window window=panel!=null?panel.getWindow():getWindow().getWindow();
        WindowInsets insets=window.getDecorView().getRootWindowInsets();
        int bottom=insets==null?0:insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
        // The native input host can exclude the navigation area.
        int height=size.y;
        if(panel==null&&full&&pinned&&PanelGeometry.matches(dock.getWidth(),dock.getHeight(),size.x,size.y))
            height=Math.min(height,dock.getHeight());
        int reserved=navigationSpace(bottom,display.getDisplayId()!=Display.DEFAULT_DISPLAY);
        int arrows=full&&!split?Math.min(92,Math.max(54,Math.round(height*.14f))):0;
        int strip=getResources().getDimensionPixelSize(R.dimen.config_suggestions_strip_height);
        int width=pinned||panel!=null?size.x:0;
        // Compact leaves the freed space to the app. Full uses it for taller keys.
        int available=full?height-reserved-arrows-strip:Math.round(height*.41f);
        int splitHeight=split?Math.round(available*.40f):0;
        int h=Math.max(210,available-splitHeight);
        boolean changed=expanded!=full||panelWidth!=width||keyHeight!=h;
        expanded=full;panelWidth=width;keyHeight=h;
        frame.setPadding(0,0,0,reserved);
        configureCursor(arrows);
        configurePlacement(lower,pinned);
        configurePad(pinned||panel!=null);
        if(manual.wantsPad()&&pad==null){
            ImageButton button=input.findViewById(manual.combined()?R.id.duo_combined:R.id.duo_trackpad);
            if(button!=null&&button.getVisibility()==View.VISIBLE)button.performClick();
        }
        if(pad!=null&&combined){
            if(pad.getLayoutParams().height!=splitHeight){
                pad.getLayoutParams().height=splitHeight;
                pad.requestLayout();
            }
        }else if(pad!=null){
            FrameLayout.LayoutParams bounds=(FrameLayout.LayoutParams)pad.getLayoutParams();
            if(bounds.height!=h+arrows||bounds.bottomMargin!=reserved){
                bounds.height=h+arrows;
                bounds.bottomMargin=reserved;
                pad.setLayoutParams(bounds);
            }
        }
        if(reload&&changed)KeyboardSwitcher.getInstance().reloadKeyboard();
        frame.requestLayout();dock.requestLayout();
        if(BuildConfig.DUO_TEST_DISPLAY)ui.postDelayed(()->{
            if(!active||input==null)return;
            StringBuilder out=new StringBuilder("dock="+dock.getHeight()+" input="+input.getHeight()+" key="+keyHeight+" frame="+frame.getTop()+","+frame.getHeight()+" pad="+frame.getPaddingBottom());
            for(int i=0;i<frame.getChildCount();i++){
                View child=frame.getChildAt(i);
                out.append(" ").append(child.getClass().getSimpleName()).append(":").append(child.getTop()).append("+").append(child.getHeight());
            }
            android.util.Log.i("DuoGeometry",out.toString());
        },350);
    }

    @Override public void onComputeInsets(Insets out){
        super.onComputeInsets(out);
        if(dock==null||frame==null)return;
        if(panel!=null){
            out.contentTopInsets=out.visibleTopInsets=dock.getHeight();
            out.touchableInsets=Insets.TOUCHABLE_INSETS_REGION;
            out.touchableRegion.setEmpty();
        }else if(frame.isShown()&&frame.getHeight()>0){
            int top=Math.max(0,frame.getTop());
            out.contentTopInsets=out.visibleTopInsets=top;
            out.touchableRegion.union(new android.graphics.Rect(0,top,dock.getWidth(),dock.getHeight()));
        }
    }
    // Keep the original InputConnection and composition alive while moving the view.
    private void configurePlacement(Display lower,boolean pinned){
        ImageButton key=input.findViewById(R.id.duo_placement);
        if(key==null)return;
        boolean fixed=fixedKeyboard();
        // A manual panel stays on the lower display and doesn't alter placement preferences.
        key.setVisibility(!combined&&!manual.combined()&&!manual.open()&&lower!=null&&(!fixed||pinned)?View.VISIBLE:View.GONE);
        if(key.getVisibility()!=View.VISIBLE)return;
        String resize=expanded?"Use compact keyboard":"Use full keyboard";
        key.setOnLongClickListener(null);
        key.setLongClickable(false);
        if(fixed){
            key.setImageResource(expanded?R.drawable.duo_compact:R.drawable.duo_expand);
            key.setContentDescription(resize);
            key.setStateDescription(expanded?"Full":"Compact");
            key.setTooltipText(resize);
            key.setOnClickListener(v->toggleSize());
            return;
        }
        if(pinned)key.setOnLongClickListener(v->{toggleSize();return true;});
        key.setImageResource(below?R.drawable.duo_bottom:R.drawable.duo_follow);
        key.setContentDescription(below?"Follow active field":"Pin keyboard to bottom screen");
        key.setStateDescription(below?"Bottom":"Follow");
        key.setTooltipText(pinned?null:(below?"Bottom · Tap to follow":"Follow · Tap to pin below"));
        if(pinned)key.setContentDescription(key.getContentDescription()+". Hold to "+(expanded?"shrink":"expand"));
        key.setOnClickListener(v->{
            if(!active||lower()==null)return;
            closePad();
            below=!below;
            override=null;
            arrange(true);
            EditorInfo field=getCurrentInputEditorInfo();
            org.duo.lower.Rules.setBelow(this,field==null?null:field.packageName,below);
        });
    }
    static void hideCompanionInput(){
        if(current!=null)current.requestHideSelf(0);
    }
    static void actionsChanged(){
        if(current!=null&&current.active&&current.input!=null)current.renderActions();
    }
    private void renderActions(){
        for(int slot=0;slot<2;slot++){
            ImageButton key=input.findViewById(slot==0?R.id.duo_fullscreen:R.id.duo_action_two);
            if(key==null)continue;
            int action=PanelService.action(slot);
            key.setVisibility(action==0?View.GONE:View.VISIBLE);
            if(action==0){key.setOnClickListener(null);continue;}
            int icon=R.drawable.duo_fullscreen;
            String label="Toggle fullscreen";
            switch(action){
                case PanelProtocol.PLAY_PAUSE:icon=R.drawable.duo_play_pause;label="Play or pause";break;
                case PanelProtocol.SEARCH:icon=R.drawable.duo_search;label="Search";break;
                case PanelProtocol.EXIT_FULLSCREEN:icon=R.drawable.duo_exit_fullscreen;label="Exit fullscreen";break;
            }
            key.setImageResource(icon);
            key.setContentDescription(label);key.setTooltipText(label);
            int index=slot;
            key.setOnClickListener(v->{if(active)PanelService.click(index,action);});
        }
    }
    private void updateBrightnessGap(){
        if(input==null||!active||input.getDisplay()==null||input.getDisplay().getDisplayId()==0){
            Lower.keyboardGap(0,0);
            return;
        }
        View middle=input.findViewById(pad!=null&&!combined?R.id.duo_pad_title:R.id.duo_edit_tools);
        int[] xy=new int[2];
        middle.getLocationOnScreen(xy);
        if(middle.isShown()&&xy[1]<=0&&middle.getWidth()>0)Lower.keyboardGap(xy[0],middle.getWidth());
        else Lower.keyboardGap(0,0);
    }
    private void configurePad(boolean onBottom){
        ImageButton toggle=input.findViewById(R.id.duo_trackpad);
        if(toggle==null)return;
        input.findViewById(R.id.duo_modes).setVisibility(onBottom?View.VISIBLE:View.GONE);
        ImageButton typing=input.findViewById(R.id.duo_typing);
        typing.setOnClickListener(v->{chooseMode("keys");closePad();schedule();});
        input.findViewById(R.id.duo_combined).setOnClickListener(v->showPad(true));
        ImageButton dismiss=input.findViewById(R.id.duo_dismiss);
        dismiss.setVisibility(onBottom&&manual.open()?View.VISIBLE:View.GONE);
        dismiss.setContentDescription("Close input panel");
        dismiss.setTooltipText("Close input panel");
        dismiss.setOnClickListener(v->requestHideSelf(0));
        Display target=onBottom?lower():null;
        PanelService.panel(target==null?-1:target.getDisplayId());
        renderActions();
        input.post(this::updateBrightnessGap);
        if(!onBottom){closePad();return;}
        updateModes(toggle);
        toggle.setOnClickListener(v->showPad(false));
    }
    private void showPad(boolean split){
        if(!active||lower()==null||(pad!=null&&combined==split))return;
        closePad();
        DuoPad next=DuoPad.connect(this,()->{chooseMode("keys");closePad();schedule();});
        if(next==null){
            chooseMode("keys");
            schedule();
            Toast.makeText(this,"Trackpad unavailable. Check DualKit.",Toast.LENGTH_SHORT).show();
            return;
        }
        cancelRepeat();
        pad=next;
        combined=split;
        chooseMode(split?"both":"pad");
        if(split){
            // Sibling views keep the original touch target through UP or CANCEL.
            next.useSurfaceOnly(input.findViewById(R.id.keyboard_view));
            frame.setMotionEventSplittingEnabled(true);
            frame.addView(next,new LinearLayout.LayoutParams(-1,0));
        }else{
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,keyHeight+(expanded?92:0),Gravity.BOTTOM);
            lp.bottomMargin=frame.getPaddingBottom();
            ((FrameLayout)input).addView(pad,lp);
        }
        updateModes(input.findViewById(R.id.duo_trackpad));
        schedule();
    }
    private void updateModes(ImageButton toggle){
        boolean pointing=pad!=null&&!combined;
        float density=getResources().getDisplayMetrics().density;
        input.findViewById(R.id.duo_window_actions).setMinimumWidth(
                pointing&&panelWidth>=600*density?Math.round(96*density):0);
        input.findViewById(R.id.duo_typing).setSelected(pad==null);
        input.findViewById(R.id.duo_combined).setSelected(combined);
        toggle.setSelected(pointing);
        input.findViewById(R.id.duo_edit_tools).setVisibility(pointing?View.GONE:View.VISIBLE);
        input.findViewById(R.id.duo_pad_title).setVisibility(pointing?View.VISIBLE:View.GONE);
    }
    private void closePad(){
        if(pad==null)return;
        DuoPad old=pad;pad=null;combined=false;
        old.disconnect();
        if(old.getParent() instanceof ViewGroup parent)parent.removeView(old);
        updateModes(input.findViewById(R.id.duo_trackpad));
    }
    private void toggleSize(){
        if(!active)return;
        override=!expanded;
        arrange(true);
    }
    private void configureCursor(int height){
        cancelRepeat();
        cursor.getLayoutParams().height=height;
        cursor.setVisibility(height>0?View.VISIBLE:View.GONE);
        if(height==0||cursor.getChildCount()!=0)return;
        button("Tab","Tab",1,KeyEvent.KEYCODE_TAB);
        button("Home","Home",1.15f,KeyEvent.KEYCODE_MOVE_HOME);
        button("←","Left",.92f,KeyEvent.KEYCODE_DPAD_LEFT);
        button("↑","Up",.92f,KeyEvent.KEYCODE_DPAD_UP);
        button("↓","Down",.92f,KeyEvent.KEYCODE_DPAD_DOWN);
        button("→","Right",.92f,KeyEvent.KEYCODE_DPAD_RIGHT);
        button("End","End",1,KeyEvent.KEYCODE_MOVE_END);
        button("Del","Delete forward",1,KeyEvent.KEYCODE_FORWARD_DEL);
    }
    private View held;
    private int heldCode;
    private final Runnable repeat=new Runnable(){
        public void run(){
            if(held==null||!held.isPressed()||!active){cancelRepeat();return;}
            sendDownUpKeyEvents(heldCode);ui.postDelayed(this,68);
        }
    };
    private void cancelRepeat(){ui.removeCallbacks(repeat);held=null;}
    private void button(String title,String desc,float weight,int code){
        TextView key=new TextView(this);
        key.setGravity(Gravity.CENTER);key.setSingleLine(true);
        key.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        key.setTextSize(0,title.length()==1?42:28);
        key.setText(title);key.setContentDescription(desc);key.setFocusable(false);
        key.setTextColor(0xffeeeeef);
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},shape(0xff4a607c));
        bg.addState(new int[0],shape(0xff27292d));
        key.setBackground(bg);
        key.setOnClickListener(v->{if(active)sendDownUpKeyEvents(code);});
        if(code!=KeyEvent.KEYCODE_TAB){
            key.setOnLongClickListener(v->{cancelRepeat();held=v;heldCode=code;repeat.run();return true;});
            key.setOnTouchListener((v,event)->{
                if(v==held&&(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL))cancelRepeat();
                return false;
            });
        }
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,weight);
        lp.setMargins(5,6,5,6);cursor.addView(key,lp);
    }
    private GradientDrawable shape(int color){
        GradientDrawable drawable=new GradientDrawable();
        drawable.setColor(color);drawable.setCornerRadius(18);return drawable;
    }
}
