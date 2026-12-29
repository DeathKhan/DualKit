package org.duo.lower;

import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;

/** Only the paired keyboard can query focus or open a trackpad session. */
public final class FocusProvider extends ContentProvider {
    @Override public boolean onCreate(){return true;}
    @Override public Bundle call(String method,String arg,Bundle extras){
        if(!"org.dualkit.app".equals(getCallingPackage())||
            getContext().getPackageManager().checkSignatures(Binder.getCallingUid(),android.os.Process.myUid())!=PackageManager.SIGNATURE_MATCH)
            throw new SecurityException();
        Lower owner=Lower.running;
        IBinder bridge=owner==null?null:owner.tasks;
        if(bridge==null)return null;
        if("trackpad".equals(method)&&extras!=null){
            KeyboardPad pad=new KeyboardPad(owner,Binder.getCallingUid(),extras.getBinder("lifetime"));
            long id=Binder.clearCallingIdentity();
            try{
                if(!pad.start())return null;
                Bundle response=new Bundle();
                response.putBinder("trackpad",pad);
                return response;
            }finally{Binder.restoreCallingIdentity(id);}
        }
        if(!"side".equals(method))throw new SecurityException();
        long identity=Binder.clearCallingIdentity();
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInt(owner.display);
            if(!bridge.transact(IBinder.FIRST_CALL_TRANSACTION+3,in,out,0))return null;
            Bundle response=new Bundle();
            response.putInt("side",out.readInt());
            return response;
        }catch(RemoteException unavailable){return null;}
        finally{in.recycle();out.recycle();Binder.restoreCallingIdentity(identity);}
    }
    @Override public Cursor query(Uri u,String[] p,String s,String[] a,String order){return null;}
    @Override public String getType(Uri u){return null;}
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
}
