package org.duo.lower;

import android.os.*;
/** Created in the Shizuku user service process. Restrict the task binder to this APK's uid. */
public final class ShellService extends Binder {
    public ShellService(){}
    @Override protected boolean onTransact(int op,Parcel in,Parcel out,int flags){
        if(op==16777115){System.exit(0);return true;}
        if(op!=1)return false;
        int owner=getCallingUid(),screen=in.readInt();
        long token=clearCallingIdentity();
        try{
            Object pm=Class.forName("android.app.AppGlobals").getMethod("getPackageManager").invoke(null);
            int uid=(int)Class.forName("android.content.pm.IPackageManager").getMethod("getPackageUid",String.class,long.class,int.class).invoke(pm,"org.dualkit.app",0L,0);
            if(!ShellPolicy.owner(owner,uid,screen))return false;
            out.writeStrongBinder(new Tasks(owner,screen));return true;
        }catch(Exception denied){return false;}finally{restoreCallingIdentity(token);}
    }
}
