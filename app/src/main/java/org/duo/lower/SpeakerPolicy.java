package org.duo.lower;

/** Resolve playback owners against visible tasks. Never infer a screen from an app name. */
final class SpeakerPolicy {
    static final int TOP=1, BOTTOM=2, BOTH=3, NONE=0;
    int playing, focus, owner=-1;
    boolean unknown;
    void player(int uid,int visibleOn) {
        if (uid<0 || visibleOn==NONE || visibleOn==BOTH) { unknown=true; return; }
        playing|=visibleOn;
        if(owner==-1)owner=uid;
        else if(owner!=uid)owner=-2;
    }
    static int focusSide(int focusedDisplay,int lower){
        return focusedDisplay==0?TOP:lower>0&&focusedDisplay==lower?BOTTOM:NONE;
    }
    int target(){
        if(unknown)return NONE;
        if(playing==BOTH)return focus==TOP||focus==BOTTOM?focus:NONE;
        return playing;
    }
    boolean carry(int movingUid,int from){
        return !unknown && owner>=0 && owner==movingUid && playing==from;
    }
    static int step(int current,int direction){
        return Math.max(0,Math.min(15,current+direction));
    }
}
