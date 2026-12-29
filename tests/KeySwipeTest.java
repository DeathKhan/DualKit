package org.duo.keyboard;
import static org.duo.keyboard.KeySwipe.Decision.*;
public class KeySwipeTest {
    static void check(KeySwipe.Decision expected,float x,float y,float a,float b){
        if(KeySwipe.decide(x,y,a,b,10)!=expected)throw new AssertionError(expected.toString());
    }
    public static void main(String[] args){
        check(WAIT,0,0,0,0);
        check(WAIT,1,8,2,3);
        check(WAIT,0,30,0,0);
        check(TYPE,5,23,2,-21);
        check(TYPE,40,5,42,8);
        check(SCROLL,4,18,3,14);
        check(SCROLL,-5,-13,2,-17);
        System.out.println("Two-finger scrolling, stationary taps, horizontal motion and pinch passed");
    }
}
