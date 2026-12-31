// SPDX-License-Identifier: GPL-3.0-only
package org.duo.keyboard;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import java.util.HashMap;
import static org.duo.keyboard.PanelProtocol.*;

public final class PanelService extends Service {
    private static PanelService running;
    private static int foreground=-1, display=-1, other=-1;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final HashMap<Integer,Client> clients=new HashMap<>();
    private final Messenger channel=new Messenger(new Handler(Looper.getMainLooper(),this::receive));

    private final class Client implements IBinder.DeathRecipient {
        final int uid,first,second;
        final boolean companion;
        final Messenger endpoint;
        Client(Message m){
            uid=m.sendingUid;
            companion=PanelProtocol.companion(m.arg1,m.arg2);
            first=supported(m.arg1);
            second=PanelProtocol.second(first,m.arg2);
            endpoint=m.replyTo;
        }
        public void binderDied(){ui.post(()->remove(this));}
        void send(int type,int value){
            try{endpoint.send(Message.obtain(null,type,value,0));}
            catch(RemoteException dead){remove(this);}
        }
    }
    private void remove(Client c){
        if(!clients.remove(c.uid,c))return;
        if(c.endpoint.getBinder().isBinderAlive())try{c.endpoint.getBinder().unlinkToDeath(c,0);}
        catch(java.util.NoSuchElementException ignored){}
        if(c.uid==foreground)DuoIME.actionsChanged();
    }
    private boolean receive(Message m){
        if(running!=this||m.sendingUid<10000||m.replyTo==null)return true;
        Client old=clients.get(m.sendingUid);
        if(m.what==UNREGISTER){
            if(old!=null&&old.endpoint.equals(m.replyTo))remove(old);
        }else if(m.what==REGISTER){
            if(old==null&&clients.size()>=32&&!authorized(m.sendingUid,foreground))return true;
            Client c=new Client(m);
            try{c.endpoint.getBinder().linkToDeath(c,0);}catch(RemoteException dead){return true;}
            if(old!=null)remove(old);
            clients.put(c.uid,c);
            if(authorized(c.uid,foreground))publish();
        }
        return true;
    }
    private static Client current(){return running==null?null:running.clients.get(foreground);}
    public static boolean canRestore(int uid,int screen){
        Client c=current();
        return c!=null && c.companion && authorized(uid,foreground) && screen>0 && other==screen && (display<1||display==screen);
    }
    public static void restored(int uid,int screen){
        if(display==screen && authorized(uid,foreground))DuoIME.hideCompanionInput();
    }
    private static void publish(){
        Client c=current();
        if(c!=null)c.send(PANEL,occupied(display,other,c.first,c.second));
        DuoIME.actionsChanged();
    }
    public static void top(int uid){
        if(uid==foreground)return;
        foreground=uid;
        publish();
    }
    public static void otherApp(int id){
        if(other==id)return;
        other=id;
        Client c=current();
        if(c!=null&&display<1&&c.first==0&&c.second==0)c.send(PANEL,other);
    }
    static void panel(int id){
        if(display==id)return;
        display=id;
        publish();
    }
    static int action(int slot){
        Client c=current();
        return c==null||display<1?0:slot==0?c.first:c.second;
    }
    static void click(int slot,int action){
        Client c=current();
        if(c!=null&&action!=0&&action(slot)==action&&authorized(c.uid,foreground)
                &&running.getSystemService(PowerManager.class).isInteractive()
                &&!running.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked())c.send(CLICK,action);
    }
    @Override protected void dump(java.io.FileDescriptor fd,java.io.PrintWriter out,String[] args){
        out.println("display="+display+" owner="+foreground+" clients="+clients.keySet()+" matched="+(current()!=null));
    }
    public IBinder onBind(Intent intent){
        return "org.dualkit.action.PANEL_V1".equals(intent.getAction())?channel.getBinder():null;
    }
    public void onCreate(){super.onCreate();running=this;}
    public void onDestroy(){
        if(running==this)running=null;
        for(Client c:new java.util.ArrayList<>(clients.values()))remove(c);
        super.onDestroy();
    }
}
