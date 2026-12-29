package org.duo.lower;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;
import java.lang.reflect.Method;

/** The shell helper accepts only mouse operations for the internal upper display. */
final class UpperMouse {
    private final Object manager;
    private final Method inject,display,actionButton;
    private int held;
    private long down,panDown;
    private Method classified;
    UpperMouse()throws Exception{
        Class<?> api=Class.forName("android.hardware.input.InputManagerGlobal");
        manager=api.getMethod("getInstance").invoke(null);
        inject=api.getMethod("injectInputEvent",InputEvent.class,int.class);
        display=InputEvent.class.getMethod("setDisplayId",int.class);
        actionButton=MotionEvent.class.getMethod("setActionButton",int.class);
    }
    boolean handle(int op,float x,float y,float amount)throws Exception{
        Class<?> screens=Class.forName("android.hardware.display.DisplayManagerGlobal");
        Object top=screens.getMethod("getDisplayInfo",int.class).invoke(screens.getMethod("getInstance").invoke(null),0);
        if(!(x>=0&&x<Tasks.number(top,"logicalWidth")&&y>=0&&y<Tasks.number(top,"logicalHeight")&&Math.abs(amount)<=480))return false;
        if(op==KeyboardPad.PAN){
            if(held!=0)return false;
            if(panDown==0){
                panDown=SystemClock.uptimeMillis();
                if(!swipe(MotionEvent.ACTION_DOWN,x,y,0)){panDown=0;return false;}
            }
            return swipe(MotionEvent.ACTION_MOVE,x,y,amount);
        }
        if(panDown!=0){
            try{swipe(MotionEvent.ACTION_UP,x,y,0);}finally{panDown=0;}
        }
        if(op==KeyboardPad.PAN_END)return true;
        switch(op){
            case KeyboardPad.MOVE:
                return emit(held==0?MotionEvent.ACTION_HOVER_MOVE:MotionEvent.ACTION_MOVE,x,y,0,0);
            case KeyboardPad.LEFT:
            case KeyboardPad.RIGHT:
                if(held!=0)return false;
                down=SystemClock.uptimeMillis();
                held=op==KeyboardPad.LEFT?MotionEvent.BUTTON_PRIMARY:MotionEvent.BUTTON_SECONDARY;
                return emit(MotionEvent.ACTION_DOWN,x,y,0,0)&&emit(MotionEvent.ACTION_BUTTON_PRESS,x,y,held,0);
            case KeyboardPad.SCROLL:
                return Math.abs(amount)<=10&&emit(MotionEvent.ACTION_SCROLL,x,y,0,amount);
            case KeyboardPad.END:
            case KeyboardPad.UP:
                if(held==0)return true;
                int old=held;held=0;
                boolean result=emit(MotionEvent.ACTION_BUTTON_RELEASE,x,y,old,0);
                result=emit(op==KeyboardPad.END?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP,x,y,0,0)&&result;
                down=0;return result;
            default:return false;
        }
    }
    private boolean swipe(int action,float x,float y,float distance)throws Exception{
        if(classified==null)classified=MotionEvent.class.getMethod("obtain",long.class,long.class,int.class,
            int.class,MotionEvent.PointerProperties[].class,MotionEvent.PointerCoords[].class,
            int.class,int.class,float.class,float.class,int.class,int.class,int.class,int.class,int.class,int.class);
        MotionEvent.PointerCoords coords=new MotionEvent.PointerCoords();
        coords.x=x;coords.y=y;
        coords.setAxisValue(MotionEvent.AXIS_GESTURE_SCROLL_Y_DISTANCE,distance);
        MotionEvent.PointerProperties props=new MotionEvent.PointerProperties();
        props.id=0;props.toolType=MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent event=(MotionEvent)classified.invoke(null,panDown,SystemClock.uptimeMillis(),action,1,
            new MotionEvent.PointerProperties[]{props},new MotionEvent.PointerCoords[]{coords},
            0,0,1f,1f,0,0,InputDevice.SOURCE_MOUSE,0,0,MotionEvent.CLASSIFICATION_TWO_FINGER_SWIPE);
        try{return (Boolean)inject.invoke(manager,event,0);}finally{event.recycle();}
    }
    private boolean emit(int action,float x,float y,int button,float wheel)throws Exception{
        MotionEvent.PointerCoords coords=new MotionEvent.PointerCoords();
        coords.x=x;coords.y=y;coords.pressure=held==0?0:1;
        coords.setAxisValue(MotionEvent.AXIS_VSCROLL,wheel);
        MotionEvent.PointerProperties props=new MotionEvent.PointerProperties();
        props.id=0;props.toolType=MotionEvent.TOOL_TYPE_MOUSE;
        long now=SystemClock.uptimeMillis();
        MotionEvent event=MotionEvent.obtain(down==0?now:down,now,action,1,
            new MotionEvent.PointerProperties[]{props},new MotionEvent.PointerCoords[]{coords},
            0,held,1,1,0,0,InputDevice.SOURCE_MOUSE,0);
        try{
            display.invoke(event,0);
            if(button!=0)actionButton.invoke(event,button);
            return (Boolean)inject.invoke(manager,event,0);
        }finally{event.recycle();}
    }
}
