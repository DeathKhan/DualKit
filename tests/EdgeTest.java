package org.duo.lower;
import static org.duo.lower.EdgeScale.*;
public class EdgeTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static final class Pair implements Panels {
        float top,bottom;
        int writes;
        public float minimum(int id){check(id==0||id==7);return id==0?.035433073f:1f/255;}
        public void set(int id,float raw){
            check(raw>=minimum(id)&&raw<=1);
            if(id==0)top=raw;else bottom=raw;
            writes++;
        }
    }
    public static void main(String[] args)throws Exception{
        check(repeatEdge(true,false,0,-3,2100));
        check(!repeatEdge(true,true,0,-3,2100));
        check(!repeatEdge(true,false,0,1,2100));
        check(!repeatEdge(true,false,0,-1,80));
        check(!repeatEdge(false,false,0,-1,2100));
        check(!repeatEdge(true,false,10,-1,2100));
        String duo="local:4630947073007009426";
        float lowest=1f/255;
        check(panelMinimum(0,duo,.035433073f)==lowest);
        check(panelMinimum(2,"local:4630946897629354131",0)==lowest);
        check(panelMinimum(0,"other",.035433073f)==.035433073f);
        check(panelMinimum(2,duo,.035433073f)==.035433073f);
        for(float bad:new float[]{-1,1,Float.NaN,Float.POSITIVE_INFINITY}){
            try{panelMinimum(0,duo,bad);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        check(brightness(0,lowest)==lowest&&brightness(1,lowest)==1&&level(lowest,lowest)==0);
        check(drag(.03f,-100,1280)==0&&drag(0,128,1280)==.1f);
        check(stripDp(0,true)==5 && stripDp(0,false)==14);
        check(stripDp(2,true)==14 && stripDp(2,false)==14);
        Pair pair=new Pair();
        for(int source:new int[]{0,7})for(int i=0;i<=100;i++){
            float fraction=i/100f;
            pair.writes=0;
            setLinked(pair,7,source,fraction);
            check(pair.writes==2);
            check(Math.abs(level(pair.top,pair.minimum(0))-fraction)<.00001);
            check(Math.abs(level(pair.bottom,pair.minimum(7))-fraction)<.00001);
        }
        pair.writes=0;
        for(float invalid:new float[]{-1,-.0001f,1.1f,Float.NaN,Float.POSITIVE_INFINITY}){
            try{setLinked(pair,7,0,invalid);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        try{setLinked(pair,7,2,.5f);throw new AssertionError();}catch(IllegalArgumentException expected){}
        check(pair.writes==0);
        System.out.println("Linked output from either edge, matching percentages, bounds and display validation passed");
        check(classify(2,5,12)==WAIT && classify(1,24,12)==SHADE);
        check(classify(18,5,12)==LIGHT&&classify(-18,5,12)==LIGHT);
        check(classify(0,-14,12)==WAIT);
        check(releasedSwipe(120,4,12)&&releasedSwipe(-120,4,12));
        check(!releasedSwipe(2,1,12)&&!releasedSwipe(2,90,12)&&!releasedSwipe(3,-90,12));
        check(releasedSwipe(12,0,12)&&!releasedSwipe(11,0,12));
        check(drag(1,120,1920)==1&&drag(0,-120,1280)==0);
        for(float min:new float[]{.035433073f,1f/255}){
            float previous=0;
            for(int i=0;i<=255;i++){
                float raw=i/255f, level=level(raw,min);
                float actual=brightness(level,min);
                check(Math.abs(Math.max(raw,min)-actual)<0.00001);
                check(actual>=previous&&actual<=1&&actual>=min);
                previous=actual;
            }
        }
        for(int width:new int[]{1280,1920}){
            Swipe swipe=new Swipe();
            swipe.begin(.9f,100);
            check(swipe.move(100+width*.2f,width)==1);
            check(swipe.move(100+width*.4f,width)==1);
            check(Math.abs(swipe.move(100+width*.39f,width)-.99f)<.00001f);
            swipe.begin(1,100);
            check(swipe.move(800,width)==1);
            check(swipe.move(799,width)<1);
            swipe.begin(.1f,900);
            check(swipe.move(500,width)==0&&swipe.move(200,width)==0);
            check(Math.abs(swipe.move(200+width*.01f,width)-.01f)<.00001f);
            check(drag(.5f,-width,width)==0&&drag(.5f,width,width)==1);
            check(drag(.4f,0,width)==.4f&&drag(.5f,width/4f,width)==.75f);
        }
        System.out.println("Edge direction, tap threshold, both panel scales, floor and limits passed");
    }
}
