package org.duo.lower;

/** Permission prompts are only appropriate after a user taps Connect. */
final class ShellPolicy {
    enum Step { PAUSED, DISPLAY, OVERLAY, WAIT, REQUEST, CONNECT, CONNECTING }
    static Step next(boolean enabled,boolean display,boolean overlay,boolean alive,boolean allowed,
                     boolean busy,boolean interactive){
        if(!enabled)return Step.PAUSED;
        if(!display)return Step.DISPLAY;
        if(!overlay)return Step.OVERLAY;
        if(!alive)return Step.WAIT;
        if(!allowed)return interactive?Step.REQUEST:Step.WAIT;
        return busy?Step.CONNECTING:Step.CONNECT;
    }
    static boolean accept(boolean current,boolean enabled,int expected,int actual,boolean live){
        return current&&enabled&&expected>0&&expected==actual&&live;
    }
    static boolean owner(int caller,int installed,int screen){
        return caller>=10000&&caller==installed&&screen>0;
    }
}
