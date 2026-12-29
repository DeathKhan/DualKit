#define main service_main
#include "filter.cpp"
#undef main
int main(){
    for(int v=50;v<=200;v+=2)for(int dz:{0,8,40})for(int full:{50,87,100}){
        Channel a;a.curve=v;a.dead=dz;a.full=full;
        int prev=0;
        for(int x=0;x<=32767;x+=3){
            int u=x,w=0;a.apply(u,w);assert(u>=prev&&u<=32767&&!w);prev=u;
            if(x*100<=32767*dz)assert(!u);
            if(x*100>=32767*full)assert(u==32767);
            if(a.stock())assert(u==x);
        }
    }
    Config c;char line[]="12 100 10 90 10000 10000 10000 10000 50 0 100 10000 10000 10000 8000 100 0 80 100 0 100\n";
    assert(c.read(line)&&!c.stock());
    int x=1600,y=-1600;c.ch[0].apply(x,y);assert(!x&&!y);
    x=16384;y=0;c.ch[0].apply(x,y);assert(x==16384&&!y);
    x=0;y=26214;c.ch[1].apply(x,y);assert(y>32760);
    x=0;y=-16384;c.ch[1].apply(x,y);assert(abs(y+4096)<2);
    assert(c.trigger(2,16384)==20480&&c.trigger(3,16384)==16384);
    char bad[]="1 100 8 90 0 10000 10000 10000";assert(!c.read(bad));
    int a[2],b[2];assert(!pipe(a)&&!pipe(b));Pad p;p.fd=a[0];p.out=b[1];
    input_event e[]={{{},EV_KEY,BTN_TL,1},{{},EV_ABS,ABS_HAT0X,-1},{{},EV_ABS,ABS_X,1600},{{},EV_ABS,ABS_Z,16384},{{},EV_ABS,ABS_BRAKE,16384},{{},EV_SYN,SYN_REPORT,0}};
    assert(write(a[1],e,sizeof e)==sizeof e);assert(p.forward(c));
    input_event o[32];assert(read(b[0],o,sizeof o)==9*sizeof(input_event));
    assert(o[0].code==BTN_TL&&o[0].value==1&&o[1].code==ABS_HAT0X&&o[1].value==-1);
    assert(!o[2].value&&abs(o[4].value-4096)<2&&o[6].value==20480&&o[8].type==EV_SYN);
    puts("Curves, dead zones, ranges, trigger thresholds and controller frames passed");
}
