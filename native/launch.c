// A one-shot launcher for Retroid Handheld Settings and Magisk. Drop all
// elevated credentials before loading the installed switcher's Java code.
#include <stdlib.h>
#include <unistd.h>
#include <sys/prctl.h>
#include <grp.h>
#include <stdio.h>
#include <string.h>
#include <errno.h>
#include <limits.h>

int main(int argc, char **argv) {
    if(argc!=4 || getuid()!=0) return 10;
    if(setgroups(0,NULL) || setresgid(2000,2000,2000) || setresuid(2000,2000,2000)
        || getuid()!=2000 || geteuid()!=2000 || getgid()!=2000 || getegid()!=2000
        || getgroups(0,NULL)!=0 || prctl(PR_SET_NO_NEW_PRIVS,1,0,0,0)) {
        perror("Unable to drop privileges");return 11;
    }
    const char *apk=argv[1];
    if(strncmp(apk,"/data/app/",10) || !strstr(apk,"/org.dualkit.app-") ||
       !strstr(apk,"/base.apk") || strstr(apk,"..") || strchr(apk,':'))return 12;
    if(atoi(argv[2])<10000 || atoi(argv[3])<1)return 13;
    if(setenv("CLASSPATH",apk,1)<0)return 14;
    execl("/system/bin/app_process","app_process","/system/bin","--nice-name=dualkit.tasks",
        "org.duo.lower.Tasks",argv[2],argv[3],(char *) NULL);
    perror("Duo Switcher start failed");return 15;
}
