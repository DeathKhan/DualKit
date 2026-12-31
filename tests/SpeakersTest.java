package org.duo.lower;
import static org.duo.lower.SpeakerPolicy.*;
import static org.duo.lower.VolumeRoute.*;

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
        for(int voice:new int[]{TOP,BOTTOM}){
            int media=BOTH-voice;
            SpeakerPolicy p=new SpeakerPolicy();
            p.communication=true;
            p.voicePlayer(10,voice);
            p.focus=voice;
            expect(p.control()==NONE && !p.carry(10,voice));
            p.player(11,media);
            expect(call(p.control()) && panel(p.control())==voice);
            p.focus=media;
            expect(p.control()==media && !call(p.control()));
            p.focus=NONE;
            expect(p.control()==NONE);
            p.focus=voice;
            p.player(12,voice);
            expect(p.control()==NONE);
            p=new SpeakerPolicy();
            p.communication=true;p.focus=media;
            p.player(11,media);p.player(12,voice);
            expect(p.control()==NONE);
            p=new SpeakerPolicy();
            p.communication=true;p.focus=media;
            p.player(11,media);p.voicePlayer(12,NONE);
            expect(p.control()==NONE);
        }
        long local=key(SPEAKER,0,false);
        expect(transfer(local) && !transfer(key(SPEAKER,SPEAKER,true)));
        for(int route:new int[]{WIRED_HEADSET,WIRED_HEADPHONE,USB_HEADSET,USB_DEVICE,SCO,SCO_HEADSET,A2DP,A2DP_HEADPHONES,BLE_HEADSET}){
            long listening=key(route,0,false),chat=key(route,route,true);
            expect(listening!=0 && chat!=0 && listening!=chat);
            expect(!transfer(listening) && !transfer(chat));
            expect(repeat(chat,chat) && !repeat(listening,chat) && !repeat(local,listening));
            expect(key(route,SPEAKER,true)==0 && key(SPEAKER,route,true)==0);
        }
        expect(key(A2DP,SCO_HEADSET,true)!=0);
        expect(!repeat(key(A2DP,SCO_HEADSET,true),key(SCO_HEADSET,SCO_HEADSET,true)));
        expect(key(USB_DEVICE,USB_HEADSET,true)!=0);
        expect(key(WIRED_HEADSET,USB_DEVICE,true)==0);
        for(int unsupported:new int[]{0,1,512,1024,WIRED_HEADSET|SPEAKER,0x20000002}){
            expect(key(unsupported,0,false)==0 && key(unsupported,unsupported,true)==0);
        }
        expect(!repeat(0,0));
        System.out.println("Headphone, speaker, Bluetooth profile change, mixed route and transfer checks passed");
        VolumeHold h=new VolumeHold();
        for(int side:new int[]{100,200,500,600})for(int step:new int[]{1,-1}){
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
