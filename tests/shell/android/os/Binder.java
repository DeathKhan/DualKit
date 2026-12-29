package android.os;
public class Binder {
    public static int caller=10045;
    public static int getCallingUid(){return caller;}
    public static long clearCallingIdentity(){int old=caller;caller=2000;return old;}
    public static void restoreCallingIdentity(long token){caller=(int)token;}
    protected boolean onTransact(int op,Parcel in,Parcel out,int flags){return false;}
}
