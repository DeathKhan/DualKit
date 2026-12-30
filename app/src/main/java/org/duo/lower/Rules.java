package org.duo.lower;

import android.content.*;
import android.os.*;
import android.view.*;
import java.util.*;

public final class Rules {
    private static boolean competing,launcher,blocked;
    private static long transitionUntil;
    static void enteringHome(){
        // A launcher may publish a second window before the first task snapshot.
        transitionUntil=SystemClock.uptimeMillis()+450;
        launcher=true;
        if(!blocked)setPriority(true);
    }
    private static void setPriority(boolean value){
        if(competing==value)return;
        competing=value;
        if(panelChanged!=null)panelChanged.run();
    }
    private static Runnable panelChanged;
    private static volatile int revision;
    public static boolean needsOverlay(){return competing;}
    public static void watchPanel(Runnable callback){
        if(panelChanged==callback)return;
        panelChanged=callback;
        reviewPanel();
    }
    public static void unwatchPanel(Runnable callback){
        if(panelChanged==callback){panelChanged=null;revision++;}
    }
    private static void reviewPanel(){
        Lower owner=Lower.running;
        if(panelChanged==null||owner==null||owner.display<=0||owner.tasks==null)return;
        int request=++revision,screen=owner.display;
        IBinder bridge=owner.tasks;
        owner.worker.execute(()->{
            if(request!=revision)return;
            Parcel in=Parcel.obtain(),out=Parcel.obtain();
            int next;
            try{
                in.writeInt(screen);
                if(!bridge.transact(IBinder.FIRST_CALL_TRANSACTION+9,in,out,0))return;
                next=out.readInt();
            }catch(RemoteException unavailable){return;}
            finally{in.recycle();out.recycle();}
            owner.ui.post(()->{
                if(request!=revision||Lower.running!=owner||screen!=owner.display||panelChanged==null)return;
                blocked=next<0;
                setPriority(!blocked&&(next>0||launcher));
            });
        });
    }
    private static String focused="",panelOwner="";
    private static final Map<Integer,String> seen=new HashMap<>();
    static String key(String name,String pkg){return "rule."+name+"."+pkg;}
    static int value(Context c,String name,String pkg){return Access.prefs(c).getInt(key(name,pkg),0);}
    public static boolean below(Context c,String pkg){
        int pick=value(c,"keys",pkg);
        return SettingPolicy.resolve(pick,c.getSharedPreferences("layout",0).getBoolean("below",true));
    }
    public static void setBelow(Context c,String pkg,boolean below){
        if(pkg!=null&&value(c,"keys",pkg)!=0){
            Access.prefs(c).edit().putInt(key("keys",pkg),SettingPolicy.choice(below)).apply();
        }else c.getSharedPreferences("layout",0).edit().putBoolean("below",below).apply();
    }
    static boolean linked(Context c){
        int pick=value(c,"light",focused);
        return SettingPolicy.resolve(pick,Access.prefs(c).getBoolean("lightLinked",true));
    }
    static void link(Context c,boolean enabled){
        SharedPreferences.Editor e=Access.prefs(c).edit();
        if(value(c,"light",focused)!=0)e.putInt(key("light",focused),enabled?1:2);
        else e.putBoolean("lightLinked",enabled);
        e.apply();
    }
    static void forgetOwner(){
        panelOwner="";
        org.duo.keyboard.PanelService.top(-1);
        org.duo.keyboard.PanelService.otherApp(-1);
    }
    static void changed(Lower svc,Bundle b){
        if(svc.tasks==null||svc.display<=0)return;
        String owner=b.getString("panelOwner","");
        if(!owner.equals(panelOwner)){
            panelOwner=owner;
            int uid=-1;
            if(!owner.isEmpty())try{uid=svc.getPackageManager().getPackageUid(owner,0);}
            catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
            org.duo.keyboard.PanelService.top(uid);
        }
        String below=b.getString("secondaryOwner"+svc.display,"");
        org.duo.keyboard.PanelService.otherApp(!below.isEmpty()&&!below.equals(owner)?svc.display:-1);
        launcher=b.getBoolean("launcher")||SystemClock.uptimeMillis()<transitionUntil;
        if(launcher&&!blocked)setPriority(true);
        reviewPanel();
        String next=b.getString("focus","");
        if(!focused.equals(next)||svc.upperLight!=null&&svc.upperLight.linked!=linked(svc)||svc.lowerLight!=null&&svc.lowerLight.linked!=linked(svc)){
            focused=next;
            for(EdgeBrightness bar:new EdgeBrightness[]{svc.upperLight,svc.lowerLight})if(bar!=null)bar.setLinked(linked(svc));
        }
        int[] ids=b.getIntArray("live");
        if(ids!=null)seen.keySet().removeIf(id->Arrays.stream(ids).noneMatch(n->n==id));
        for(int screen:new int[]{0,svc.display}){
            String pkg=b.getString("p"+screen,"");
            int id=b.getInt("t"+screen,-1);
            int mode=value(svc,"rotation",pkg);
            if(mode==0)mode=Access.prefs(svc).getInt("rotate"+(screen==0?0:1),0);
            Display display=svc.screens.getDisplay(screen);
            if(display==null)continue;
            android.graphics.Point size=new android.graphics.Point();display.getRealSize(size);
            int landscape=((size.x>=size.y)==(display.getRotation()%2==0))?0:1;
            final int chosen=mode;
            svc.worker.execute(()->rotation(svc.tasks,screen,chosen,landscape));
            if(id<0||pkg.isEmpty()||svc.busy||svc.sheet!=null||pkg.equals(seen.put(id,pkg)))continue;
            int dest=value(svc,"screen",pkg);
            if(dest==0||(dest==1)==(screen==0))continue;
            int panel=svc.display;
            svc.worker.execute(()->{
                try{
                    for(Lower.Entry row:svc.snapshot(panel)){
                        if(row.id!=id||row.both||!pkg.equals(row.component.getPackageName()))continue;
                        svc.request(panel,screen==0?4:3,id,row.component.flattenToString());break;
                    }
                }catch(Exception ignored){android.util.Log.w("DualKit","Application declined display preference");}
            });
        }
    }
    static void rotation(IBinder bridge,int screen,int mode,int landscape){
        if(bridge==null)return;
        Parcel q=Parcel.obtain(),r=Parcel.obtain();
        try{q.writeInt(screen);q.writeInt(mode);q.writeInt(landscape);bridge.transact(IBinder.FIRST_CALL_TRANSACTION+8,q,r,0);}
        catch(RemoteException ignored){}finally{q.recycle();r.recycle();}
    }
}
