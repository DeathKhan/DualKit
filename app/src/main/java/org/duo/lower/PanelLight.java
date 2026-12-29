package org.duo.lower;
import android.os.*;

// Only called for a verified built-in panel by the existing local task service.
final class PanelLight implements EdgeScale.Panels {
    final Class<?> api=Class.forName("android.hardware.display.IDisplayManager");
    final Object manager;
    PanelLight()throws Exception{
        Object binder=Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"display");
        manager=Class.forName("android.hardware.display.IDisplayManager$Stub").getMethod("asInterface",IBinder.class).invoke(null,binder);
    }
    public float minimum(int screen)throws Exception{
        Object panel=api.getMethod("getDisplayInfo",int.class).invoke(manager,screen);
        float min=panel.getClass().getField("brightnessMinimum").getFloat(panel);
        String key=(String)panel.getClass().getField("uniqueId").get(panel);
        return EdgeScale.panelMinimum(screen,key,min);
    }
    float read(int screen)throws Exception{
        return (float)api.getMethod("getBrightness",int.class).invoke(manager,screen);
    }
    public void set(int screen,float value)throws Exception{
        if(!Float.isFinite(value)||value<minimum(screen)||value>1)throw new IllegalArgumentException();
        api.getMethod("setBrightness",int.class,float.class).invoke(manager,screen,value);
    }
}
