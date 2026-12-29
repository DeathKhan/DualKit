package org.duo.lower;

/** A tablet watch page needs enough height after the status and navigation bars. */
final class WatchSize {
    static final int TARGET=640;
    final int width,height,density;
    WatchSize(int w,int h,int dpi){
        width=w;height=h;density=dpi;
    }
    static WatchSize forDisplay(int w,int h,int dpi){
        if(w<=h||h<=0||dpi<=0||160L*h>=600L*dpi||160L*w<640L*dpi)return null;
        int scale=h*160/TARGET;
        if(scale<120)return null;
        return new WatchSize(Math.round(w*160f/scale),Math.round(h*160f/scale),scale);
    }
    boolean matches(int w,int h,int dpi,int smallest){
        return w==width&&h==height&&dpi==density&&smallest==TARGET;
    }
}
