package org.duo.lower;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.view.Display;
import android.graphics.Point;
import helium314.keyboard.latin.BuildConfig;

public final class Panels {
    static boolean retroid(){return "Retroid Pocket Duo Lite Plus".equals(Build.MODEL);}
    public static Display lower(Context context){
        Display result=null;
        for(Display d:context.getSystemService(DisplayManager.class).getDisplays()){
            int f=d.getFlags();
            if(!d.isValid()||d.getDisplayId()==0||(f&Display.FLAG_PRIVATE)!=0)continue;
            // Never host the keyboard on a cast, recording or remote display.
            boolean simulated=BuildConfig.DUO_TEST_DISPLAY&&d.getName().equals("Overlay #1");
            boolean internal=d.getName().startsWith("Built-in Screen")&&(f&Display.FLAG_SECURE)!=0;
            if(!internal&&!simulated)continue;
            Point p=new Point(); d.getRealSize(p);
            if(p.x<480||p.y<320||result!=null)return null;
            result=d;
        }
        return result;
    }
}
