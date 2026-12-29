package org.duo.keyboard;

public class PadMotionTest {
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    static float travel(int hz,int duration,boolean scrolling,float density){
        PadMotion pad=new PadMotion(density);
        pad.reset(0);
        float total=0;
        int samples=Math.max(1,Math.round(duration*hz/1000f));
        int prior=0;
        for(int i=1;i<=samples;i++){
            int time=Math.round(duration*i/(float)samples);
            float delta=160*density*(time-prior)/duration;
            float gain=scrolling?pad.scroll(delta,time):pad.pointer(delta,0,time);
            total+=delta*gain;
            prior=time;
        }
        return total/density;
    }
    public static void main(String[] args){
        for(boolean scroll:new boolean[]{false,true}){
            float slow=travel(120,1600,scroll,2),fast=travel(120,200,scroll,2);
            check(fast>slow*1.5f,"fast flick needs more travel");
            for(int rate:new int[]{30,60,90,120,144,240}){
                float result=travel(rate,200,scroll,2);
                check(Math.abs(result/fast-1)<.06,"sample-rate drift "+rate+" "+result+" "+fast);
            }
            check(Math.abs(travel(120,200,scroll,3)-fast)<.01,"density");
            System.out.printf("%s 160dp slow %.1f, fast %.1f%n",scroll?"scroll":"pointer",slow,fast);
        }
        PadMotion m=new PadMotion(2);
        m.reset(0);
        for(int i=1;i<=12;i++)m.scroll(20,i*10);
        check(m.release(800,840,10)>800,"accelerated fling");
        check(m.release(-800,840,5)==0&&m.release(800,800,65)==0,"pinch or pause");
        check(m.release(-1000,-1000,5)==0&&m.release(90,110,10)==0,"reversal or precise stop");
        check(m.scroll(-1,130)==1,"reversal reset");
        m.pointer(45,0,140);
        check(m.pointer(1,0,260)<1,"pause reset");
        check(Float.isFinite(m.pointer(0,0,260)),"coincident samples");
        System.out.println("Trackpad acceleration, direction, timing and release passed");
    }
}
