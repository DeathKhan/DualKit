package org.duo.lower;

/** Resolve playback owners against visible tasks. Never infer a screen from an app name. */
final class SpeakerPolicy {
    static final int TOP=1, BOTTOM=2, BOTH=3, NONE=0;
    int playing, focus, owner=-1;
    boolean unknown;
    static final int CALL=4;
    int voice,media;
    long route;
    boolean communication;
    void voicePlayer(int uid,int side){
        if(!communication || voice!=0 && voice!=side)unknown=true;
        voice=side;
        record(uid,side);
    }
    int control(){
        int side=target();
        if(!communication)return side;
        // Only split when voice and media each belong to one distinct panel.
        if(side==NONE || voice==NONE || media==NONE || playing!=BOTH || (voice & media)!=0)return NONE;
        return side==voice ? CALL|side : side;
    }
    static int panel(int control){return control & BOTH;}
    static boolean call(int control){return (control & CALL)!=0;}
    void player(int uid,int visibleOn) {
        media|=visibleOn;
        record(uid,visibleOn);
    }
    private void record(int uid,int visibleOn) {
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
        return !communication && !unknown && owner>=0 && owner==movingUid && playing==from;
    }
    static int step(int current,int direction){
        return Math.max(0,Math.min(15,current+direction));
    }
}
