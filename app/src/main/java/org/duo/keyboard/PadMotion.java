// SPDX-License-Identifier: GPL-3.0-only
package org.duo.keyboard;

/** Filter speed, never position. All speeds are in density-independent pixels per second. */
final class PadMotion {
    private final float density;
    private long last;
    private float speed,prevX,prevY;
    PadMotion(float density){this.density=Math.max(1f,density);}
    void reset(long now){last=now;speed=prevX=prevY=0;}
    private float gain(float dx,float dy,long now,boolean scroll){
        long dt=now-last;
        float distance=(float)Math.hypot(dx,dy);
        if(dt>0){
            float sample=distance*1000f/(dt*density);
            boolean reverse=dx*prevX+dy*prevY<0;
            if(dt>80||reverse)speed=0;
            else{
                float weight=(float)-Math.expm1(-dt/(sample>speed?24.0:15.0));
                speed+=weight*(Math.min(sample,1400f)-speed);
            }
            last=now;
        }
        if(distance>0){prevX=dx;prevY=dy;}
        return curve(speed,scroll);
    }
    static float curve(float speed,boolean scroll){
        float u=Math.max(0,speed-(scroll?35:20))/(scroll?320:360);
        float blend=u*u/(1+u*u);
        return scroll?1f+1.05f*blend:.96f+2.3f*blend;
    }
    float pointer(float dx,float dy,long now){return gain(dx,dy,now,false);}
    float scroll(float dy,long now){return gain(0,dy,now,true);}
    int release(float a,float b,long idle){
        float v=(a+b)*.5f;
        if(idle>=55||a*b<=0||Math.abs(v)<125*density||v*prevY<=0)return 0;
        return Math.round(Math.copySign(Math.min(2150*density,Math.abs(v)*curve(speed,true)),v));
    }
}
