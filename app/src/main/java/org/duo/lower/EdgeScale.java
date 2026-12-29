package org.duo.lower;

// The relative drag and perceptual scale used by Odin Controls, normalized per panel.
final class EdgeScale {
    static final int WAIT=0,LIGHT=1,SHADE=2,CANCEL=3;
    static boolean repeatEdge(boolean desktop,boolean held,float previousY,float dy,long idleMs){
        return desktop&&!held&&previousY==0&&dy<0&&idleMs>=1500;
    }
    static int stripDp(int screen,boolean sessionOnTop){
        return screen==0&&sessionOnTop?5:14;
    }
    static int classify(float dx,float dy,float slop){
        if(Math.abs(dx)<slop && Math.abs(dy)<slop)return WAIT;
        if(Math.abs(dx)>=Math.abs(dy))return LIGHT;
        return dy>0?SHADE:WAIT;
    }
    // A quick flick may arrive as DOWN and UP only. Keep taps and vertical
    // releases out of the brightness path, and count only travel past slop.
    static boolean releasedSwipe(float dx,float dy,float slop){
        return classify(dx,dy,slop)==LIGHT;
    }
    static float panelMinimum(int id,String uniqueId,float advertised){
        if(!Float.isFinite(advertised)||advertised<0||advertised>=1)throw new IllegalArgumentException();
        // The Duo's top panel advertises 10/255 but accepts PWM steps down to 1/255.
        if(id==0&&"local:4630947073007009426".equals(uniqueId))return 1f/255;
        return Math.max(1f/255,advertised);
    }
    static float level(float value,float minimum){
        double linear=Math.max(0,Math.min(1,(value-minimum)/(1-minimum)));
        return (float)Math.pow(linear,1/2.2);
    }
    static float brightness(float level,float minimum){
        return (float)(minimum+(1-minimum)*Math.pow(Math.max(0,Math.min(1,level)),2.2));
    }
    interface Panels {
        float minimum(int id)throws Exception;
        void set(int id,float raw)throws Exception;
    }
    static void setLinked(Panels panels,int lower,int source,float fraction)throws Exception{
        if(lower<=0||(source!=0&&source!=lower)||!Float.isFinite(fraction)||fraction<0||fraction>1)
            throw new IllegalArgumentException();
        int other=source==0?lower:0;
        float first=brightness(fraction,panels.minimum(source));
        float second=brightness(fraction,panels.minimum(other));
        panels.set(source,first);
        panels.set(other,second);
    }
    static final class Swipe {
        private float level,previous;
        void begin(float initial,float x){level=initial;previous=x;}
        float move(float x,int width){
            // Consume the entire movement even when the display stops at a limit.
            level=drag(level,x-previous,width);
            previous=x;
            return level;
        }
    }
    static float drag(float start,float distance,int width){
        if(width<=0)return start;
        return Math.min(1,Math.max(0,start+distance/width));
    }
}
