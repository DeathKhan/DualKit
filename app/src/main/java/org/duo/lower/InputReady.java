package org.duo.lower;

import android.app.Activity;
import android.os.Bundle;
import android.view.WindowManager;
import android.view.inputmethod.*;
import android.widget.EditText;

/** Android can leave the selected IME unbound immediately after an update.
 * Establish a session without displaying keys or accepting any text. */
public final class InputReady extends Activity {
    private boolean ready;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        EditText field=new EditText(this){
            @Override public InputConnection onCreateInputConnection(EditorInfo info){
                InputConnection c=super.onCreateInputConnection(info);
                if(c!=null&&!ready){
                    ready=true;
                    postDelayed(InputReady.this::finish,240);
                }
                return c;
            }
        };
        field.setShowSoftInputOnFocus(false);
        field.setImportantForAutofill(EditText.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(0)});
        field.setAlpha(0);field.setSaveEnabled(false);
        setContentView(field,new android.view.ViewGroup.LayoutParams(1,1));
        field.requestFocus();
        field.postDelayed(()->{if(!isFinishing()&&!isDestroyed())finish();},850);
    }
}
