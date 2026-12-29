package org.duo.lower;
public class WatchSizeTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        WatchSize top=WatchSize.forDisplay(1920,1080,369);
        check(top.matches(1138,640,270,640));
        check(!top.matches(833,468,369,600));
        check(WatchSize.forDisplay(1280,960,320).matches(853,640,240,640));
        check(WatchSize.forDisplay(1080,1920,369)==null);
        check(WatchSize.forDisplay(1920,1080,270)==null);
        check(WatchSize.forDisplay(1920,1080,0)==null);
        check(WatchSize.forDisplay(800,400,160)==null);
        System.out.println("YouTube panel sizing, rotation, native tablet and invalid sizes passed");
    }
}
