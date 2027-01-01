package org.duo.lower;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Locale;

/** Transient drawer. Finishing reveals the original lower task without invoking Home. */
public final class AppDrawer extends Activity {
    private static final class App {
        final ResolveInfo info;
        final ComponentName component;
        final String name, lowerName;
        Drawable icon;
        App(ResolveInfo info,PackageManager pm){
            this.info=info;
            component=new ComponentName(info.activityInfo.packageName,info.activityInfo.name);
            name=info.loadLabel(pm).toString();
            lowerName=name.toLowerCase(Locale.ROOT);
        }
        Drawable icon(PackageManager pm){
            if(icon==null)icon=info.loadIcon(pm);
            return icon;
        }
    }
    private final ArrayList<App> apps=new ArrayList<>(),shown=new ArrayList<>();
    private EditText search;
    private GridView grid;
    private int screen;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private boolean valid(){
        Lower owner=Lower.running;
        return owner!=null&&screen>0&&screen==owner.display&&getDisplay().getDisplayId()==screen
            &&!getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private float startX,startY;
    private boolean atTop,pulling;
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            startX=event.getRawX();startY=event.getRawY();
            atTop=!grid.canScrollVertically(-1)&&startY>=grid.getTop();
            pulling=false;
        }
        if(event.getPointerCount()>1)atTop=false;
        float dy=event.getRawY()-startY;
        if(atTop&&!pulling&&action==MotionEvent.ACTION_MOVE&&dy>dp(16)&&dy>1.5f*Math.abs(event.getRawX()-startX)){
            MotionEvent cancel=MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);cancel.recycle();
            pulling=true;
        }
        if(!pulling)return super.dispatchTouchEvent(event);
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            if(atTop&&action==MotionEvent.ACTION_UP&&dy>=dp(64))finish();
            else grid.animate().translationY(0).setDuration(140).start();
            pulling=false;
        }else grid.setTranslationY(Math.min(dp(65),Math.max(0,dy)*.5f));
        return true;
    }
    @Override public boolean onKeyUp(int key,KeyEvent e){
        if(key==KeyEvent.KEYCODE_BUTTON_B||key==KeyEvent.KEYCODE_ESCAPE){finish();return true;}
        return super.onKeyUp(key,e);
    }
    private void launch(App app){
        if(!valid()){finish();return;}
        try{
            Intent intent=Intent.makeMainActivity(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(intent,ActivityOptions.makeBasic().setLaunchDisplayId(screen).toBundle());
            finish();
        }catch(RuntimeException denied){
            Toast.makeText(this,"Couldn’t open "+app.name+" on this screen.",Toast.LENGTH_SHORT).show();
        }
    }
    private final BaseAdapter adapter=new BaseAdapter(){
        public int getCount(){return shown.size();}
        public App getItem(int i){return shown.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View recycled,ViewGroup parent){
            TextView cell=(TextView)recycled;
            if(cell==null){
                cell=new TextView(AppDrawer.this);
                cell.setGravity(Gravity.CENTER);
                cell.setTextColor(Color.WHITE);cell.setTextSize(14);
                cell.setSingleLine(true);cell.setEllipsize(TextUtils.TruncateAt.END);
                cell.setPadding(dp(4),dp(12),dp(4),dp(12));
                cell.setCompoundDrawablePadding(dp(7));
            }
            App app=getItem(i);
            Drawable d=app.icon(getPackageManager());
            d.setBounds(0,0,dp(48),dp(48));
            cell.setCompoundDrawables(null,d,null,null);
            cell.setText(app.name);
            return cell;
        }
    };
    private void filter(){
        String term=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for(App app:apps)if(app.lowerName.contains(term))shown.add(app);
        adapter.notifyDataSetChanged();grid.setSelection(0);
    }
    @Override protected void onDestroy(){
        apps.clear();shown.clear();
        super.onDestroy();
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        screen=getDisplay().getDisplayId();
        if(!valid()){finish();return;}
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        // The activity uses Android's fitted content area and adjustResize.
        root.setPadding(dp(12),dp(16),dp(12),dp(6));
        search=new EditText(this);
        search.setHint("Search apps");search.setSingleLine(true);search.setTextSize(17);
        search.setImeOptions(EditorInfo.IME_ACTION_GO);
        search.setGravity(Gravity.CENTER);
        search.setPadding(dp(16),0,dp(16),0);
        search.setHintTextColor(0xffd5d5d5);
        GradientDrawable field=new GradientDrawable();
        field.setCornerRadius(dp(24));field.setColor(0xff303030);
        search.setBackground(field);
        search.setOnFocusChangeListener((v,focused)->{
            search.setGravity(focused?Gravity.START|Gravity.CENTER_VERTICAL:Gravity.CENTER);
            field.setStroke(focused?dp(2):0,0xffa9d9ff);
        });
        search.setOnEditorActionListener((v,a,e)->{
            if(a!=EditorInfo.IME_ACTION_GO||shown.isEmpty())return false;
            launch(shown.get(0));return true;
        });
        LinearLayout bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8),0,0,dp(10));
        bar.addView(search,new LinearLayout.LayoutParams(0,dp(48),1));
        ImageButton dismiss=new ImageButton(this);
        dismiss.setImageResource(helium314.keyboard.latin.R.drawable.ic_close);
        dismiss.setContentDescription("Close app drawer");
        dismiss.setBackgroundColor(Color.TRANSPARENT);
        dismiss.setOnClickListener(v->finish());
        bar.addView(dismiss,dp(54),dp(48));
        root.addView(bar,-1,-2);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::finish);
        grid=new GridView(this);
        grid.setColumnWidth(dp(94));grid.setNumColumns(GridView.AUTO_FIT);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent,v,i,id)->launch(shown.get(i)));
        root.addView(grid,-1,-1);
        TextView empty=new TextView(this);empty.setGravity(Gravity.CENTER);empty.setText("Loading apps…");
        root.addView(empty,-1,-1);grid.setEmptyView(empty);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable s){filter();}
        });
        root.setFocusableInTouchMode(true);
        setContentView(root);
        grid.requestFocus();
        new Thread(()->{
            PackageManager pm=getPackageManager();
            ArrayList<App> found=new ArrayList<>();
            for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
                if(isDestroyed()||isFinishing())return;
                if(info.activityInfo.exported)try{found.add(new App(info,pm));}catch(RuntimeException removed){}
            }
            Collator order=Collator.getInstance();
            found.sort((a,b)->order.compare(a.name,b.name));
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                apps.addAll(found);empty.setText("No matching apps");filter();
            });
        },"Lower apps").start();
    }
}
