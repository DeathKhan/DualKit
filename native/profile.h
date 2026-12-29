#pragma once
#include <cmath>
#include <algorithm>
#include <cstdlib>
#include <cstring>
// Odin's soft-centre and wide-middle response shapes. Apply the Duo dead
// zone directly to the radial input that Retroid firmware actually supplies.
struct Channel {
    int curve=100,full=100,dead=0;
    int ranges[4]={10000,10000,10000,10000};
    bool stock() const {
        return curve==100&&full==100&&!dead&&std::all_of(ranges,ranges+4,[](int a){return a==10000;});
    }
    double output(double r) const {
        double t=std::clamp((r*100-dead)/(full-dead),0.,1.);
        double d=t-.5,v=curve*.01;
        return std::clamp(t+(v>=1?(v-1)*(4*d*d*d-d):2*(1-v)*(t*t*t-t)),0.,1.);
    }
    void apply(int &x,int &y) const {
        if(stock()||(!x&&!y))return;
        double u=x*10000./ranges[x>=0], w=y*10000./ranges[2+(y>=0)];
        double r=hypot(u,w)/32767.;
        double gain=output(r)/r;
        x=lround(u*gain);y=lround(w*gain);
    }
};
struct Config {
    int nonce=0;
    Channel ch[4];
    bool stock()const{return std::all_of(ch,ch+4,[](const Channel& a){return a.stock();});}
    int trigger(int index,int value)const{return lround(32767*ch[index].output(value/32767.));}
    bool read(char *s){
        auto integer=[&](int lo,int hi){
            char *end=nullptr; long v=strtol(s,&end,10);
            if(s==end||v<lo||v>hi)return -1;
            s=end;return int(v);
        };
        nonce=integer(1,2147483647);
        if(nonce<1)return false;
        for(int i=0;i<4;i++){
            Channel &a=ch[i];
            a.curve=integer(50,200);a.dead=integer(0,40);a.full=integer(i<2?50:1,100);
            if(a.curve<0||a.dead<0||a.full<=a.dead)return false;
            if(i<2)for(int &r:a.ranges)if((r=integer(6000,10000))<0)return false;
        }
        return !*s||!strcmp(s,"\n");
    }
};
