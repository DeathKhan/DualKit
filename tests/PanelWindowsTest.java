package org.duo.lower;

import java.io.*;

public class PanelWindowsTest {
    static String window(int screen,String app,String type){
        return " Window #3 Window{test}:\n mDisplayId="+screen+" mSession=test\n mOwnerUid=1000 package="+app+" appop=NONE\n mAttrs={(0,0) ty="+type+" wanim=0}\n";
    }
    static void check(String dump,boolean expected)throws IOException{
        PanelWindows state=PanelWindows.read(new BufferedReader(new StringReader(dump)),7);
        if(state.needsOverlay()!=expected)throw new AssertionError(dump);
    }
    public static void main(String[] args)throws IOException{
        String own=window(7,"org.dualkit.app","PRESENTATION");
        String guest=window(7,"test.app","PRIVATE_PRESENTATION");
        check("",false);check(own,false);check(guest+own,true);check(own+guest,false);
        check(window(0,"test.app","BASE_APPLICATION")+" pfl=HIDE_NON_SYSTEM_OVERLAY_WINDOWS OTHER\n"+guest,false);
        check(window(70,"test.app","PRESENTATION"),false);
        check(window(7,"test.app","APPLICATION_OVERLAY"),false);
        check(window(7,"org.dualkit.app","APPLICATION_OVERLAY")+guest,true);
        System.out.println("Window order, unrelated screens, private presentations and overlay suppression passed");
    }
}
