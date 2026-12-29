package org.duo.keyboard;

public class PanelGeometryTest {
    public static void main(String[] args){
        for(int[] size:new int[][]{{1280,960},{1024,768},{1920,1200},{800,480}}){
            int w=size[0],h=size[1];
            for(int inset:new int[]{0,48,55}){
                if(!PanelGeometry.lowerHost(w,h-inset,w,h,1920,1080))throw new AssertionError("lower inset");
                if(PanelGeometry.lowerHost(w,h-inset,w,h,w,h))throw new AssertionError("ambiguous host");
            }
            if(PanelGeometry.lowerHost(w,h/2,w,h,1920,1080))throw new AssertionError("split window");
        }
        for(int side=0;side<=2;side++){
            if(!PanelGeometry.separate(true,false,side,true,false,false))throw new AssertionError("manual");
            if(PanelGeometry.separate(false,true,side,false,true,false)!=(side==1))throw new AssertionError("pinned");
            if(PanelGeometry.separate(false,true,side,true,true,false))throw new AssertionError("compact");
            if(PanelGeometry.separate(false,false,side,false,true,true)!=(side!=2))throw new AssertionError("follow");
        }
        System.out.println("Panel size, navigation insets, same-size screens, pinned and manual placement passed");
    }
}
