package org.duo.lower;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.view.Display;
import android.graphics.Point;
import helium314.keyboard.latin.BuildConfig;

public final class Panels {
    static boolean retroid(){return "Retroid Pocket Duo Lite Plus".equals(Build.MODEL);}
    public static boolean anbernicRgDs(){
        String fp=(Build.MANUFACTURER+" "+Build.BRAND+" "+Build.MODEL+" "+Build.DEVICE+" "+Build.BOARD+" "+Build.HARDWARE)
            .toLowerCase(java.util.Locale.US);
        if(fp.contains("rg ds")||fp.contains("rg_ds")||fp.contains("rgds"))return true;
        return fp.contains("anbernic")&&fp.contains("rk3568");
    }
    static boolean handheld(){return retroid()||anbernicRgDs();}
    public static Display lower(Context context){
        Display result=null;
        boolean rgDs=anbernicRgDs();
        for(Display d:context.getSystemService(DisplayManager.class).getDisplays()){
            int f=d.getFlags();
            if(!d.isValid()||d.getDisplayId()==0||(f&Display.FLAG_PRIVATE)!=0)continue;
            String name=d.getName()==null?"":d.getName();
            // Never host the keyboard on a cast, recording or remote display.
            boolean simulated=BuildConfig.DUO_TEST_DISPLAY&&name.equals("Overlay #1");
            boolean internal=name.startsWith("Built-in Screen")&&(f&Display.FLAG_SECURE)!=0;
            if(!internal&&rgDs){
                String low=name.toLowerCase(java.util.Locale.US);
                boolean remote=low.contains("wifi")||low.contains("cast")||low.contains("virtual")||low.contains("overlay")||low.contains("record");
                internal=!remote&&((f&Display.FLAG_PRESENTATION)!=0||low.contains("built-in")||low.contains("hdmi")||low.contains("dsi")||low.contains("secondary"));
            }
            if(!internal&&!simulated)continue;
            Point p=new Point(); d.getRealSize(p);
            if(p.x<480||p.y<320||result!=null)return null;
            result=d;
        }
        return result;
    }
}
