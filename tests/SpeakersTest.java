package org.duo.lower;
import static org.duo.lower.SpeakerPolicy.*;

public class SpeakersTest {
    private static void expect(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        for(int side:new int[]{TOP,BOTTOM}){
            int other=BOTH-side;
            SpeakerPolicy p=new SpeakerPolicy();
            p.focus=other;
            expect(p.target()==NONE && !p.carry(10,side));
            p.player(10,side);
            p.player(10,side);
            expect(p.target()==side && p.carry(10,side));
            expect(!p.carry(10,other)&&!p.carry(11,side));
            p.player(11,other);
            expect(p.target()==other&&!p.carry(10,side)&&!p.carry(11,other));
            p.focus=side;
            expect(p.target()==side);
            p.focus=NONE;
            expect(p.target()==NONE);
            p=new SpeakerPolicy();
            p.player(10,side);p.player(11,side);
            expect(p.target()==side&&!p.carry(10,side)&&!p.carry(11,side));
            for(int unknown:new int[]{NONE,BOTH}){
                p=new SpeakerPolicy();
                p.focus=side;p.player(10,side);p.player(11,unknown);
                expect(p.target()==NONE&&!p.carry(10,side));
            }
        }
        for(int i=0;i<=15;i++){
            expect(step(i,0)==i);
            expect(step(i,1)==(i==15?15:i+1));
            expect(step(i,-1)==(i==0?0:i-1));
        }
        for(int first:new int[]{TOP,BOTTOM}){
            SpeakerPolicy pair=new SpeakerPolicy();
            pair.player(10140,first);pair.player(10150,BOTH-first);
            for(int lower:new int[]{2,7}){
                pair.focus=focusSide(lower,lower);expect(pair.target()==BOTTOM);
                pair.focus=focusSide(0,lower);expect(pair.target()==TOP);
                pair.focus=focusSide(55,lower);expect(pair.target()==NONE);
            }
        }
        VolumeHold h=new VolumeHold();
        for(int side:new int[]{100,200})for(int step:new int[]{1,-1}){
            int result=side+8;
            h.start(step,result,1000);
            expect(!h.ready(1349));
            h.release(step);
            expect(!h.ready(1350));
            h.start(step,result,1000);
            expect(h.ready(1350));
            h.release(-step);
            expect(h.ready(1350));
            h.advanced(result+step,1350);
            expect(!h.ready(1439)&&h.ready(1440));
            h.release(step);
            expect(!h.ready(1441));
            h.start(step,result,1000);
            h.advanced(0,1350);
            expect(!h.ready(1440));
            h.start(step,result,1000);
            expect(!h.ready(1700)&&h.direction==0);
            h.start(step,result,1000);
            h.advanced(result+step+100,1350);
            expect(!h.ready(1440));
            h.start(step,result,1000);
            int next=1350;
            while(h.ready(next)){result+=step;h.advanced(result,next);next+=90;expect(next<3000);}
            expect(result==side+(step>0?15:0));
            h.start(step,result,1000);
            expect(!h.ready(1350));
        }
        System.out.println("Speaker selection, competing playback, transfer, tap, hold, release, cadence and limits passed");
    }
}
