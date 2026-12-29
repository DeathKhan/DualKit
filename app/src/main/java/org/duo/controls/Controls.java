package org.duo.controls;
import android.app.*;
import android.os.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.Arrays;
import static android.view.ViewGroup.LayoutParams.*;

public class Controls extends Activity {
    static final int ACCENT=0xffa9d9ff,MUTED=0xffb7bdc4,WHITE=0xffffffff,INK=0xff101716;
    static final String[] names={"Left stick","Right stick","L2","R2"};
    final Handler handler=new Handler(Looper.getMainLooper());
    final TextView[] tabs=new TextView[4],shapes=new TextView[3];
    final float[] output=new float[4];
    final int[] peaks=new int[4];
    int tab;
    final Profile.Channel original=new Profile.Channel();
    Profile profile;
    boolean preview;
    Graph graph;
    LinearLayout right,body,measurePane;
    TextView outputLabel,readout,help,state,roll,save,calibrate;
    Switch master;
    Slider dead,full,strength;
    boolean measuring,visible,hat;
    long start,until;
    int dp(float x){return Math.round(getResources().getDisplayMetrics().density*x);}
    Profile.Channel current(){return profile.channels[tab];}
    LinearLayout box(boolean vertical){
        LinearLayout v=new LinearLayout(this);v.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    void add(LinearLayout parent,View view,int w,int h,float weight){
        parent.addView(view,new LinearLayout.LayoutParams(w>0?dp(w):w,h>0?dp(h):h,weight));
    }
    TextView text(String s,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);
        v.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        v.setGravity(Gravity.CENTER_VERTICAL);v.setIncludeFontPadding(false);return v;
    }
    GradientDrawable bg(int color,int stroke,int rad){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(rad));
        if(stroke!=0)d.setStroke(dp(1.5f),stroke);return d;
    }
    void style(TextView v,boolean chosen,boolean underline){
        StateListDrawable d=new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_pressed},bg(0xff395774,0,9));
        d.addState(new int[]{android.R.attr.state_focused},bg(0xff203447,ACCENT,9));
        if(underline&&chosen){
            LayerDrawable l=new LayerDrawable(new Drawable[]{bg(ACCENT,0,2)});
            l.setLayerHeight(0,dp(2));l.setLayerGravity(0,Gravity.BOTTOM|Gravity.FILL_HORIZONTAL);
            d.addState(new int[]{},l);
        }else d.addState(new int[]{},bg(underline?0:chosen?0xff1a354c:0xff151a1b,0,8));
        v.setBackground(d);v.setTextColor(chosen?ACCENT:underline?MUTED:WHITE);
    }
    TextView button(String s,Runnable click){
        TextView v=text(s,14,WHITE,true);v.setGravity(Gravity.CENTER);v.setFocusable(true);
        v.setOnClickListener(b->click.run());style(v,false,false);return v;
    }
    void gap(LinearLayout parent,int w,int h){add(parent,new Space(this),w,h,0);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        profile=new Profile(getDataDir());
        preview=!org.duo.lower.Access.canTune(this);
        tab=getPreferences(0).getInt("tab",0);
        LinearLayout root=box(true);root.setBackgroundColor(Color.BLACK);
        root.setPadding(dp(21),dp(5),dp(21),dp(14));
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v,in)->{
            Insets i=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(i.left+dp(21),i.top+dp(5),i.right+dp(21),i.bottom+dp(12));return in;
        });
        LinearLayout head=box(false);add(root,head,MATCH_PARENT,46,0);
        ImageView icon=new ImageView(this);icon.setImageResource(helium314.keyboard.latin.R.drawable.back);
        icon.setContentDescription("Back");icon.setFocusable(true);
        icon.setOnClickListener(v->{if(measuring)finishMeasurement(false);else finish();});
        icon.setPadding(dp(10),dp(10),dp(10),dp(10));add(head,icon,46,46,0);gap(head,4,0);
        add(head,text("Sticks and triggers",20,WHITE,true),0,MATCH_PARENT,1);
        master=new Switch(this);master.setVisibility(preview?View.GONE:View.VISIBLE);master.setText("Use tuning");master.setTextColor(WHITE);
        master.setTextSize(14);master.setSwitchPadding(dp(10));master.setChecked(profile.enabled);
        master.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{ACCENT,MUTED}));
        master.setTrackTintList(ColorStateList.valueOf(0xff385773));add(head,master,WRAP_CONTENT,MATCH_PARENT,0);
        master.setOnCheckedChangeListener((v,on)->{profile.enabled=on;refresh();send();});
        LinearLayout bar=box(false);add(root,bar,MATCH_PARENT,40,0);
        for(int i=0;i<4;i++){int index=i;tabs[i]=button(names[i],()->select(index));add(bar,tabs[i],0,MATCH_PARENT,1);}
        gap(root,0,12);
        body=box(false);add(root,body,MATCH_PARENT,0,1);
        LinearLayout left=box(true);add(body,left,0,MATCH_PARENT,.42f);
        LinearLayout row=box(false);add(left,row,MATCH_PARENT,32,0);
        outputLabel=text("Game output",14,MUTED,true);add(row,outputLabel,0,MATCH_PARENT,1);
        readout=text("0%",22,ACCENT,true);add(row,readout,WRAP_CONTENT,MATCH_PARENT,0);
        graph=new Graph(this);add(left,graph,MATCH_PARENT,0,1);
        help=text("",13,MUTED,false);add(left,help,MATCH_PARENT,50,0);
        gap(body,23,0);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);add(body,scroll,0,MATCH_PARENT,.58f);
        LinearLayout content=box(true);scroll.addView(content);
        right=box(true);add(content,right,MATCH_PARENT,WRAP_CONTENT,0);
        LinearLayout types=box(false);add(right,types,MATCH_PARENT,38,0);
        for(int i=0;i<3;i++){
            int index=i;
            shapes[i]=button(new String[]{"Linear","Soft","Wide"}[i],()->{
                Profile.Channel c=current();
                if(index!=(c.curve==100?0:c.curve<100?1:2)){c.curve=new int[]{100,75,150}[index];changed();}
            });
            if(i>0)gap(types,6,0);add(types,shapes[i],0,MATCH_PARENT,1);
        }
        gap(right,0,6);strength=new Slider("Strength",0);dead=new Slider("Dead zone",1);full=new Slider("Full speed at",2);
        LinearLayout actions=box(false);add(right,actions,MATCH_PARENT,38,0);
        calibrate=button("Calibrate",this::calibrate);add(actions,calibrate,0,MATCH_PARENT,1);
        View sep=new Space(this);add(actions,sep,7,0,0);
        add(actions,button("Reset",()->{profile.channels[tab]=new Profile.Channel();changed();}),0,MATCH_PARENT,1);
        measurePane=box(true);add(content,measurePane,MATCH_PARENT,WRAP_CONTENT,0);
        add(measurePane,text("Calibrate travel",18,WHITE,true),MATCH_PARENT,34,0);
        add(measurePane,text("Roll the stick around the edge twice, then let it return to center.",14,MUTED,false),MATCH_PARENT,56,0);
        roll=text("",16,WHITE,true);add(measurePane,roll,MATCH_PARENT,78,0);
        LinearLayout done=box(false);add(measurePane,done,MATCH_PARENT,42,0);
        add(done,button("Cancel",()->finishMeasurement(false)),0,MATCH_PARENT,1);gap(done,7,0);
        save=button("Save range",()->finishMeasurement(true));style(save,true,false);add(done,save,0,MATCH_PARENT,1);
        state=text("",12,MUTED,false);add(root,state,MATCH_PARENT,26,0);
        refresh();
    }
    class Slider{
        LinearLayout group=box(true);TextView label,amount;SeekBar seek;int key;
        Slider(String title,int key){
            this.key=key;add(right,group,MATCH_PARENT,56,0);
            LinearLayout top=box(false);add(group,top,MATCH_PARENT,20,0);
            label=text(title,14,WHITE,true);add(top,label,0,MATCH_PARENT,1);
            amount=text("",14,ACCENT,true);add(top,amount,WRAP_CONTENT,MATCH_PARENT,0);
            seek=new SeekBar(Controls.this);seek.setThumbTintList(ColorStateList.valueOf(ACCENT));
            seek.setProgressTintList(ColorStateList.valueOf(ACCENT));seek.setPadding(dp(10),0,dp(10),0);
            add(group,seek,MATCH_PARENT,35,0);
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){send();}
                public void onProgressChanged(SeekBar b,int v,boolean user){
                    if(!user)return;
                    Profile.Channel c=current();
                    if(key==0)c.curve=c.curve<100?100-v:100+v;
                    if(key==1)c.dead=v;
                    if(key==2)c.full=v;
                    changed();
                }
            });
        }
        void show(String name,int lo,int hi,int v,int scale){
            label.setText(name);amount.setText((v*scale)+"%");
            seek.setContentDescription(name);seek.setMin(lo);seek.setMax(hi);seek.setKeyProgressIncrement(1);seek.setProgress(v);
            seek.setStateDescription(amount.getText());
        }
    }
    void select(int i){
        if(measuring)return;tab=(i+4)%4;
        getPreferences(0).edit().putInt("tab",tab).apply();refresh();
    }
    void refresh(){
        Profile.Channel c=current();boolean stick=tab<2;
        for(int i=0;i<4;i++){style(tabs[i],i==tab,true);tabs[i].setEnabled(!measuring);}
        int shape=c.curve==100?0:c.curve<100?1:2;
        for(int i=0;i<3;i++)style(shapes[i],i==shape,false);
        strength.group.setVisibility(shape==0?View.GONE:View.VISIBLE);
        outputLabel.setText(measuring?"Raw travel":preview?"Input":"Game output");
        if(shape!=0)strength.show("Strength",1,shape==1?50:100,Math.abs(c.curve-100),shape==1?2:1);
        dead.show("Dead zone",0,Math.min(40,c.full-1),c.dead,1);
        full.show(stick?"Full speed at":"Full press at",stick?50:c.dead+1,100,c.full,1);
        calibrate.setVisibility(stick&&!preview?View.VISIBLE:View.GONE);calibrate.setText(c.measured()?"Recalibrate":"Calibrate");
        right.setVisibility(measuring?View.GONE:View.VISIBLE);master.setEnabled(!measuring);
        measurePane.setVisibility(measuring?View.VISIBLE:View.GONE);
        help.setText(measuring?"Measuring the original stick range.":!preview&&!profile.enabled?"Tuning is off. Turn it on to test this curve.":shape==0?"Even response from the dead zone to full output.":shape==1?"Finer control near the start of travel.":"More room to hold a steady medium speed.");
        updateOutput();
    }
    void updateOutput(){
        graph.value=output[tab];graph.invalidate();
        String s=Math.round(output[tab]*100)+"%";if(!s.contentEquals(readout.getText()))readout.setText(s);
    }
    void changed(){refresh();handler.removeCallbacks(commit);handler.postDelayed(commit,90);}
    final Runnable commit=this::send;
    final Runnable poll=new Runnable(){public void run(){
        if(!visible)return;
        String s=profile.status();
        if(measuring&&SystemClock.elapsedRealtime()>=until){finishMeasurement(false);return;}
        boolean error=s.isEmpty()&&SystemClock.elapsedRealtime()-start>1800;
        String msg=error?"Tuning service unavailable. Enable the controller filter in DualKit.":
            s.equals("waiting")?"Release the sticks, triggers and buttons to apply.":
            s.isEmpty()?"Applying…":measuring?"Move in all four directions. Each must reach at least 60%.":
            !profile.enabled?"Original controller in use. Your tuning is saved.":
            s.equals("active")?"Applied to games   ·   L1 / R1   Change control":"Original response   ·   L1 / R1   Change control";
        state.setTextColor(error?0xffffb88e:MUTED);state.setText(msg);
        handler.postDelayed(this,s.isEmpty()?250:900);
    }};
    void send(){
        handler.removeCallbacks(commit);handler.removeCallbacks(poll);
        if(preview){
            state.setText("Preview only. Changes here aren’t saved or applied to games.");
            state.setTextColor(MUTED);return;
        }
        try{profile.send();start=SystemClock.elapsedRealtime();if(visible)handler.postDelayed(poll,130);}
        catch(IOException e){state.setText("Couldn’t save tuning. Check device storage.");}
    }
    void calibrate(){
        if(preview)return;
        Arrays.fill(peaks,0);until=SystemClock.elapsedRealtime()+60000;
        try{profile.measure(tab,until);}catch(IOException e){state.setText("Couldn’t start calibration.");return;}
        measuring=true;showPeaks();refresh();send();
    }
    void showPeaks(){
        boolean ready=true;for(int n:peaks)if(n<6000)ready=false;
        save.setEnabled(ready&&output[tab]<.12f);save.setAlpha(save.isEnabled()?1:.42f);
        roll.setText("Left   "+Math.round(peaks[0]/100f)+"%       Right   "+Math.round(peaks[1]/100f)+"%\n\nUp     "+Math.round(peaks[2]/100f)+"%       Down   "+Math.round(peaks[3]/100f)+"%");
    }
    void finishMeasurement(boolean use){
        if(use&&!save.isEnabled())return;
        if(use)current().range=peaks.clone();
        try{profile.measure(-1,0);}catch(IOException ignored){}
        measuring=false;refresh();send();
    }
    @Override public void onResume(){
        super.onResume();visible=true;
        if(preview){send();return;}
        try{profile.measure(-1,0);}catch(IOException ignored){}
        send();
    }
    @Override public void onPause(){
        visible=false;handler.removeCallbacks(poll);
        if(measuring)finishMeasurement(false);else if(handler.hasCallbacks(commit))send();
        Arrays.fill(output,0);updateOutput();super.onPause();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int k=e.getKeyCode();
        if(k==KeyEvent.KEYCODE_BUTTON_L1||k==KeyEvent.KEYCODE_BUTTON_R1){
            if(e.getAction()==0&&e.getRepeatCount()==0)select(tab+(k==KeyEvent.KEYCODE_BUTTON_L1?-1:1));return true;
        }
        if(measuring&&(k==KeyEvent.KEYCODE_BACK||k==KeyEvent.KEYCODE_BUTTON_B)){
            if(e.getAction()==1)finishMeasurement(false);return true;
        }
        if(k==KeyEvent.KEYCODE_BUTTON_A&&getCurrentFocus()!=null&&getCurrentFocus().isClickable()){
            if(e.getAction()==1&&!e.isCanceled())getCurrentFocus().performClick();return true;
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e){
        InputDevice d=e.getDevice();
        if(!e.isFromSource(InputDevice.SOURCE_JOYSTICK)||d==null||(!preview&&(d.getVendorId()!=0x2022||d.getProductId()!=0x3001)))return super.dispatchGenericMotionEvent(e);
        for(int j=0;j<=e.getHistorySize();j++){
            int pos=j==e.getHistorySize()?-1:j;
            for(int i=0;i<2;i++){
                float x=axis(e,i==0?0:11,pos),y=axis(e,i==0?1:14,pos);
                output[i]=(float)Math.min(1,Math.hypot(x,y));
                if(measuring&&i==tab&&SystemClock.elapsedRealtime()>until-59700){
                    int[] m={Math.round(-x*10000),Math.round(x*10000),Math.round(-y*10000),Math.round(y*10000)};
                    for(int k=0;k<4;k++)peaks[k]=Math.max(peaks[k],Math.min(10000,m[k]));
                }
            }
            output[2]=axis(e,23,pos);output[3]=axis(e,22,pos);
        }
        if(measuring)showPeaks();updateOutput();
        // Consume stick motion here so Android cannot turn a calibration
        // sweep into navigation or slider edits. Hats retain normal D-pad repeats.
        boolean hadHat=hat;
        hat=e.getAxisValue(MotionEvent.AXIS_HAT_X)!=0||e.getAxisValue(MotionEvent.AXIS_HAT_Y)!=0;
        return (!hat&&!hadHat)||super.dispatchGenericMotionEvent(e);
    }
    float axis(MotionEvent e,int a,int pos){return pos<0?e.getAxisValue(a):e.getHistoricalAxisValue(a,pos);}
    @Override public void dump(String prefix,FileDescriptor fd,PrintWriter w,String[] args){
        w.println("Controls tab="+tab+" output="+Arrays.toString(output)+" status="+profile.status()+" measuring="+measuring);
    }
}
