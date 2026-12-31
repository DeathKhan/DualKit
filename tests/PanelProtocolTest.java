package org.duo.keyboard;
import static org.duo.keyboard.PanelProtocol.*;
public class PanelProtocolTest {
    public static void main(String[] args){
        if(!companion(0,-1)||companion(0,0)||companion(SEARCH,-1)||companion(0,SEARCH))
            throw new AssertionError("companion opt-in");
        if(!offersModes(TOP_ONLY,2,2)||!offersModes(BOTH_SCREENS,7,7)
                ||offersModes(0,2,2)||offersModes(3,2,2)||offersModes(TOP_ONLY,0,0)
                ||offersModes(BOTH_SCREENS,2,7)||offersModes(TOP_ONLY,-1,-1))
            throw new AssertionError("display mode registration");
        if(occupied(-1,2,0,0)!=2||occupied(2,-1,0,0)!=2||occupied(-1,-1,0,0)!=-1)
            throw new AssertionError("layout-only occupancy");
        if(occupied(3,2,0,0)!=3||occupied(-1,2,SEARCH,0)!=-1||occupied(-1,2,0,PLAY_PAUSE)!=-1)
            throw new AssertionError("panel priority or action listener");
        if(authorized(-1,-1)||authorized(10003,10002)||authorized(1000,1000)||!authorized(10002,10002))throw new AssertionError("owner");
        for(int id:new int[]{-1,0,5,999,Integer.MAX_VALUE})if(supported(id)!=0)throw new AssertionError("unknown");
        for(int id:new int[]{FULLSCREEN,PLAY_PAUSE,SEARCH,EXIT_FULLSCREEN})
            if(supported(id)!=id||second(id,id)!=0)throw new AssertionError("duplicate");
        if(second(PLAY_PAUSE,SEARCH)!=SEARCH||second(0,SEARCH)!=SEARCH)throw new AssertionError("secondary");
        System.out.println("Panel ownership, supported controls and duplicate filtering passed");
    }
}
