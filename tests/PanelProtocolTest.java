package org.duo.keyboard;
import static org.duo.keyboard.PanelProtocol.*;
public class PanelProtocolTest {
    public static void main(String[] args){
        if(authorized(-1,-1)||authorized(10003,10002)||authorized(1000,1000)||!authorized(10002,10002))throw new AssertionError("owner");
        for(int id:new int[]{-1,0,5,999,Integer.MAX_VALUE})if(supported(id)!=0)throw new AssertionError("unknown");
        for(int id:new int[]{FULLSCREEN,PLAY_PAUSE,SEARCH,EXIT_FULLSCREEN})
            if(supported(id)!=id||second(id,id)!=0)throw new AssertionError("duplicate");
        if(second(PLAY_PAUSE,SEARCH)!=SEARCH||second(0,SEARCH)!=SEARCH)throw new AssertionError("secondary");
        System.out.println("Panel ownership, supported controls and duplicate filtering passed");
    }
}
