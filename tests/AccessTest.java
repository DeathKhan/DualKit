package org.duo.lower;
import static org.duo.lower.ShellPolicy.*;
import static org.duo.lower.ShellPolicy.Step.*;
import static org.duo.lower.SwitchPolicy.*;

public class AccessTest {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        check(next(false,true,true,true,true,false,true)==PAUSED,"paused");
        check(next(true,false,true,true,true,false,true)==DISPLAY,"missing display");
        check(next(true,true,false,true,true,false,true)==OVERLAY,"missing overlay");
        check(next(true,true,true,false,true,false,true)==WAIT,"dead Shizuku");
        check(next(true,true,true,true,false,false,false)==WAIT,"silent reconnect may not prompt");
        check(next(true,true,true,true,false,false,true)==REQUEST,"request permission");
        for(boolean interactive:new boolean[]{false,true}){
            check(next(true,true,true,true,true,false,interactive)==CONNECT,"approved");
            check(next(true,true,true,true,true,true,interactive)==CONNECTING,"duplicate bind");
        }
        check(accept(true,true,2,2,true),"live callback");
        check(!accept(true,true,2,3,true)&&!accept(true,true,2,-1,true),"display replaced");
        check(!accept(false,true,2,2,true)&&!accept(true,false,2,2,true)&&!accept(true,true,2,2,false),"stale callback");
        check(owner(10043,10043,2)&&!owner(10043,10044,2)&&!owner(10043,10043,0)&&!owner(2000,2000,2),"binder identity");
        System.out.println("Shizuku startup, grant, silent retry, identity and late callbacks passed");
        check(!secondSwipe(-1,900),"single swipe or tap");
        check(!secondSwipe(450,450),"same motion stream");
        check(secondSwipe(450,550)&&secondSwipe(450,2000),"fast and spaced second swipe");
        check(!include(0,1,1,"launcher","org.dualkit.app","org.duo.lower.AppDrawer"),"drawer recursion");
        check(include(0,1,1,"launcher","org.dualkit.app","org.duo.lower.Preferences"),"DualKit settings");
        check(!include(0,1,1,"launcher","org.dualkit.app","org.duo.lower.SwitcherActivity"),"switcher recursion");
        check(include(0,1,1,"launcher","com.example","Main")&&include(0,1,5,"launcher","com.example","Other"),"standard and freeform");
        check(!include(0,1,2,"launcher","com.example","Main")&&!include(1,1,1,"launcher","com.example","Main")
            &&!include(0,2,1,"launcher","launcher","Home"),"PIP, other user or home");
        check(partner(true,false,false)&&!partner(true,true,false)&&!partner(true,false,true)&&!partner(false,false,false),"swap selection");
        check(placement(false,false,true,false,false)==0,"visible bottom");
        check(placement(false,false,false,false,false)==BACKGROUND,"hidden bottom");
        check(placement(true,false,false,false,false)==(TOP|BACKGROUND|NOT_PARTNER),"hidden top");
        check(placement(true,false,true,true,true)==(TOP|SETTINGS),"visible settings");
        check(valid(TOP|BACKGROUND|NOT_PARTNER)&&!valid(3)&&!valid(-1)&&!valid(NOT_PARTNER),"placement protocol");
        for(int display:new int[]{0,2}){
            check(matches(43,display,"pkg/a",43,display,"pkg/a"),"same task");
            check(!matches(43,display,"pkg/a",44,display,"pkg/a")&&!matches(43,display,"pkg/a",43,display,"pkg/b")
                &&!matches(43,display,"pkg/a",43,7,"pkg/a"),"replaced window");
        }
        System.out.println("Switcher eligibility, task identity on both screens and swap eligibility passed");
    }
}
