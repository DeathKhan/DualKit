package org.duo.lower;

import android.graphics.Rect;
import android.graphics.drawable.*;
import android.view.KeyEvent;
import android.view.View;

final class PadFocus {
    static void mark(View view){
        view.setFocusable(true);
        view.setDefaultFocusHighlightEnabled(false);
        GradientDrawable ring=new GradientDrawable();
        float d=view.getResources().getDisplayMetrics().density;
        ring.setColor(0x205eaef8);
        ring.setStroke(Math.max(2,Math.round(2*d)),0xffa9d9ff);
        ring.setCornerRadius(7*d);
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},ring);
        if(view.getForeground()!=null)states.addState(new int[0],view.getForeground());
        view.setForeground(states);
    }
    static void select(View view){
        if(!view.requestFocusFromTouch())return;
        view.post(()->{
            if(view.isFocused())view.requestRectangleOnScreen(new Rect(0,0,view.getWidth(),view.getHeight()),true);
        });
    }
    static boolean arrow(int key){
        return key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN||
            key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT;
    }
    static boolean confirm(int key){
        return key==KeyEvent.KEYCODE_BUTTON_A||key==KeyEvent.KEYCODE_DPAD_CENTER||
            key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER;
    }
    static boolean back(int key){
        return key==KeyEvent.KEYCODE_BUTTON_B||key==KeyEvent.KEYCODE_ESCAPE;
    }
}
