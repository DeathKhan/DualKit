package org.duo.lower;
public final class PointerTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void near(float value,float expected){check(Math.abs(value-expected)<.002f);}
    public static void main(String[] args){
        for(int hz:new int[]{30,60,90,120,144}){
            float dt=1f/hz;
            for(int x:new int[]{0,427,959,1439,1919}){
                PointerMotion p=new PointerMotion(1920,1080,1280,960);
                p.x=x;p.y=1079;
                check(!p.move(0,.24f,dt,0,false));
                check(!p.move(0,0,dt,60,false));
                check(!p.move(0,.24f,dt,100,false));
                check(!p.move(0,1,dt,160,true));
                check(!p.move(0,.24f,dt,200,false));
                check(p.move(0,.24f,dt,243,false));
                check(p.side==1&&p.y==0);
                near(p.x,x*1279f/1919f);
                for(int i=0;i<2*hz;i++)p.move(0,1,dt,550+1000*i/hz,false);
                check(p.side==1&&p.y==959);
                for(int i=0;i<2*hz;i++)p.move(0,-1,dt,2580+1000*i/hz,false);
                check(p.side==0&&p.y==0);
                near(p.x,x);
                p.flip();p.flip();check(p.side==0);near(p.x,x);
                for(int i=0;i<250;i++)p.move(.12f,-.12f,dt,i*12L,false);
                near(p.x,x);check(p.y==0);
            }
            for(int from=0;from<2;from++){
                PointerMotion p=new PointerMotion(1920,1080,1280,960);
                p.side=from;
                float sign=from==0?1:-1;
                p.y=from==0?1079:0;
                for(int i=0;i<100;i++)check(!p.move(1,sign*.5f,dt,i*1000/hz,false));
                check(p.side==from);
                check(p.move(0,sign,dt,20000,false));
                near(from==0?p.y:1079-p.y,(1.25f*dt-.006f)*p.h[p.side]);
                float last=p.y;
                check(!p.move(0,sign,dt,20000+1000/hz,false));
                near((p.y-last)*sign,1.25f*dt*p.h[p.side]);
                // Crossing part way through a frame retains the spare movement.
                p.side=from;p.y=from==0?1076:3;
                boolean crossed=p.move(0,sign,dt,21000,false);
                int frames=1;
                if(!crossed){frames++;check(p.move(0,sign,dt,21000+1000/hz,false));}
                near(from==0?p.y:1079-p.y,(1.25f*dt*frames-.006f-3f/p.h[from])*p.h[p.side]);
            }
        }
        System.out.println("Crossing speed, overshoot, slow push, release, drag, sideways motion, bounds and Y jump passed at 30–144 Hz");
    }
}
