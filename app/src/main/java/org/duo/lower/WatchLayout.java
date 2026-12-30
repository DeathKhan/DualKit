package org.duo.lower;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import java.util.List;
import android.os.Looper;
import android.util.Log;

/** Task-local tablet resources. No changes to display density, window bounds or rotation. */
final class WatchLayout {
    private static final String YOUTUBE="com.google.android.youtube";
    private static final int LEGACY_WIDTH=600;
    private final Tasks owner;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable scan=this::refresh;
    // Recheck after the outgoing task finishes its exit animation.
    private final Runnable settled=this::reportSettled;
    void wake(){
        ui.removeCallbacks(settled);
        ui.post(()->{
            try{
                List<?> tasks=owner.runningTasks();
                report(tasks);
                updateEdge(tasks);
            }catch(Exception ignored){}
        });
        ui.postDelayed(settled,600);
    }
    private void reportSettled(){
        try{report(owner.runningTasks());}catch(Exception ignored){}
    }
    private Object listener;
    private boolean enabled,restoreSize;
    private Messenger edge;
    private Boolean sessionOnTop;
    private int lastTask=-1;
    private long lastAt;

    WatchLayout(Tasks owner){this.owner=owner;}
    void configure(boolean value,Messenger updates){
        ui.post(()->{
            try{
                enabled=value;
                restoreSize=!enabled;
                edge=updates;
                sessionOnTop=null;
                if(listener==null){
                    Object callback=new Changes();
                    owner.taskApi.getMethod("registerTaskStackListener",Class.forName("android.app.ITaskStackListener"))
                        .invoke(owner.tasks,callback);
                    listener=callback;
                }
                ui.removeCallbacks(scan);
                lastTask=-1;
                refresh();
            }catch(ReflectiveOperationException|RuntimeException|LinkageError e){
                Log.w("DuoLayout","Task listener unavailable",e);
            }
        });
    }

    private void changed(){
        // Consolidate overlapping lifecycle events without polling while watching a video.
        if(!ui.hasCallbacks(scan))ui.postDelayed(scan,75);
        ui.removeCallbacks(settled);
        ui.postDelayed(settled,600);
    }
    private void enteringHome(ComponentName name){
        if(!owner.home(name))return;
        ui.post(()->{
            try{if(edge!=null)edge.send(Message.obtain(null,3));}
            catch(RemoteException ignored){}
        });
    }
    private final class Changes extends android.app.TaskStackListener {
        public void onTaskCreated(int taskId,ComponentName name){
            enteringHome(name);
            // YouTube chooses its watch-page content while creating the activity.
            if(youtube(name))ui.post(()->{
                if(enabled)try{applySizes(owner.runningTasks(),taskId);}
                catch(Exception|LinkageError e){Log.w("DuoLayout","Could not size new watch task",e);}
            });
            changed();
        }
        public void onTaskRemoved(int taskId){changed();}
        public void onTaskFocusChanged(int taskId,boolean focused){changed();}
        public void onTaskMovedToFront(ActivityManager.RunningTaskInfo task){
            try{if(Tasks.number(task,"displayId")==0)enteringHome(task.topActivity);}
            catch(ReflectiveOperationException ignored){}
            changed();
        }
        public void onTaskDisplayChanged(int taskId,int displayId){changed();}
        public void onActivityUnpinned(){changed();}
        public void onActivityPinned(String name,int user,int task,int stack){changed();}
        public void onTaskStackChanged(){changed();}
    }
    private static boolean youtube(ComponentName name){return name!=null&&YOUTUBE.equals(name.getPackageName());}

    private void updateEdge(List<?> tasks)throws ReflectiveOperationException,RemoteException{
        boolean session=false;
        for(Object t:tasks){
            if(Tasks.number(t,"displayId")!=0||Tasks.number(t,"userId")!=0||
               !t.getClass().getField("isVisible").getBoolean(t))continue;
            // A pinned video is listed above the app that owns the full screen.
            if((int)t.getClass().getMethod("getWindowingMode").invoke(t)==2)continue;
            ComponentName top=(ComponentName)t.getClass().getField("topActivity").get(t);
            session=top!=null&&top.getClassName().endsWith(".SessionActivity");
            break;
        }
        if(sessionOnTop!=null&&sessionOnTop==session)return;
        edge.send(Message.obtain(null,1,session?1:0,0));
        sessionOnTop=session;
    }

    private void report(List<?> tasks)throws Exception{
        if(edge==null)return;
        android.os.Bundle b=new android.os.Bundle();
        int[] ids=new int[tasks.size()];int i=0;
        for(Object t:tasks){
            if(Tasks.number(t,"userId")!=0)continue;
            int id=Tasks.number(t,"taskId"),screen=Tasks.number(t,"displayId");
            ids[i++]=id;
            if(!t.getClass().getField("isVisible").getBoolean(t))continue;
            if(screen>0&&!b.containsKey("secondaryOwner"+screen)
                    &&(int)t.getClass().getMethod("getActivityType").invoke(t)==1
                    &&(int)t.getClass().getMethod("getWindowingMode").invoke(t)!=2){
                ComponentName app=(ComponentName)t.getClass().getField("topActivity").get(t);
                if(app!=null&&!owner.home(app)&&!app.getClassName().endsWith(".SecondaryDisplayLauncher"))
                    b.putString("secondaryOwner"+screen,app.getPackageName());
            }
            if(screen==0&&!b.containsKey("panelOwner")&&(int)t.getClass().getMethod("getWindowingMode").invoke(t)!=2){
                ComponentName top=(ComponentName)t.getClass().getField("topActivity").get(t);
                if(top!=null)b.putString("panelOwner",top.getPackageName());
            }
            if(screen==0&&owner.home((ComponentName)t.getClass().getField("topActivity").get(t)))
                b.putBoolean("launcher",true);
            if(b.containsKey("p"+screen))continue;
            ComponentName name=(ComponentName)t.getClass().getField("baseActivity").get(t);
            if(name==null||name.getPackageName().equals("org.dualkit.app"))continue;
            String pkg=name.getPackageName();
            b.putString("p"+screen,pkg);b.putInt("t"+screen,id);
            if(!b.containsKey("focus"))b.putString("focus",pkg);
        }
        b.putIntArray("live",ids);
        Message event=Message.obtain(null,2);event.setData(b);edge.send(event);
    }
    private void refresh(){
        try{
            List<?> tasks=owner.runningTasks();
            try{report(tasks);}catch(Exception ignored){}
            try{updateEdge(tasks);}catch(ReflectiveOperationException|RemoteException ignored){}
            if(!enabled&&!restoreSize)return;
            restoreSize=false;
            applySizes(tasks,-1);
        }catch(Exception|LinkageError e){Log.w("DuoLayout","Could not update YouTube layout",e);}
    }
    private void applySizes(List<?> tasks,int created)throws Exception{
        for(Object t:tasks){
            Class<?> c=t.getClass();
            int task=Tasks.number(t,"taskId");
            if(created>=0&&task!=created)continue;
            if(!youtube((ComponentName)c.getField("baseActivity").get(t))||Tasks.number(t,"userId")!=0)continue;
            int display=Tasks.number(t,"displayId");
            if(display!=0&&!owner.isLower(display))continue;
            if((int)c.getMethod("getActivityType").invoke(t)!=1)continue;
            Configuration cfg=(Configuration)c.getField("configuration").get(t);
            boolean managed=cfg.smallestScreenWidthDp==WatchSize.TARGET||cfg.smallestScreenWidthDp==LEGACY_WIDTH;
            WatchSize desired=null;
            if(enabled){
                if(created<0&&(!c.getField("isVisible").getBoolean(t)||
                    !youtube((ComponentName)c.getField("topActivity").get(t))))continue;
                int mode=(int)c.getMethod("getWindowingMode").invoke(t);
                if(mode==2)continue;
                if(mode==1&&cfg.orientation==Configuration.ORIENTATION_LANDSCAPE){
                    Class<?> api=Class.forName("android.hardware.display.DisplayManagerGlobal");
                    Object info=api.getMethod("getDisplayInfo",int.class).invoke(api.getMethod("getInstance").invoke(null),display);
                    if(info==null)continue;
                    desired=WatchSize.forDisplay(Tasks.number(info,"logicalWidth"),Tasks.number(info,"logicalHeight"),Tasks.number(info,"logicalDensityDpi"));
                }
            }
            if(desired==null?!managed:desired.matches(cfg.screenWidthDp,cfg.screenHeightDp,cfg.densityDpi,cfg.smallestScreenWidthDp))continue;
            long now=android.os.SystemClock.uptimeMillis();
            if(task==lastTask&&now-lastAt<100)continue;
            lastAt=now;lastTask=task;
            setSize(c.getField("token").get(t),desired);
            Log.i("DuoLayout",desired!=null?"YouTube landscape layout applied":"YouTube layout restored");
        }
    }
    private static void setSize(Object token,WatchSize size)throws ReflectiveOperationException{
        Class<?> tx=Class.forName("android.window.WindowContainerTransaction");
        Class<?> wc=Class.forName("android.window.WindowContainerToken");
        Class<?> organizer=Class.forName("android.window.WindowOrganizer");
        Object change=tx.getConstructor().newInstance();
        tx.getMethod("setSmallestScreenWidthDp",wc,int.class).invoke(change,token,size==null?0:WatchSize.TARGET);
        tx.getMethod("setScreenSizeDp",wc,int.class,int.class).invoke(change,token,size==null?0:size.width,size==null?0:size.height);
        tx.getMethod("setDensityDpi",wc,int.class).invoke(change,token,size==null?0:size.density);
        organizer.getMethod("applyTransaction",tx).invoke(organizer.getConstructor().newInstance(),change);
    }
}
