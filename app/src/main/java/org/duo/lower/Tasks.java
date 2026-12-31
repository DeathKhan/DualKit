package org.duo.lower;
import android.content.*;
import android.net.*;
import android.os.*;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;
import java.io.*;
import java.util.*;
public final class Tasks extends Binder {
    private final int uid;
    private volatile String homePackage;
    boolean home(ComponentName component){
        return component!=null&&component.getPackageName().equals(homePackage);
    }
    private UpperMouse mouse;
    private final Rotation rotation=new Rotation();
    private PanelLight panelLight;
    private synchronized PanelLight light()throws Exception{
        if(panelLight==null)panelLight=new PanelLight();
        return panelLight;
    }
    private Speakers speakers;
    private synchronized Speakers speakers()throws Exception{
        if(speakers==null)speakers=new Speakers();
        return speakers;
    }
    private final String displayKey;
    private String identify(int display) throws Exception{
        if(display<=0)return "";
        Class<?> api=Class.forName("android.hardware.display.DisplayManagerGlobal");
        Object info=api.getMethod("getDisplayInfo",int.class).invoke(api.getMethod("getInstance").invoke(null),display);
        if(info==null||number(info,"logicalWidth")<480||number(info,"logicalHeight")<320)return "";
        String key=(String)info.getClass().getField("uniqueId").get(info);
        return key!=null&&(key.startsWith("local:")||(helium314.keyboard.latin.BuildConfig.DUO_TEST_DISPLAY&&key.startsWith("overlay:")))?key:"";
    }
    private final Object manager;
    final Object tasks;
    final Class<?> taskApi;
    private final WatchLayout watchLayout=new WatchLayout(this);
    boolean isLower(int display)throws Exception{return display>0&&displayKey.equals(identify(display));}
    public static void main(String[] a)throws Exception{
        Looper.prepareMainLooper();
        new Tasks(Integer.parseInt(a[0]), Integer.parseInt(a[1])).serve();
    }
    Tasks(int owner,int screen)throws Exception{
        if (owner<10000 || screen<=0)throw new IllegalArgumentException();
        uid=owner;
        displayKey=identify(screen);
        if(displayKey.isEmpty())throw new IllegalStateException("No lower screen");
        Class<?> atm=Class.forName("android.app.ActivityTaskManager");
        manager=atm.getMethod("getInstance").invoke(null);
        tasks=atm.getMethod("getService").invoke(null);
        taskApi=Class.forName("android.app.IActivityTaskManager");
    }
    static int number(Object t,String field)throws ReflectiveOperationException{return t.getClass().getField(field).getInt(t);}
    List<?> runningTasks()throws Exception{
        return (List<?>)manager.getClass().getMethod("getTasks",int.class).invoke(manager,128);
    }
    Map<Integer,ComponentName> list(int display,List<?> running)throws Exception{
        Map<Integer,ComponentName> result=new LinkedHashMap<>();
        for(Object t:running){
            if(number(t,"displayId")!=display || number(t,"userId")!=0)continue;
            ComponentName base=(ComponentName)t.getClass().getField("baseActivity").get(t);
            if(base==null)continue;
            int type=(Integer)t.getClass().getMethod("getActivityType").invoke(t);
            int mode=(Integer)t.getClass().getMethod("getWindowingMode").invoke(t);
            if(!SwitchPolicy.include(number(t,"userId"),type,mode,homePackage,base.getPackageName(),base.getClassName()))continue;
            result.put(number(t,"taskId"),base);
        }
        return result;
    }

    private boolean focusUpper()throws Exception{
        Object current=taskApi.getMethod("getFocusedRootTaskInfo").invoke(tasks);
        if(current!=null&&number(current,"displayId")==0)return false;
        for(Object task:runningTasks()){
            if(number(task,"displayId")!=0||number(task,"userId")!=0||
               !task.getClass().getField("isVisible").getBoolean(task)||
               (Integer)task.getClass().getMethod("getWindowingMode").invoke(task)!=1)continue;
            int type=(Integer)task.getClass().getMethod("getActivityType").invoke(task);
            if(type!=1&&type!=2)return false;
            ComponentName front=(ComponentName)task.getClass().getField("topActivity").get(task);
            if(front==null||front.getPackageName().endsWith(".permissioncontroller")||
               "com.android.systemui".equals(front.getPackageName()))return false;
            taskApi.getMethod("setFocusedTask",int.class).invoke(tasks,number(task,"taskId"));
            return true;
        }
        return false;
    }
    private boolean onDisplay(int id,int display,boolean visible) throws Exception{
        List<?> running=(List<?>)manager.getClass().getMethod("getTasks",int.class).invoke(manager,128);
        for(Object t:running)if(number(t,"userId")==0 && number(t,"taskId")==id &&
            number(t,"displayId")==display && (!visible || t.getClass().getField("isVisible").getBoolean(t)))return true;
        return false;
    }

    // A Presentation is a second window belonging to a task, not another task.
    // Only consider visible presentation windows on this specific physical panel.
    Set<String> presentations(int display){
        return windows(display).owners;
    }
    private PanelWindows windows(int display){
        ProcessBuilder builder=new ProcessBuilder("/system/bin/dumpsys","-t","1","window","visible");
        java.lang.Process reader=null;
        try{
            reader=builder.redirectErrorStream(true).start();
            try(BufferedReader lines=new BufferedReader(new InputStreamReader(reader.getInputStream()))){
                return PanelWindows.read(lines,display);
            }
        }catch(IOException unavailable){android.util.Log.w("DuoTasks","No presentation information");}
        finally{if(reader!=null)reader.destroy();}
        return new PanelWindows();
    }
    private boolean spans(ComponentName app,Set<String> owners){
        return owners.contains(app.getPackageName()) ||
            (app.getPackageName().startsWith("org.duoport.ds.") && app.getClassName().equals("org.duoport.Host"));
    }
    private void relocate(int id,int dest)throws Exception{
        taskApi.getMethod("moveRootTaskToDisplay",int.class,int.class).invoke(tasks,id,dest);
        if(!onDisplay(id,dest,false))throw new IOException("Task stayed on its previous display");
    }
    private void restoreTask(int id,int from,int home,ComponentName expected){
        try{
            for(Object t:runningTasks()){
                if(number(t,"userId")!=0||number(t,"taskId")!=id||number(t,"displayId")!=from||
                   !expected.equals(t.getClass().getField("baseActivity").get(t)))continue;
                relocate(id,home);
                return;
            }
        }catch(Exception error){android.util.Log.w("DuoTasks","Could not restore task",error);}
    }
    // Only a visible fullscreen task can be displaced by a swap.
    int upperPartner(List<?> running,Map<Integer,ComponentName> upper)throws Exception{
        for(Object task:running){
            int id=number(task,"taskId");
            if(upper.containsKey(id)&&task.getClass().getField("isVisible").getBoolean(task)
                &&(Integer)task.getClass().getMethod("getWindowingMode").invoke(task)==1)return id;
        }
        return -1;
    }
    private boolean raise(int id,int screen,String base)throws Exception{
        taskApi.getMethod("setFocusedTask",int.class).invoke(tasks,id);
        for(int attempt=0;attempt<12;attempt++){
            for(Object t:runningTasks()){
                if(number(t,"taskId")!=id)continue;
                ComponentName current=(ComponentName)t.getClass().getField("baseActivity").get(t);
                if(!SwitchPolicy.matches(id,screen,base,number(t,"taskId"),number(t,"displayId"),
                        current==null?null:current.flattenToString()))return false;
                if(t.getClass().getField("isVisible").getBoolean(t))return true;
                break;
            }
            SystemClock.sleep(35);
        }
        return false;
    }
    void snapshot(int display,Parcel out)throws Exception{
        List<?> running=runningTasks();
        Map<Integer,ComponentName> upper=list(0,running),lower=list(display,running);
        int frontId=upperPartner(running,upper);
        Map<Integer,ComponentName> foreground=new LinkedHashMap<>();
        if(frontId>=0)foreground.put(frontId,upper.remove(frontId));
        Set<String> owners=foreground.isEmpty()?Collections.emptySet():presentations(display);
        Set<Integer> settingsVisible=new HashSet<>(),visible=new HashSet<>();
        for(Object task:running){
            if(number(task,"userId")!=0||!task.getClass().getField("isVisible").getBoolean(task))continue;
            visible.add(number(task,"taskId"));
            ComponentName front=(ComponentName)task.getClass().getField("topActivity").get(task);
            if(front!=null && "com.android.settings".equals(front.getPackageName()))
                settingsVisible.add(number(task,"taskId"));
        }
        out.writeInt(foreground.size()+upper.size()+lower.size());
        for(Map<Integer,ComponentName> group:Arrays.asList(foreground,lower,upper)){
            for(Map.Entry<Integer,ComponentName> row:group.entrySet()){
                ComponentName app=row.getValue();
                boolean both=group==foreground && spans(app,owners);
                out.writeInt(row.getKey());out.writeString(app.flattenToString());
                out.writeInt(SwitchPolicy.placement(group!=lower,both,visible.contains(row.getKey()),
                        settingsVisible.contains(row.getKey()),group==foreground));
            }
        }
    }
    void serve() throws Exception{
        Intent connect=new Intent().setClassName("org.dualkit.app","org.duo.lower.Lower");
        Bundle b=new Bundle();b.putBinder("tasks",this);
        Object am=Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
        Object result=Class.forName("android.app.IActivityManager").getMethod("startService",
                Class.forName("android.app.IApplicationThread"), Intent.class, String.class, boolean.class,
                String.class,String.class,int.class).invoke(am,null,connect.putExtras(b),null,true,"com.android.shell",null,0);
        android.util.Log.i("DuoTasks","Service "+result);
        Looper.loop();
    }
    @Override protected boolean onTransact(int code,Parcel in,Parcel out,int flags)throws RemoteException{
        if(getCallingUid()!=uid)return false;
        if(code==FIRST_CALL_TRANSACTION+10){
            watchLayout.wake();
            return true;
        }
        if(code==FIRST_CALL_TRANSACTION+9){
            int display=in.readInt();
            long token=clearCallingIdentity();
            try{
                if(!isLower(display))return false;
                PanelWindows state=windows(display);
                out.writeInt(state.blocked?-1:state.needsOverlay()?1:0);
                return true;
            }catch(Exception unavailable){return false;}finally{restoreCallingIdentity(token);}
        }
        if(code==FIRST_CALL_TRANSACTION+8){
            long token=clearCallingIdentity();
            try{
                int display=in.readInt(),mode=in.readInt(),landscape=in.readInt();
                if((display!=0&&!isLower(display))||mode<0||mode>2||landscape<0||landscape>1)return false;
                rotation.apply(display,mode,landscape);return true;
            }catch(Exception unavailable){return false;}finally{restoreCallingIdentity(token);}
        }
        if(code==FIRST_CALL_TRANSACTION+7){
            long identity=clearCallingIdentity();
            try{
                if(mouse==null)mouse=new UpperMouse();
                out.writeInt(mouse.handle(in.readInt(),in.readFloat(),in.readFloat(),in.readFloat())?1:0);
            }catch(Exception failure){
                android.util.Log.w("DuoPad","Upper pointer unavailable",failure);
                out.writeInt(0);
            }finally{restoreCallingIdentity(identity);}
            return true;
        }
        if(code==FIRST_CALL_TRANSACTION+6){
            int id=in.readInt();
            float hx=in.readFloat(),hy=in.readFloat(),gas=in.readFloat(),brake=in.readFloat();
            if(!(Math.abs(hx)<=1&&Math.abs(hy)<=1&&gas>=0&&gas<=1&&brake>=0&&brake<=1))return false;
            long identity=clearCallingIdentity();
            try{
                Class<?> input=Class.forName("android.hardware.input.InputManagerGlobal");
                Object instance=input.getMethod("getInstance").invoke(null);
                InputDevice pad=(InputDevice)input.getMethod("getInputDevice",int.class).invoke(instance,id);
                if(!DuoPointer.builtIn(pad))return false;
                MotionEvent.PointerCoords axes=new MotionEvent.PointerCoords();
                axes.setAxisValue(MotionEvent.AXIS_HAT_X,hx);axes.setAxisValue(MotionEvent.AXIS_HAT_Y,hy);
                axes.setAxisValue(MotionEvent.AXIS_GAS,gas);axes.setAxisValue(MotionEvent.AXIS_BRAKE,brake);
                MotionEvent.PointerProperties prop=new MotionEvent.PointerProperties();prop.id=0;
                long now=SystemClock.uptimeMillis();
                MotionEvent event=MotionEvent.obtain(now,now,MotionEvent.ACTION_MOVE,1,
                    new MotionEvent.PointerProperties[]{prop},new MotionEvent.PointerCoords[]{axes},
                    0,0,1,1,id,0,InputDevice.SOURCE_JOYSTICK,0);
                try{
                    // Unassociated pad input follows Android's focused display, even
                    // when the cursor is on the opposite panel.
                    InputEvent.class.getMethod("setDisplayId",int.class).invoke(event,-1);
                    return (Boolean)input.getMethod("injectInputEvent",InputEvent.class,int.class).invoke(instance,event,0);
                }finally{event.recycle();}
            }catch(Exception failure){android.util.Log.w("DuoPointer","Controller forwarding unavailable",failure);return false;}
            finally{restoreCallingIdentity(identity);}
        }
        if(code==FIRST_CALL_TRANSACTION+5){
            int target=in.readInt();
            long identity=clearCallingIdentity();
            try{
                if(target!=0&&!isLower(target))return false;
                Class<?> input=Class.forName("android.hardware.input.InputManagerGlobal");
                Object instance=input.getMethod("getInstance").invoke(null);
                long now=SystemClock.uptimeMillis();
                for(int action=0;action<=1;action++){
                    android.view.KeyEvent event=new android.view.KeyEvent(now,SystemClock.uptimeMillis(),action,android.view.KeyEvent.KEYCODE_BACK,0);
                    android.view.InputEvent.class.getMethod("setDisplayId",int.class).invoke(event,target);
                    input.getMethod("injectInputEvent",android.view.InputEvent.class,int.class).invoke(instance,event,0);
                }
                return true;
            }catch(Exception failure){android.util.Log.w("DuoPointer","Back unavailable",failure);return false;}
            finally{restoreCallingIdentity(identity);}
        }
        if(code==FIRST_CALL_TRANSACTION+4){
            int value=in.readInt();
            if(value!=0&&value!=1)return false;
            IBinder edge=in.readStrongBinder();
            if(edge==null)return false;
            homePackage=in.readString();
            watchLayout.configure(value==1,new Messenger(edge));
            return true;
        }
        if(code==FIRST_CALL_TRANSACTION+3){
            int display=in.readInt();
            long token=clearCallingIdentity();
            try{
                if(!displayKey.equals(identify(display)))return false;
                Object root=taskApi.getMethod("getFocusedRootTaskInfo").invoke(tasks);
                out.writeInt(root==null?0:SpeakerPolicy.focusSide(number(root,"displayId"),display));
                return true;
            }catch(Exception unavailable){return false;}
            finally{restoreCallingIdentity(token);}
        }
        if(code==FIRST_CALL_TRANSACTION+2){
            int lower=in.readInt(),screen=in.readInt(),op=in.readInt();
            if((screen!=0&&screen!=lower)||lower<=0)return false;
            long token=clearCallingIdentity();
            try{
                if(!displayKey.equals(identify(lower)))return false;
                if(op==0){out.writeFloat(light().read(screen));out.writeFloat(light().minimum(screen));}
                else if(op==1)light().set(screen,in.readFloat());
                else if(op==2)EdgeScale.setLinked(light(),lower,screen,in.readFloat());
                else return false;
                return true;
            }catch(Exception unavailable){android.util.Log.w("DuoTasks","Display brightness unavailable",unavailable);return false;}
            finally{restoreCallingIdentity(token);}
        }
        if(code==FIRST_CALL_TRANSACTION+1){
            int display=in.readInt(),delta=in.readInt(),expected=in.readInt();
            if(delta < -1||delta > 1)return false;
            long token=clearCallingIdentity();
            try{
                if(!displayKey.equals(identify(display)))return false;
                out.writeInt(speakers().adjust(runningTasks(),display,delta,expected));
                return true;
            }catch(Exception unavailable){
                android.util.Log.w("DuoTasks","Speaker controls unavailable",unavailable);return false;
            }finally{restoreCallingIdentity(token);}
        }
        if(code!=FIRST_CALL_TRANSACTION)return false;
        int display=in.readInt();
        int action=in.readInt(),id=in.readInt();
        String base=in.readString();
        homePackage=in.readString();
        long token=clearCallingIdentity();
        try{
            // The physical panel can return with a new logical display ID.
            if(!displayKey.equals(identify(display)))return false;
            if(action==0){snapshot(display,out);return true;}
            if(action==8){
                if(!focusUpper())return false;
                out.writeInt(0);return true;
            }
            boolean top=action==4 || action==6 || action==9 || action==10;
            List<?> active=runningTasks();
            Map<Integer,ComponentName> rows=list(top?0:display,active);
            ComponentName match=rows.get(id);
            if(match==null || !match.flattenToString().equals(base))return false;
            if(action==10){
                int lower=in.readInt();
                String expected=in.readString();
                ComponentName peer=list(display,active).get(lower);
                if(peer==null || !peer.flattenToString().equals(expected) ||
                   upperPartner(active,rows)!=id || !presentations(display).isEmpty())return false;
                boolean visible=false;
                for(Object t:runningTasks()){
                    if(number(t,"displayId")!=display||number(t,"userId")!=0||
                       !t.getClass().getField("isVisible").getBoolean(t))continue;
                    ComponentName baseActivity=(ComponentName)t.getClass().getField("baseActivity").get(t);
                    if(new ComponentName("org.dualkit.app","org.duo.lower.SwitcherActivity").equals(baseActivity))continue;
                    if(number(t,"taskId")!=lower || !peer.equals(baseActivity))return false;
                    visible=true;
                }
                if(!visible)return false;
                // Background the lower task without finishing it. The normal
                // occupancy callback releases the panel to the foreground client.
                java.lang.Process home=new ProcessBuilder("/system/bin/input","-d",Integer.toString(display),"keyevent","HOME").start();
                if(!home.waitFor(2,java.util.concurrent.TimeUnit.SECONDS)){home.destroy();return false;}
                if(home.exitValue()!=0 || !raise(id,0,base))return false;
            }
            else if(action==1||action==9){if(!raise(id,top?0:display,base))return false;}
            else if(action==2 || action==6) {
                if(!((Boolean) taskApi.getMethod("removeTask",int.class).invoke(tasks,id)))return false;
            }else if(action==3 || action==4 || action==5) {
                boolean follow=in.readInt()==1,swap=action==5;
                int dest=top?display:0;
                int peer=swap?in.readInt():-1;
                ComponentName upper=null;
                int previous=-1;
                if(swap){
                    // Recheck both identities after the animation. Never exchange a
                    // newly focused task that wasn't in the user's switcher.
                    String expected=in.readString();
                    Set<String> owners=presentations(display);
                    active=runningTasks();
                    Map<Integer,ComponentName> candidates=list(0,active);
                    if(upperPartner(active,candidates)!=peer)return false;
                    upper=candidates.get(peer);
                    if(upper==null||!upper.flattenToString().equals(expected)||spans(upper,owners)||
                       !match.equals(list(display,active).get(id)))return false;
                    for(Object t:active){
                        if(number(t,"userId")!=0||number(t,"displayId")!=display||
                           !t.getClass().getField("isVisible").getBoolean(t))continue;
                        ComponentName app=(ComponentName)t.getClass().getField("baseActivity").get(t);
                        if(app!=null&&!"org.dualkit.app".equals(app.getPackageName())){previous=number(t,"taskId");break;}
                    }
                }
                // Keep only our own translucent animation in front while Android
                // replaces the app surface at the destination resolution.
                int animation=-1;
                if(dest==0)for(Object t:active){
                    if(number(t,"displayId")!=0||number(t,"userId")!=0||
                        !t.getClass().getField("isVisible").getBoolean(t))continue;
                    ComponentName component=(ComponentName)t.getClass().getField("topActivity").get(t);
                    if(new ComponentName("org.dualkit.app","org.duo.lower.ArrivalActivity").equals(component))
                        animation=number(t,"taskId");
                    break;
                }
                java.lang.reflect.Method focus=taskApi.getMethod("setFocusedTask",int.class);
                Speakers.Transfer transfer=null;
                if(follow)try{
                    transfer=speakers().prepare(active,display,id,top?SpeakerPolicy.TOP:SpeakerPolicy.BOTTOM,peer);
                }catch(Exception unavailable){android.util.Log.w("DuoTasks","Speaker service unavailable");}
                try{
                    // Cover the old top first. Bring the displaced task in front
                    // below, then return controller focus to the incoming top.
                    relocate(id,dest);
                    if(swap){
                        relocate(peer,display);
                        focus.invoke(tasks,peer);
                    }
                    focus.invoke(tasks,animation<0?id:animation);
                    for(int i=0;i<10;i++){
                        if(onDisplay(id,dest,true)&&(!swap||onDisplay(peer,display,true)))break;
                        SystemClock.sleep(16);
                    }
                    if(animation>=0&&!onDisplay(id,dest,true))focus.invoke(tasks,id);
                    if(swap&&animation<0){
                        // Both resumed windows can still be settling. Reassert focus only if the same pair is visible.
                        SystemClock.sleep(180);
                        if(onDisplay(id,0,true)&&onDisplay(peer,display,true))focus.invoke(tasks,id);
                    }
                    if(!onDisplay(id,dest,false)||(swap&&!onDisplay(peer,display,false)))
                        throw new IOException("Display assignment changed during move");
                }catch(Exception rejected){
                    if(swap){
                        restoreTask(peer,display,0,upper);
                        restoreTask(id,0,display,match);
                        try{
                            if(previous>=0&&onDisplay(previous,display,false))focus.invoke(tasks,previous);
                            if(onDisplay(peer,0,false))focus.invoke(tasks,peer);
                        }catch(Exception ignored){}
                    }
                    if(transfer!=null)transfer.rollback();
                    throw rejected;
                }
            }else return false;
            out.writeInt(0);
            return true;
        }catch(Exception error){android.util.Log.e("DuoTasks","Task request failed",error);return false;}
        finally{restoreCallingIdentity(token);}
    }
}
