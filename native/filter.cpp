// Duo Controls, derived from Odin Controls 0.14: filter only the stock gamepad. No process hooks, no network or event logs.
#include <linux/input.h>
#include <linux/uinput.h>
#include <sys/inotify.h>
#include <sys/stat.h>
#include <sys/file.h>
#include <fcntl.h>
#include <poll.h>
#include <unistd.h>
#include <dirent.h>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <algorithm>
#include <cerrno>
#include <cassert>
#include <time.h>
#include <cstdint>

constexpr auto dir="/data_mirror/data_ce/null/0/org.dualkit.app";
constexpr auto request="profile";
constexpr auto reply="profile.reply";
constexpr int axes[]={ABS_X,ABS_Y,ABS_Z,ABS_RZ,ABS_GAS,ABS_BRAKE,ABS_HAT0X,ABS_HAT0Y};
#include "profile.h"
static bool bit(const unsigned char *b, int n) {return b[n/8]&(1u<<(n%8));}
static int source(){
    DIR *d=opendir("/dev/input");
    if(!d) return -1;
    int src=-1;
    while(auto e=readdir(d)){
        if(strncmp(e->d_name,"event",5)) continue;
        int fd=openat(dirfd(d),e->d_name,O_RDONLY|O_NONBLOCK|O_CLOEXEC|O_NOFOLLOW);
        if(fd<0) continue;
        char name[128]={}; input_id id{};
        if(ioctl(fd,EVIOCGNAME(sizeof(name)),name)>0 && !strcmp(name,"Retroid Pocket Controller") &&
           ioctl(fd,EVIOCGID,&id)==0 && id.bustype==BUS_USB && id.vendor==0x2022 && id.product==0x3001){
            if(src>=0){close(src);close(fd);src=-1;break;}
            src=fd;
        } else close(fd);
    }
    closedir(d); return src;
}
struct Pad{
    int fd=-1, out=-1, raw[ABS_CNT]={};
    ~Pad(){stop();}
    void stop(){
        if(fd>=0) close(fd); // releases EVIOCGRAB even if the process exits
        if(out>=0) close(out);
        fd=out=-1; memset(raw,0,sizeof raw);
    }
    bool neutral(){
        unsigned char keys[(KEY_CNT+7)/8]={};
        if(ioctl(fd,EVIOCGKEY(sizeof keys),keys)<0) return false;
        for(auto k:keys) if(k) return false;
        for(int a:axes){
            input_absinfo info{};
            if(ioctl(fd,EVIOCGABS(a),&info)<0 || info.value) return false;
        }
        return true;
    }
    bool start(){
        fd=source(); if(fd<0 || !neutral()) return false;
        out=open("/dev/uinput",O_WRONLY|O_NONBLOCK|O_CLOEXEC);
        if(out<0 || ioctl(out,UI_SET_EVBIT,EV_KEY)<0 || ioctl(out,UI_SET_EVBIT,EV_ABS)<0) return false;
        unsigned char keys[(KEY_CNT+7)/8]={};
        if(ioctl(fd,EVIOCGBIT(EV_KEY,sizeof keys),keys)<0 || !bit(keys,BTN_GAMEPAD)) return false;
        for(int k=0;k<KEY_CNT;k++) if(bit(keys,k) && ioctl(out,UI_SET_KEYBIT,k)<0) return false;
        for(int a:axes){
            uinput_abs_setup u{}; u.code=a;
            if(ioctl(fd,EVIOCGABS(a),&u.absinfo)<0 ||
               (a<=ABS_RZ && (u.absinfo.minimum!=-32767 || u.absinfo.maximum!=32767)) ||
               ((a==ABS_GAS || a==ABS_BRAKE) && (u.absinfo.minimum!=0 || u.absinfo.maximum!=32767)) ||
               ioctl(out,UI_SET_ABSBIT,a)<0 || ioctl(out,UI_ABS_SETUP,&u)<0) return false;
        }
        uinput_setup setup{}; strcpy(setup.name,"Duo Controls");
        if(ioctl(fd,EVIOCGID,&setup.id)<0 || ioctl(out,UI_DEV_SETUP,&setup)<0 ||
            ioctl(out,UI_DEV_CREATE)<0) return false;
        usleep(150000);
        if(!neutral())return false;
        // Discard events from the pre-grab interval, which the stock device
        // already delivered. Never replay a pre-grab button.
        input_event stale[32];
        while(read(fd,stale,sizeof stale)>0){}
        if(ioctl(fd,EVIOCGRAB,1)<0 || !neutral())return false;
        return true;
    }
    bool emit(int type,int code,int value){
        input_event ev{};ev.type=type;ev.code=code;ev.value=value;
        return write(out,&ev,sizeof ev)==sizeof ev;
    }
    bool frame(const Config &c){
        for(int i=0;i<2;i++){
            int a=axes[2*i], b=axes[2*i+1],x=raw[a],y=raw[b];
            c.ch[i].apply(x,y);
            if(!emit(EV_ABS,a,x)||!emit(EV_ABS,b,y)) return false;
        }
        // Recompute held triggers when the sliders move, even if no new input arrives.
        return emit(EV_ABS,ABS_BRAKE,c.trigger(2,raw[ABS_BRAKE])) &&
               emit(EV_ABS,ABS_GAS,c.trigger(3,raw[ABS_GAS])) &&
               emit(EV_SYN,SYN_REPORT,0);
    }
    bool forward(const Config &c){
        input_event events[64];
        ssize_t n=read(fd,events,sizeof events);
        if(n<=0) return n<0 && (errno==EAGAIN||errno==EINTR);
        for(int i=0;i<n/(int)sizeof(input_event);i++){
            auto &e=events[i];
            if(e.type==EV_SYN){
                if(e.code==SYN_DROPPED || (e.code==SYN_REPORT && !frame(c))) return false;
            } else if(e.type==EV_ABS && (e.code<=ABS_RZ || e.code==ABS_BRAKE || e.code==ABS_GAS))
                raw[e.code]=e.value;
            else if((e.type==EV_KEY||e.type==EV_ABS)&&!emit(e.type,e.code,e.value)) return false;
        }
        return true;
    }
};
static int file(int base,const char *path,int flags){
    int fd=openat(base,path,flags|O_NOFOLLOW|O_CLOEXEC|O_NONBLOCK);
    if(fd<0) return -1;
    struct stat f{},d{};
    if(fstat(fd,&f)||fstat(base,&d)||!S_ISREG(f.st_mode)||f.st_nlink!=1||
       f.st_uid!=d.st_uid||d.st_uid<10000||f.st_size>1024){close(fd);return -1;}
    return fd;
}
static bool load(int base,Config &c){
    char buf[1025]={};
    int fd=file(base,request,O_RDONLY); if(fd<0) return false;
    auto n=read(fd,buf,1024); close(fd);
    return n>0 && !memchr(buf,0,n) && c.read(buf);
}
static void ack(int base,int nonce,const char *status){
    int fd=file(base,reply,O_WRONLY);
    if(fd<0) return;
    if(!ftruncate(fd,0)) dprintf(fd,"%d %s\n",nonce,status);
    close(fd);
}
// A measurement does not change the stored profile. Bound it even if the app crashes.
static long long nowMs(){
    timespec t{}; clock_gettime(CLOCK_BOOTTIME,&t);
    return t.tv_sec*1000LL+t.tv_nsec/1000000;
}
static int measurement(int base,long long &deadline){
    char buf[64]={};
    int fd=file(base,"measure",O_RDONLY); if(fd<0) return -1;
    auto n=read(fd,buf,sizeof(buf)-1); close(fd);
    int index; long long end;
    if(n<1 || sscanf(buf,"%d %lld",&index,&end)!=2 || index<0 || index>1 ||
       end<=nowMs() || end>nowMs()+61000) return -1;
    deadline=end; return index;
}
int main(int argc,char **argv){
    if(argc==2 && !strcmp(argv[1],"--probe")){
        Pad p; p.fd=source(); if(p.fd<0) return 1;
        printf("Retroid Pocket Controller found, neutral=%d\n",p.neutral());return 0;
    }
    if(argc!=1) return 1;
    int lock=open(".",O_RDONLY|O_DIRECTORY);
    if(lock<0||flock(lock,LOCK_EX|LOCK_NB)) return 2;
    int base=open(dir,O_RDONLY|O_DIRECTORY|O_NOFOLLOW);
    int watch=inotify_init1(IN_NONBLOCK|IN_CLOEXEC);
    if(base<0||watch<0||inotify_add_watch(watch,dir,IN_MOVED_TO|IN_DELETE|IN_DELETE_SELF|IN_MOVE_SELF)<0) return 3;
    long long deadline=0;
    Pad pad; Config c; bool changed=true, retry=false;
    while(access("disable",F_OK)!=0 && access("remove",F_OK)!=0 && !access("module.prop",F_OK)){
        if(changed){
            deadline=0;
            Config next;
            if(!load(base,next)){pad.stop();retry=false;c=Config{};}
            else { c=next;
                int m=measurement(base,deadline);
                if(m>=0) c.ch[m]=Channel{};
                retry=!next.stock() && pad.fd<0;
                if(next.stock()){pad.stop();ack(base,c.nonce,"stock");}
                else if(!retry && pad.frame(c)) ack(base,c.nonce,"active");
                else if(!retry){ pad.stop();retry=true; }
            }
            changed=false;
        }
        if(retry){
            if(pad.start()){retry=false;ack(base,c.nonce,"active");}
            else{pad.stop();ack(base,c.nonce,"waiting");}
        }
        pollfd fds[]={{watch,POLLIN,0},{pad.fd,POLLIN,0}};
        int wait=retry?850:5000;
        if(deadline) wait=std::min(wait,(int)std::max(0LL,deadline-nowMs()));
        int n=poll(fds,2,wait);
        if(deadline && deadline<=nowMs()) changed=true;
        if(n<0 && errno==EINTR) continue;
        if(n<0) return 4;
        if(fds[0].revents){
            alignas(inotify_event) char buf[4096];
            ssize_t size=read(watch,buf,sizeof buf);
            for(int i=0;i<size;){
                auto *e=(inotify_event*)(buf+i);
                if(e->mask&(IN_DELETE_SELF|IN_IGNORED|IN_MOVE_SELF)) return 5;
                if(!e->len || !strcmp(e->name,request) || !strcmp(e->name,"measure")) changed=true;
                i+=sizeof(*e)+e->len;
            }
        }
        if(fds[1].revents && (fds[1].revents!=POLLIN || !pad.forward(c))){
            pad.stop();retry=true;ack(base,c.nonce,"waiting");
        }
    }
    return 0;
}
