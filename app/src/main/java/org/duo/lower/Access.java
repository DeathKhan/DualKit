package org.duo.lower;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.Display;
import android.widget.Toast;
import java.io.*;

import java.util.concurrent.Executors;
import rikka.shizuku.Shizuku;

/** Starts only the installed helper, with no user-provided shell commands. */
public final class Access extends BroadcastReceiver {
    static final java.util.concurrent.ExecutorService worker=Executors.newSingleThreadExecutor();
    static final SettingPolicy.StartGate starts=new SettingPolicy.StartGate();
    static final Handler ui=new Handler(Looper.getMainLooper());
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("placement",0);}
    static boolean active(){return Lower.running!=null&&Lower.running.tasks!=null&&Lower.running.tasks.isBinderAlive();}
    public static boolean canTune(Context c){
        SharedPreferences p=prefs(c);
        return Panels.retroid()&&active()&&p.getBoolean("enabled",true)
            &&"root".equals(p.getString("access",""))&&p.getBoolean("filter",false);
    }
    static void note(Context c,String s){ui.post(()->Toast.makeText(c,s,Toast.LENGTH_LONG).show());}
    public void onReceive(Context c,Intent intent){
        if(!prefs(c).getBoolean("enabled",true))return;
        PendingResult token=goAsync();
        ui.postDelayed(()->{try{resume(c);}finally{token.finish();}},1800);
    }
    static void resume(Context c){
        if(active()||!prefs(c).getBoolean("enabled",true)||!Settings.canDrawOverlays(c))return;
        String mode=prefs(c).getString("access","");
        if(mode.equals("root"))root(c,true);
        if(mode.equals("shell"))bind(c,false);
    }
    static void stop(Context c){
        Lower live=Lower.running;
        if(live!=null){Rules.rotation(live.tasks,0,0,0);if(live.display>0)Rules.rotation(live.tasks,live.display,0,0);}
        c.stopService(new Intent(c,Lower.class));
        release(connection);
        if(prefs(c).getString("access","").equals("root"))root(c,false);
    }
    static void root(Context context,boolean start){
        change(context,start?SettingPolicy.Change.START:SettingPolicy.Change.STOP);
    }
    static void change(Context context,SettingPolicy.Change change){
        boolean start=change!=SettingPolicy.Change.STOP;
        Context c=context.getApplicationContext();
        Display screen=Panels.lower(c);
        if(start&&!prefs(c).getBoolean("enabled",true)){note(c,"Enable dual-screen controls in Setup first.");return;}
        if(start&&(screen==null||!Settings.canDrawOverlays(c))){note(c,"Connect the second display and allow overlays first.");return;}
        if(!Build.SUPPORTED_ABIS[0].equals("arm64-v8a")||android.os.Process.myUid()>=100000){note(c,"Root helpers require the primary user on ARM64.");return;}
        String apk=c.getPackageCodePath();
        if(!apk.matches("/data/app/[A-Za-z0-9_./=+~-]+/base.apk"))return;
        boolean curves=start&&Panels.retroid()&&prefs(c).getBoolean("filter",false);
        boolean black=start&&Panels.retroid()&&prefs(c).getBoolean("black",false);
        if(!start)starts.cancel();
        Object ticket=change==SettingPolicy.Change.START?starts.begin():null;
        if(change==SettingPolicy.Change.START&&ticket==null)return;
        worker.execute(()->{
            try{
                String code="set -e\n[ \"$(id -u)\" = 0 ]\nexport PATH=/system/bin:/product/bin:/vendor/bin\numask 077\nmkdir -p /data/adb/dualkit\ncd /data/adb/dualkit\n";
                if(change.bridge())code+="for p in $(pidof dualkit.tasks); do [ $(stat -c %u /proc/$p) != 2000 ] || kill $p || true; done\n";
                if(change.filter())code+="touch disable\nif [ -f filter.pid ]; then p=$(cat filter.pid); if [ \"$(readlink /proc/$p/exe)\" = /data/adb/dualkit/filter ]; then kill $p || true; fi; rm -f filter.pid; fi\n";
                if(start){
                    code+="apk='"+apk+"'\n[ \"$(pm path org.dualkit.app | head -1)\" = package:$apk ]\n";
                    if(change.bridge())code+="unzip -p \"$apk\" assets/kit/launch > launch.new\nchmod 700 launch.new\nmv launch.new launch\n"+
                        "nohup ./launch \"$apk\" "+android.os.Process.myUid()+" "+screen.getDisplayId()+" </dev/null >bridge.log 2>&1 &\n";
                    if(change.filter()&&curves)code+="echo id=dualkit > module.prop\nunzip -p \"$apk\" assets/kit/filter > filter.new\nchmod 700 filter.new\nmv filter.new filter\nrm -f disable\nnohup ./filter </dev/null >filter.log 2>&1 &\necho $! >filter.pid\n";
                }
                if(change.theme()&&Panels.retroid())code+="current=$(cmd overlay list --user 0 android || true)\n";
                if(change.theme()&&Panels.retroid())for(String key:new String[]{"background_dark","surface_dark","surface_dim_dark","surface_container_lowest_dark","surface_container_low_dark","surface_container_dark","surface_container_high_dark","surface_container_highest_dark","surface_bright_dark"}){
                    String name="DualKit_"+key;
                    if(black)code+="echo \"$current\" | grep -Fxq '[x] com.android.shell:"+name+"' || { cmd overlay fabricate --target android --name "+name+" android:color/system_"+key+" 0x1c "+(key.equals("surface_bright_dark")?"0xff151515":"0xff000000")+" && cmd overlay enable --user 0 com.android.shell:"+name+" || true; }\n";
                    else code+="echo \"$current\" | grep -Fxq '[x] com.android.shell:"+name+"' && cmd overlay disable --user 0 com.android.shell:"+name+" 2>/dev/null || true\n";
                }
                java.lang.Process p=new ProcessBuilder("su","-c",code).redirectErrorStream(true).start();
                try(InputStream out=p.getInputStream()){while(out.read()!=-1){}}
                if(p.waitFor()!=0)throw new IOException();
                if(change==SettingPolicy.Change.START){
                    ui.post(()->release(connection));
                    prefs(c).edit().putString("access","root").apply();
                    ui.postDelayed(()->{if(starts.finish(ticket)&&!active())note(c,"The task service did not connect. Check Magisk and display permissions.");},2500);
                }
            }catch(Exception denied){starts.finish(ticket);note(c,"Check Magisk → Superuser → DualKit and try again.");}
        });
    }
    static Shizuku.UserServiceArgs args;
    static ServiceConnection connection;
    static void release(ServiceConnection old){
        if(old==null||connection!=old)return;
        connection=null;
        try{Shizuku.unbindUserService(args,old,true);}catch(Exception ignored){}
    }
    static void bind(Context context){bind(context,true);}
    static void bind(Context context,boolean interactive){
        Context c=context.getApplicationContext();
        Display screen=Panels.lower(c);
        try{
            boolean alive=Shizuku.pingBinder();
            ShellPolicy.Step step=ShellPolicy.next(prefs(c).getBoolean("enabled",true),screen!=null,
                Settings.canDrawOverlays(c),alive,alive&&Shizuku.checkSelfPermission()==0,
                connection!=null,interactive);
            if(!interactive&&step!=ShellPolicy.Step.CONNECT)return;
            switch(step){
                case PAUSED:note(c,"Resume dual-screen controls first.");return;
                case DISPLAY:note(c,"Connect the second display first.");return;
                case OVERLAY:note(c,"Allow DualKit to display over other apps first.");return;
                case WAIT:note(c,"Open Shizuku and start its service first.");return;
                case REQUEST:Shizuku.requestPermission(43);return;
                case CONNECT:break;
                default:return;
            }
        }catch(RuntimeException unavailable){if(interactive)note(c,"Restart Shizuku and try again.");return;}
        args=new Shizuku.UserServiceArgs(new ComponentName(c,ShellService.class)).daemon(false)
            .version(helium314.keyboard.latin.BuildConfig.VERSION_CODE).processNameSuffix("tasks");
        ServiceConnection attempt=new ServiceConnection(){
            public void onServiceDisconnected(ComponentName n){if(connection==this)connection=null;}
            public void onBindingDied(ComponentName n){release(this);}
            public void onNullBinding(ComponentName n){release(this);}
            public void onServiceConnected(ComponentName n,IBinder binder){
                Display current=Panels.lower(c);
                if(!ShellPolicy.accept(connection==this,prefs(c).getBoolean("enabled",true),
                        screen.getDisplayId(),current==null?-1:current.getDisplayId(),binder!=null&&binder.isBinderAlive())){
                    release(this);return;
                }
                Parcel in=Parcel.obtain(),out=Parcel.obtain();
                try{
                    in.writeInt(screen.getDisplayId());
                    if(!binder.transact(1,in,out,0))throw new IOException();
                    IBinder tasks=out.readStrongBinder();
                    if(tasks==null||!tasks.isBinderAlive())throw new IOException();
                    Bundle data=new Bundle();data.putBinder("tasks",tasks);
                    if(c.startForegroundService(new Intent(c,Lower.class).putExtras(data))==null)throw new IOException();
                    prefs(c).edit().putString("access","shell").apply();
                }catch(Exception e){release(this);note(c,"This device declined task access. Check Shizuku and try again.");}
                finally{in.recycle();out.recycle();}
            }
        };
        connection=attempt;
        try{
            Shizuku.bindUserService(args,attempt);
            ui.postDelayed(()->{
                if(connection==attempt&&!active()){
                    release(attempt);
                    note(c,"Shizuku did not connect. Check its service and retry.");
                }
            },8000);
        }catch(Exception denied){release(attempt);note(c,"Unable to bind Shizuku.");}
    }
}
