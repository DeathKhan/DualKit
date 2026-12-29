package org.duo.lower;

// Display-independent stick response and hinge geometry. Coordinates mark the tip.
final class PointerMotion {
    final int[] w=new int[2],h=new int[2];
    int side;
    float x,y;
    private float beyond;
    private long edge=-1;
    PointerMotion(int topW,int topH,int bottomW,int bottomH){
        w[0]=topW;w[1]=bottomW;h[0]=topH;h[1]=bottomH;
        x=topW*.5f;y=topH*.5f;
    }
    static float limit(float value,int extent){return Math.max(0,Math.min(extent-1,value));}
    static float speed(float amount){
        float t=Math.min(1,Math.max(0,(Math.abs(amount)-.16f)/.84f));
        return Math.copySign(t*(.12f+.88f*t),amount);
    }
    void resetEdge(){edge=-1;beyond=0;}
    void flip(){
        int from=side;
        side=1-side;
        x=x*(w[side]-1)/(w[from]-1);
        y=y*(h[side]-1)/(h[from]-1);
        resetEdge();
    }
    boolean move(float stickX,float stickY,float seconds,long now,boolean pressed){
        float step=Math.min(.04f,seconds)*h[side]*1.25f;
        x=limit(x+speed(stickX)*step,w[side]);
        float next=y+speed(stickY)*step;
        y=limit(next,h[side]);
        float excess=side==0?next-(h[side]-1):-next;
        float push=side==0?stickY:-stickY;
        if(pressed||excess<0||push<=.20f||push<Math.abs(stickX)*.75f){
            resetEdge();return false;
        }
        // Require a small push beyond the seam. Carry spare travel into
        // the other display in screen-height units, even on the first frame.
        if(edge<0)edge=now;
        beyond+=excess/h[side];
        if(beyond<.006f&&now-edge<42)return false;
        float overshoot=Math.max(0,beyond-.006f);
        flip();
        float travel=overshoot*h[side];
        y=side==1?travel:h[side]-1-travel;
        return true;
    }
}
