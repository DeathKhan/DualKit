package org.duo.lower;

final class SwitchPolicy {
    static final int TOP=1, BOTH=2, SETTINGS=4, BACKGROUND=8, NOT_PARTNER=16;
    static int placement(boolean top,boolean spans,boolean visible,boolean settings,boolean peer){
        int position=spans?BOTH:top?TOP:0;
        if(!visible)position|=BACKGROUND;
        if(settings)position|=SETTINGS;
        if(top&&!spans&&!peer)position|=NOT_PARTNER;
        return position;
    }
    static boolean valid(int placement){
        return (placement&~31)==0&&(placement&3)!=3
            &&((placement&NOT_PARTNER)==0||(placement&3)==TOP);
    }
    static boolean secondSwipe(long firstDown,long nextDown){
        return firstDown>=0&&nextDown>firstDown;
    }
    static boolean include(int user,int type,int mode,String home,String pkg,String activity){
        if(user!=0 || type!=1 || mode==2 || pkg.equals(home))return false;
        if(pkg.equals("org.dualkit.app"))
            return activity.equals("org.duo.lower.Preferences")||activity.equals("org.duo.controls.Controls");
        return !pkg.equals("com.android.systemui")&&!pkg.endsWith(".permissioncontroller")
            && !pkg.equals("com.retroidpocket.dualscreen.assistant");
    }
    static boolean partner(boolean upper,boolean both,boolean background){
        return upper&&!both&&!background;
    }
    static boolean matches(int task,int display,String base,int currentTask,int currentDisplay,String currentBase){
        return task==currentTask && display==currentDisplay && currentBase!=null && currentBase.equals(base);
    }
}
