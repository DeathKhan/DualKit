package org.duo.lower;
import android.content.AttributionSource;
import android.media.*;
import android.os.*;
import android.util.Log;
import java.util.*;
import static org.duo.lower.SpeakerPolicy.*;

/** Runs in the shell task helper. Keeps Android's active output and safe volume policy. */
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
    private static final int VOICE=AudioManager.STREAM_VOICE_CALL;
    private long heldRoute;
    private int device(int stream)throws Exception{
        if((int)api.getMethod("getStreamMaxVolume",STREAM).invoke(audio,stream)!=15)return 0;
        return (int)Class.forName("android.media.AudioSystem").getMethod("getDevicesForStream",int.class).invoke(null,stream);
    }
    private long route()throws Exception{
        int mode=(int)api.getMethod("getMode").invoke(audio);
        if(mode!=AudioManager.MODE_NORMAL && mode!=AudioManager.MODE_IN_COMMUNICATION)return 0;
        boolean communication=mode==AudioManager.MODE_IN_COMMUNICATION;
        return VolumeRoute.key(device(MUSIC),communication?device(VOICE):0,communication);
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
        int level=side==BOTTOM?lower(-1):(int)api.getMethod("getStreamVolume",STREAM).invoke(audio,call(side)?VOICE:MUSIC);
        if(level<0||level>15)throw new IllegalStateException("Unsupported speaker level");
        return level;
    }
    private void write(int side,int level,long output)throws Exception{
        if(level<0||level>15||output==0||route()!=output)throw new IllegalStateException("Output changed");
        if(side==BOTTOM)lower(level);
        else if(side==TOP||call(side))api.getMethod("setStreamVolume",int.class,int.class,int.class,String.class)
            .invoke(audio,call(side)?VOICE:MUSIC,level,0,SHELL);
        else throw new IllegalArgumentException();
    }
    SpeakerPolicy policy(List<?> tasks,int display)throws Exception{
        SpeakerPolicy result=new SpeakerPolicy();
        result.route=route();
        if(result.route==0)return result;
        result.communication=(int)result.route!=0;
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
            int uid=(int)player.getClass().getMethod("getClientUid").invoke(player);
            if(usage==AudioAttributes.USAGE_VOICE_COMMUNICATION){
                result.voicePlayer(uid,visible.getOrDefault(uid,NONE));
                continue;
            }
            if(usage!=AudioAttributes.USAGE_MEDIA && usage!=AudioAttributes.USAGE_GAME && usage!=AudioAttributes.USAGE_UNKNOWN)
                return new SpeakerPolicy();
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
        SpeakerPolicy p=policy(tasks,display);
        int side=p.control();
        if(side==NONE)return 0;
        int before=read(side),after=step(before,direction);
        if(expected!=0 && (expected!=side*100+before || !VolumeRoute.repeat(heldRoute,p.route)))return 0;
        if(direction!=0)heldRoute=p.route;
        if(call(side))after=Math.max(after,(int)api.getMethod("getStreamMinVolume",STREAM).invoke(audio,VOICE));
        if(after!=before){
            write(side,after,p.route);
            // Android can clamp a request or defer it for a safe-volume warning.
            after=read(side);
        }
        return side*100+after;
    }
    // Set the destination first so the first frame cannot blare at the old level.
    // If Android rejects a move, restore it only if nobody changed that level.
    final class Transfer {
        final int to,oldLevel,newLevel;
        final long output;
        Transfer(int from,long route)throws Exception{
            output=route;
            to=from==TOP?BOTTOM:TOP;
            oldLevel=read(to);newLevel=read(from);
            if(oldLevel!=newLevel)write(to,newLevel,output);
        }
        void rollback(){
            try{if(oldLevel!=newLevel&&route()==output&&read(to)==newLevel)write(to,oldLevel,output);}
            catch(Exception failed){Log.w("DuoTasks","Could not restore speaker level");}
        }
    }
    Transfer prepare(List<?> tasks,int display,int id,int from,int peer){
        try{
            SpeakerPolicy p=policy(tasks,display);
            if(!VolumeRoute.transfer(p.route))return null;
            for(Object t:tasks){
                int task=Tasks.number(t,"taskId");
                int side=task==id?from:peer>=0&&task==peer?TOP:NONE;
                if(side!=NONE&&p.carry(Tasks.number(t,"effectiveUid"),side))return new Transfer(side,p.route);
            }
        }catch(Exception unavailable){Log.w("DuoTasks","Speaker transfer unavailable",unavailable);}
        return null;
    }
}
