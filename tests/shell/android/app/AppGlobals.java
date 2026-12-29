package android.app;
import android.content.pm.IPackageManager;
import android.os.Binder;
public class AppGlobals {
    public static boolean denied;
    public static IPackageManager getPackageManager(){
        return (pkg,flags,user)->{
            if(denied)throw new SecurityException();
            if(!pkg.equals("org.dualkit.app")||user!=0||flags!=0||Binder.caller!=2000)throw new IllegalArgumentException();
            return 10045;
        };
    }
}
