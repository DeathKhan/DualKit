package org.duo.lower;
import android.os.*;
import android.app.AppGlobals;
public class HandshakeTest {
    static void run(int op,int caller,int screen,boolean allowed){
        Binder.caller=caller;
        Parcel in=new Parcel(),out=new Parcel();
        in.screen=screen;
        if(new ShellService().onTransact(op,in,out,0)!=allowed||Binder.caller!=caller)
            throw new AssertionError("unexpected handshake or lost caller identity");
        if(allowed){
            Tasks bound=(Tasks)out.result;
            if(bound.uid!=caller||bound.screen!=screen)throw new AssertionError("wrong endpoint");
        }else if(out.result!=null)throw new AssertionError("endpoint exposed");
    }
    public static void main(String[] args){
        run(1,10045,2,true);run(1,10045,7,true);
        run(2,10045,2,false);run(1,10046,2,false);run(1,10045,0,false);
        AppGlobals.denied=true;
        run(1,10045,2,false);
        System.out.println("Shizuku ShellService handshake and caller restoration passed with Android test doubles");
    }
}
