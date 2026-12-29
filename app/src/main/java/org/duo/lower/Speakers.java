package org.duo.lower;
import android.content.AttributionSource;
import android.media.*;
import android.os.*;
import android.util.Log;
import java.util.*;
import static org.duo.lower.SpeakerPolicy.*;

/** Runs in the shell task helper. The only writable controls are local speaker media levels. */
final class Speakers {
    private static final String SHELL="com.android.shell", LOWER="secondary_screen_volume_level";
    private final Class<?> api=Class.forName("android.media.IAudioService");
    private final Object audio;
    private final Class<?> am=Class.forName("android.app.IActivityManager");
    private final Object manager=Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
    private final AttributionSource source=new AttributionSource.Builder(2000).setPackageName(SHELL).build();
    private static final int MUSIC=AudioManager.STREAM_MUSIC;
    private static final Class<?>[] STREAM={int.class};
    Speakers()throws Exception{
        Object binder=Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"audio");
        audio=Class.forName("android.media.IAudioService$Stub").getMethod("asInterface",IBinder.class).invoke(null,binder);
    }
    boolean local()throws Exception{
        return (int)api.getMethod("getMode").invoke(audio)==AudioManager.MODE_NORMAL &&
            (int)Class.forName("android.media.AudioSystem").getMethod("getDevicesForStream",int.class).invoke(null,MUSIC)==2 &&
            (int)api.getMethod("getStreamMaxVolume",STREAM).invoke(audio,MUSIC)==15;
    }
    private int lower(int write)throws Exception{
        IBinder token=new Binder();
        Object holder=am.getMethod("getContentProviderExternal",String.class,int.class,IBinder.class,String.class)
            .invoke(manager,"settings",0,token,SHELL);
        if(holder==null)throw new IllegalStateException("Settings unavailable");
        try{
            Object provider=holder.getClass().getField("provider").get(holder);
            Bundle args=new Bundle();args.putInt("_user",0);
            if(write>=0)args.putString("value",Integer.toString(write));
            Bundle result=(Bundle)Class.forName("android.content.IContentProvider")
                .getMethod("call",AttributionSource.class,String.class,String.class,String.class,Bundle.class)
                .invoke(provider,source,"settings",write<0?"GET_system":"PUT_system",LOWER,args);
            return write<0?Integer.parseInt(result.getString("value")):write;
        }finally{
            am.getMethod("removeContentProviderExternal",String.class,IBinder.class).invoke(manager,"settings",token);
        }
    }
    int read(int side)throws Exception{
        int level=side==BOTTOM?lower(-1):(int)api.getMethod("getStreamVolume",STREAM).invoke(audio,MUSIC);
        if(level<0||level>15)throw new IllegalStateException("Unsupported speaker level");
        return level;
    }
    private void write(int side,int level)throws Exception{
        if(level<0||level>15||!local())throw new IllegalStateException("Output changed");
        if(side==BOTTOM)lower(level);
        else if(side==TOP)api.getMethod("setStreamVolume",int.class,int.class,int.class,String.class)
            .invoke(audio,MUSIC,level,0,SHELL);
        else throw new IllegalArgumentException();
    }
    SpeakerPolicy policy(List<?> tasks,int display)throws Exception{
        SpeakerPolicy result=new SpeakerPolicy();
        if(!local())return result;
        Map<Integer,Integer> visible=new HashMap<>();
        for(Object task:tasks){
            if(Tasks.number(task,"userId")!=0||!task.getClass().getField("isVisible").getBoolean(task))continue;
            int screen=Tasks.number(task,"displayId"),side=screen==0?TOP:screen==display?BOTTOM:NONE;
            int uid=Tasks.number(task,"effectiveUid");
            visible.put(uid,visible.getOrDefault(uid,0)|side);

        }
        for(Object player:(List<?>)api.getMethod("getActivePlaybackConfigurations").invoke(audio)){
            if(!(boolean)player.getClass().getMethod("isActive").invoke(player))continue;
            int usage=((AudioPlaybackConfiguration)player).getAudioAttributes().getUsage();
            if(usage!=AudioAttributes.USAGE_MEDIA && usage!=AudioAttributes.USAGE_GAME && usage!=AudioAttributes.USAGE_UNKNOWN)
                return new SpeakerPolicy();
            int uid=(int)player.getClass().getMethod("getClientUid").invoke(player);
            result.player(uid,visible.getOrDefault(uid,NONE));
        }
        // isFocused is per display. A front task on each panel can report true.
        // Use Android's globally focused root, independent of task enumeration order.
        if(result.playing==BOTH){
            Object service=Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
            Object root=Class.forName("android.app.IActivityTaskManager").getMethod("getFocusedRootTaskInfo").invoke(service);
            if(root!=null)result.focus=SpeakerPolicy.focusSide(Tasks.number(root,"displayId"),display);
        }
        return result;
    }
    synchronized int adjust(List<?> tasks,int display,int direction,int expected)throws Exception{
        int side=policy(tasks,display).target();
        if(side==NONE)return 0;
        int before=read(side),after=step(before,direction);
        if(expected!=0 && expected!=side*100+before)return 0;
        if(after!=before)write(side,after);
        return side*100+after;
    }
    // Set the destination first so the first frame cannot blare at the old level.
    // If Android rejects a move, restore it only if nobody changed that level.
    final class Transfer {
        final int to,oldLevel,newLevel;
        Transfer(int from)throws Exception{
            to=from==TOP?BOTTOM:TOP;
            oldLevel=read(to);newLevel=read(from);
            if(oldLevel!=newLevel)write(to,newLevel);
        }
        void rollback(){
            try{if(oldLevel!=newLevel&&local()&&read(to)==newLevel)write(to,oldLevel);}
            catch(Exception failed){Log.w("DuoTasks","Could not restore speaker level");}
        }
    }
    Transfer prepare(List<?> tasks,int display,int id,int from,int peer){
        try{
            SpeakerPolicy p=policy(tasks,display);
            for(Object t:tasks){
                int task=Tasks.number(t,"taskId");
                int side=task==id?from:peer>=0&&task==peer?TOP:NONE;
                if(side!=NONE&&p.carry(Tasks.number(t,"effectiveUid"),side))return new Transfer(side);
            }
        }catch(Exception unavailable){Log.w("DuoTasks","Speaker transfer unavailable",unavailable);}
        return null;
    }
}
