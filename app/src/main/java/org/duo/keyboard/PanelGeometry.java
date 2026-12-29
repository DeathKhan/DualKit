package org.duo.keyboard;

final class PanelGeometry {
    static boolean matches(int w,int h,int width,int height){
        return w==width&&h>0&&h<=height&&h*5L>=height*4L;
    }
    static boolean lowerHost(int w,int h,int width,int height,int primaryWidth,int primaryHeight){
        return matches(w,h,width,height)&&!matches(w,h,primaryWidth,primaryHeight);
    }
    static boolean separate(boolean manual,boolean pinned,int side,boolean compact,boolean below,boolean primary){
        if(manual)return true;
        if(pinned)return side==1&&!compact;
        return below&&primary&&side!=2;
    }
}
