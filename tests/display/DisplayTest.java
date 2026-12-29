package org.duo.displaytest;
import android.app.*;
import android.hardware.display.DisplayManager;
import android.widget.TextView;
import android.os.Bundle;
import android.view.*;
public class DisplayTest extends Activity {
    Presentation panel;
    public void onCreate(Bundle b){
        super.onCreate(b);
        TextView label=new TextView(this);label.setText("Window on display "+getDisplay().getDisplayId());
        label.setGravity(Gravity.CENTER);setContentView(label);
        if(getIntent().getBooleanExtra("both",false)){
            for(Display d:getSystemService(DisplayManager.class).getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)){
                if(d.getDisplayId()==getDisplay().getDisplayId())continue;
                panel=new Presentation(this,d);
                TextView text=new TextView(panel.getContext());text.setGravity(Gravity.CENTER);
                text.setText("Second view of one task");panel.setContentView(text);
                panel.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
                panel.show();break;
            }
        }
    }
    public void onDestroy(){if(panel!=null)panel.dismiss();super.onDestroy();}
}
