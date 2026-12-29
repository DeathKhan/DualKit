package org.duo.keyboardtest;
import android.app.Activity;
import android.view.MotionEvent;
import android.view.InputDevice;

import android.os.Bundle;
import android.view.inputmethod.*;
import android.widget.*;
public final class Editor extends Activity {
    private final java.util.ArrayDeque<String> history=new java.util.ArrayDeque<>();
    @Override public void dump(String prefix,java.io.FileDescriptor fd,java.io.PrintWriter writer,String[] args){
        if(args!=null&&args.length>0&&args[0].equals("pointer")){
            for(String event:history)writer.println(event);
            return;
        }
        super.dump(prefix,fd,writer,args);
    }
    private void mouse(MotionEvent e){
        if(!e.isFromSource(InputDevice.SOURCE_MOUSE))return;
        if(history.size()==60)history.removeFirst();
        history.add(MotionEvent.actionToString(e.getActionMasked())+" "+(int)e.getX()+","+(int)e.getY()+
            " buttons="+e.getButtonState()+" wheel="+e.getAxisValue(MotionEvent.AXIS_VSCROLL));
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e){
        mouse(e);return super.dispatchGenericMotionEvent(e);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        mouse(e);return super.dispatchTouchEvent(e);
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout body=new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(36,90,36,0);
        EditText field=new EditText(this);
        field.setHint("Search");field.setSingleLine(true);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.setInputType(getIntent().getIntExtra("type",1));
        TextView output=new TextView(this);
        field.setOnEditorActionListener((v,action,key)->{
            output.setText("action "+action);
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(),0);
            return true;
        });
        body.addView(field,-1,126);body.addView(output,-1,100);
        setContentView(body);
        field.requestFocus();
        field.postDelayed(()->getSystemService(InputMethodManager.class).showSoftInput(field,0),440);
    }
}
