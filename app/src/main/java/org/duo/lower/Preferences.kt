package org.duo.lower

import android.app.*
import android.content.*
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import android.text.*
import org.json.JSONObject
import org.duo.lower.SetupPolicy.Provider
import rikka.shizuku.Shizuku
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R

class Preferences : Activity() {
    private val prefs by lazy { Access.prefs(this) }
    private val layout by lazy { getSharedPreferences("layout",0) }
    private val groups = linkedMapOf(
        "Setup" to "",
        "Multitasking" to "App switcher, gestures and animations",
        "Displays" to "Brightness, rotation and theme",
        "Keyboard & trackpad" to "Typing, placement and scrolling",
        "Controllers" to "Sticks, triggers and pointer",
        "Audio" to "Media volume on each screen",
        "App preferences" to "Set defaults for individual apps",
        "Backups" to "Save or restore settings",
        "About" to "Version, licenses and support")
    private val history=mutableListOf<String>()
    private lateinit var rows:LinearLayout
    private lateinit var scroll:ScrollView
    private var page="DualKit"
    private var target=""
    private var query=""
    private val positions=Bundle()
    private val searches=Bundle()
    private var renderedPage=""
    private val liveSwitches=mutableMapOf<String,Switch>()
    private val listener=SharedPreferences.OnSharedPreferenceChangeListener { store,key ->
        if(key!=null)liveSwitches[key]?.let { it.isChecked=store.getBoolean(key,it.isChecked) }
    }
    private fun remember(){
        if(renderedPage.isNotEmpty()){
            positions.putInt(renderedPage,scroll.scrollY)
            searches.putString(renderedPage,query)
        }
    }
    private fun hideKeys(){
        currentFocus?.let { getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(it.windowToken,0) }
    }
    private fun hint(copy:String){
        rows.addView(text(copy,14,0xffbdc6ce.toInt()).apply{setPadding(dp(23),dp(12),dp(23),dp(12))})
    }
    private val good=0xff72dfa7.toInt()
    private val attention=0xffffc669.toInt()
    private val optional=0xffaab5c4.toInt()
    private val accent=0xffa9d9ff.toInt()
    private var locateProvider=""
    private fun status(label:String,value:String,color:Int=good){
        val line=LinearLayout(this).apply{
            gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(48)
            setPadding(dp(22),dp(6),dp(22),dp(6))
        }
        line.addView(text(label,16,0xffb7bdc4.toInt()),LinearLayout.LayoutParams(0,-2,1f))
        line.addView(text(value,16,color))
        rows.addView(line,-1,-2)
    }
    private fun value(line:LinearLayout,copy:String,color:Int=accent){
        line.addView(text(copy,15,color).apply{
            maxWidth=resources.displayMetrics.widthPixels/2
            gravity=Gravity.END
            setPadding(dp(8),0,dp(8),0)
        })
    }
    private fun selectedIcon(key:String)=when(key){
        "Setup"->R.drawable.kit_setup
        "Multitasking"->R.drawable.kit_tasks
        "Displays"->R.drawable.kit_displays
        "Keyboard & trackpad"->R.drawable.kit_keyboard
        "Controllers"->R.drawable.kit_gamepad
        "Audio"->R.drawable.kit_audio
        "App preferences"->R.drawable.kit_apps
        "Backups"->R.drawable.kit_backup
        else->R.drawable.kit_info
    }
    private fun homeItem(key:String,provider:String=""){
        val line=row(provider.ifEmpty{key}){
            locateProvider=provider
            open(key)
        }
        line.addView(ImageView(this).apply{setImageResource(selectedIcon(key))},0,
            LinearLayout.LayoutParams(dp(22),dp(22)).apply{marginEnd=dp(16)})
        if(provider.isNotEmpty()){
            val (copy,tint)=providerSummary(provider)
            value(line,copy,tint)
        }else if(key=="Setup"){
            val healthy=ready()&&Settings.canDrawOverlays(this)&&SwipeService.connected!=null
            value(line,connection(),if(healthy)good else if(!enabled())optional else attention)
        }
        arrow(line)
    }
    private fun arrow(line:LinearLayout){
        line.addView(ImageView(this).apply{setImageResource(R.drawable.kit_next)},dp(20),dp(20))
    }
    private fun selected()=Settings.Secure.getString(contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/")==true
    private fun enabled()=prefs.getBoolean("enabled",true)
    private fun ready()=enabled()&&Access.active()&&(Lower.running?.display?:-1)>0
    private fun connection()=when{
        Panels.lower(this)==null->"Keyboard only · No second screen detected"
        !enabled()->"Screen controls paused"
        !Settings.canDrawOverlays(this)->"Allow DualKit to display over apps"
        !ready()->"Connect with Magisk or Shizuku"
        SwipeService.connected==null->"Enable Accessibility for swipe gestures"
        prefs.getString("access","")=="root"->"Magisk connected"
        prefs.getString("access","")=="shell"->"Shizuku connected"
        else->"Screen controls connected"
    }
    private fun trackpad(){
        if(ready()&&selected()){hideKeys();Lower.running?.openTrackpad()}
        else Access.note(this,"Check the keyboard and connection in Setup.")
    }
    private val request=Shizuku.OnRequestPermissionResultListener { code,result ->
        if(code==43 && enabled()){
            if(result==0){Access.bind(this,false);refreshConnection()}
            else Access.note(this,"Shizuku access denied. Allow DualKit in Shizuku’s Authorized applications, then reconnect.")
        }
    }
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun text(s:String,sp:Int,fg:Int)=TextView(this).apply { text=s;textSize=sp.toFloat();setTextColor(fg) }
    private fun box()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
    private fun row(label:String,detail:String="",action:()->Unit):LinearLayout{
        val line=LinearLayout(this).apply{
            gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(22),dp(7),dp(18),dp(7))
            minimumHeight=dp(48)
            isFocusable=true
            val attr=android.util.TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground,attr,true)
            setBackgroundResource(attr.resourceId)
            setOnClickListener{action()}
        }
        PadFocus.mark(line)
        val description=box()
        description.addView(text(label,16,Color.WHITE))
        if(detail.isNotBlank())description.addView(text(detail,14,0xffb7bdc4.toInt()).apply{setPadding(0,dp(3),dp(8),0)})
        line.addView(description,LinearLayout.LayoutParams(0,-2,1f))
        rows.addView(line,-1,-2)
        return line
    }
    private fun action(label:String,detail:String="",onClick:()->Unit){
        val line=row(label,detail,onClick)
        ((line.getChildAt(0) as LinearLayout).getChildAt(0) as TextView).setTextColor(0xffa9d9ff.toInt())
    }
    private fun navigate(label:String,detail:String="",icon:android.graphics.drawable.Drawable?=null,action:()->Unit){
        val line=row(label,detail,action)
        if(icon!=null){
            val art=ImageView(this).apply{setImageDrawable(icon)}
            line.addView(art,0,LinearLayout.LayoutParams(dp(32),dp(32)).apply{marginEnd=dp(16)})
        }
        arrow(line)
    }
    private fun pinnedBySystem()=Panels.retroid()&&Settings.System.getInt(contentResolver,"ime_fixed",0)==1
    private fun open(name:String){
        remember();hideKeys();history.add(page);page=name;query=""
        positions.remove(name);render()
    }
    // Separate dialog windows can be covered by a secondary-display launcher.
    private var detailTitle=""
    private var detailContent:(()->Unit)?=null
    private fun detail(title:String,content:()->Unit){
        remember();hideKeys()
        detailTitle=title;detailContent=content;render()
    }
    private fun confirm(title:String,copy:String,positive:String,action:()->Unit){
        detail(title){
            hint(copy)
            action("Cancel"){back()}
            action(positive){detailContent=null;action();render()}
        }
    }
    private fun back(){
        if(detailContent!=null){detailContent=null;render();return}
        if(wide&&history.isEmpty()&&!searches.getString("DualKit","").isNullOrBlank()){
            searches.remove("DualKit");hideKeys();render();return
        }
        if(history.isEmpty()){finish();return}
        hideKeys();page=history.removeAt(history.lastIndex);query=searches.getString(page,"")
        render()
    }
    private fun launch(i:Intent){try{startActivity(i)}catch(e:ActivityNotFoundException){Access.note(this,"No app available for this action.")}}
    private fun toggle(label:String,key:String,info:String="",default:Boolean=true,store:SharedPreferences=prefs,after:(Boolean)->Unit={}){
        val sw=Switch(this)
        sw.isChecked=store.getBoolean(key,default)
        liveSwitches[key]=sw
        sw.isFocusable=false;sw.contentDescription=label
        val states=arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf())
        sw.thumbTintList=android.content.res.ColorStateList(states,intArrayOf(0xffa9d9ff.toInt(),0xffb7bdc4.toInt()))
        sw.trackTintList=android.content.res.ColorStateList(states,intArrayOf(0xff385773.toInt(),0xff3b3f45.toInt()))
        sw.setOnCheckedChangeListener{_,v->
            if(store.getBoolean(key,default)==v)return@setOnCheckedChangeListener
            store.edit().putBoolean(key,v).apply()
            if(key=="wide")Lower.running?.remountEdge()
            if(key.startsWith("light"))Lower.running?.updateBrightness()
            if(key=="duoPointer"&&!v)SwipeService.connected?.pointer?.stop()
            if(key=="speakers"||key=="duoPointer")SwipeService.connected?.configureVolume()
            if(key=="youtubeLandscape")Lower.running?.updateWatchLayout()
            after(v)
        }
        row(label,info){sw.toggle()}.addView(sw)
    }
    private fun pick(title:String,key:String,options:List<String>,values:List<Int> = options.indices.toList(),default:Int=0){
        val index=values.indexOf(prefs.getInt(key,default)).coerceAtLeast(0)
        val choice=row(title){
            detail(title){
                options.forEachIndexed { i, label ->
                    val line=row(label){
                        prefs.edit().putInt(key,values[i]).apply()
                        Lower.running?.updateWatchLayout()
                        back()
                    }
                    line.isSelected=i==index
                    line.addView(RadioButton(this).apply {
                        isChecked=i==index;isFocusable=false;isClickable=false
                        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    })
                }
            }
        }
        value(choice,options[index]);arrow(choice)
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        page=state?.getString("page")?: "DualKit"
        target=state?.getString("target")?:""
        state?.getBundle("positions")?.let{positions.putAll(it)}
        state?.getBundle("searches")?.let{searches.putAll(it)}
        query=searches.getString(page,"")
        history.addAll(state?.getStringArrayList("history")?:emptyList())
        onBackInvokedDispatcher.registerOnBackInvokedCallback(0){back()}
        Shizuku.addRequestPermissionResultListener(request)
        Access.resume(this)
    }
    override fun onSaveInstanceState(b:Bundle){
        remember();b.putBundle("positions",positions);b.putBundle("searches",searches)
        b.putString("page",page);b.putString("target",target);b.putStringArrayList("history",ArrayList(history))
        super.onSaveInstanceState(b)
    }
    override fun onDestroy(){Shizuku.removeRequestPermissionResultListener(request);super.onDestroy()}
    override fun onResume(){
        super.onResume()
        prefs.registerOnSharedPreferenceChangeListener(listener)
        layout.registerOnSharedPreferenceChangeListener(listener)
        render()
        if(enabled())refreshConnection()
    }
    override fun onPause(){
        remember()
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        layout.unregisterOnSharedPreferenceChangeListener(listener)
        super.onPause()
    }
    private fun sections(query:String,dual:Boolean,pad:Boolean,root:Boolean,add:(String,String)->Unit){
        val provider=SetupPolicy.searchProvider(query)
        if(provider.isNotEmpty()){
            add("Setup",provider)
            return
        }
        groups.forEach{(k,v)->
            if(k=="Audio"&&!pad)return@forEach
            if(!dual&&k in listOf("Multitasking","Displays","Audio"))return@forEach
            val keywords=when(k){
                "Multitasking"->"move close home handle multitask transitions"
                "Displays"->"linked dimming timeout landscape auto-rotate appearance black dark theme"
                "Keyboard & trackpad"->"pin follow voice language clipboard dictation toolbar"
                "Controllers"->"filter tuning sensitivity soft wide full speed pointer mouse"
                "Setup"->"gestures accessibility overlay connection disable pause missing locked unlock enable requirements permissions unsupported unavailable"
                "Backups"->"restore export import"
                "About"->"diagnostics github source licenses"
                "App preferences"->"YouTube preferred screen"
                else->""
            }
            val description=when(k){
                "Setup"->"screen controls"
                "Displays"->if(root&&pad)v else "Brightness and rotation"
                "Keyboard & trackpad"->if(dual)v else "Typing and languages"
                "Controllers"->if(pad&&dual&&Build.VERSION.SDK_INT>=34)v else "Sticks and triggers"
                else->v
            }
            if(k=="About"&&query.isBlank())return@forEach
            if("$k $description $keywords".contains(query.trim(),true))add(k,"")
        }
    }
    private val wide get()=resources.configuration.run {
        screenWidthDp>=580 && screenWidthDp>screenHeightDp
    }
    private var railRows:LinearLayout?=null
    private var railSearch:EditText?=null
    private var railInfo:View?=null
    private var pageSearch:EditText?=null
    private val lastRow=mutableMapOf<String,Int>()
    private fun choices(group:LinearLayout?)=if(group==null) emptyList() else
        (0 until group.childCount).map{group.getChildAt(it)}.filter{it.isClickable&&it.isEnabled&&it.visibility==View.VISIBLE}
    private fun focusContent(){
        val items=choices(rows)
        val target=if(detailContent!=null)items.firstOrNull{it.isSelected} else items.getOrNull(lastRow[page]?:0)
        (target?:items.firstOrNull()?:pageSearch)?.let{PadFocus.select(it)}
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean{
        val key=event.keyCode
        if(!::rows.isInitialized||(!PadFocus.arrow(key)&&!PadFocus.confirm(key)&&!PadFocus.back(key)))
            return super.dispatchKeyEvent(event)
        val focus=currentFocus
        if(focus is EditText && (key==KeyEvent.KEYCODE_ENTER||
            (focus.text.isNotEmpty()&&(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT))))
            return super.dispatchKeyEvent(event)
        if(event.action!=KeyEvent.ACTION_DOWN||event.isCanceled)return true
        if(event.repeatCount>0&&!PadFocus.arrow(key))return true
        val rail=choices(railRows)
        val items=choices(rows)
        val selected=rail.firstOrNull{it.isSelected}?:rail.firstOrNull()
        val index=items.indexOf(focus)
        val section=rail.indexOf(focus)
        val direction=when(key){KeyEvent.KEYCODE_DPAD_UP->-1;KeyEvent.KEYCODE_DPAD_DOWN->1;else->0}
        fun to(v:View?){if(v!=null){if(focus is EditText)hideKeys();PadFocus.select(v)}}
        fun activate(view:View){
            if(index>=0&&detailContent==null)lastRow[page]=index
            val prior=rows
            view.performClick()
            if(rows!==prior)focusContent()
        }
        when{
            PadFocus.back(key)->{
                if(detailContent!=null||history.isNotEmpty()){back();focusContent()}
                else if(wide&&section<0&&selected!=null)to(selected)
                else back()
            }
            focus!=null&&focus===railInfo->when{
                PadFocus.confirm(key)->activate(focus)
                direction>0->to(rail.firstOrNull())
                key==KeyEvent.KEYCODE_DPAD_LEFT->to(railSearch)
                key==KeyEvent.KEYCODE_DPAD_RIGHT->focusContent()
            }
            focus is EditText->when{
                PadFocus.confirm(key)->focus.performClick()
                direction>0->to(if(focus===railSearch)rail.firstOrNull() else items.firstOrNull())
                key==KeyEvent.KEYCODE_DPAD_LEFT->to(selected)
                key==KeyEvent.KEYCODE_DPAD_RIGHT&&focus===railSearch->to(railInfo)
            }
            section>=0->when{
                key==KeyEvent.KEYCODE_DPAD_RIGHT||PadFocus.confirm(key)->{
                    if(focus!!.isSelected&&history.isEmpty()&&detailContent==null)focusContent()
                    else activate(focus)
                }
                section==0&&direction<0->to(railSearch)
                direction!=0->to(rail.getOrNull(section+direction))
            }
            index>=0->when{
                PadFocus.confirm(key)->activate(items[index])
                key==KeyEvent.KEYCODE_DPAD_LEFT->{
                    if(detailContent!=null||history.isNotEmpty()&&wide){back();focusContent()}
                    else to(selected)
                }
                index==0&&direction<0->to(pageSearch)
                direction!=0->to(items.getOrNull(index+direction))
            }
            selected!=null&&key!=KeyEvent.KEYCODE_DPAD_RIGHT&&detailContent==null&&history.isEmpty()->
                to(rail.getOrNull(rail.indexOf(selected)+direction)?:selected)
            else->focusContent()
        }
        return true
    }
    private fun sidebar():View{
        val rail=box().apply{setBackgroundColor(0xff0c1014.toInt())}
        val top=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        val field=EditText(this).apply{
            hint="Search settings"
            setSingleLine();textSize=15f
            setPadding(dp(14),0,dp(4),0)
            setText(searches.getString("DualKit",""))
        }
        top.addView(field,LinearLayout.LayoutParams(0,dp(46),1f))
        val info=ImageButton(this).apply{
            contentDescription="About"
            setImageResource(R.drawable.kit_info)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener{selectSection("About","")}
        }
        top.addView(info,dp(46),dp(48))
        railSearch=field;railInfo=info
        PadFocus.mark(info)
        rail.addView(top,-1,dp(54))
        val list=box()
        railRows=list
        val pane=ScrollView(this)
        pane.addView(list,-1,-2)
        rail.addView(pane,-1,-1)
        val selected=history.firstOrNull()?:page
        fun filter(q:String){
            list.removeAllViews()
            val root=ready()&&prefs.getString("access","")=="root"
            sections(q,Panels.lower(this)!=null,Panels.retroid(),root){key,provider->
                val active=selected==key&&provider.isEmpty()
                val line=LinearLayout(this).apply{
                    gravity=Gravity.CENTER_VERTICAL
                    minimumHeight=dp(if(resources.configuration.screenHeightDp<500)44 else 48)
                    setPadding(dp(14),dp(6),dp(7),dp(6))
                    isFocusable=true;isSelected=active
                    if(active)setBackgroundColor(0xff18334a.toInt())
                    foreground=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x365dade4),null,android.graphics.drawable.ColorDrawable(Color.WHITE))
                    setOnClickListener{selectSection(key,provider)}
                }
                val icon=ImageView(this).apply{
                    setImageResource(selectedIcon(key))
                    if(active)setColorFilter(accent)
                }
                line.addView(icon,LinearLayout.LayoutParams(dp(20),dp(20)).apply{marginEnd=dp(11)})
                val title=box()
                title.addView(text(provider.ifEmpty{key},15,if(active)accent else Color.WHITE))
                if(provider.isNotEmpty()){
                    val (label,tint)=providerSummary(provider)
                    title.addView(text(label,14,tint))
                }
                line.addView(title,LinearLayout.LayoutParams(0,-2,1f))
                PadFocus.mark(line)
                list.addView(line,-1,-2)
                if(active)line.post{line.requestRectangleOnScreen(android.graphics.Rect(0,0,line.width,line.height),true)}
            }
            if(list.childCount==0)list.addView(text("No matching settings",14,optional).apply{setPadding(dp(14),dp(12),0,0)})
        }
        field.addTextChangedListener(object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun afterTextChanged(s:Editable?){
                val term=s.toString()
                searches.putString("DualKit",term)
                filter(term)
            }
        })
        filter(field.text.toString())
        return rail
    }
    private fun selectSection(name:String,provider:String){
        remember();hideKeys()
        detailContent=null;history.clear()
        locateProvider=provider
        page=name;query=searches.getString(page,"")
        if(provider.isNotEmpty())positions.remove(name)
        render()
    }
    private fun render(){
        railRows=null;railSearch=null;railInfo=null;pageSearch=null
        if(wide){
            if(page=="DualKit"){page="Setup";query=""}
            history.removeAll{it=="DualKit"}
        }else if(page!="DualKit"&&history.firstOrNull()!="DualKit")history.add(0,"DualKit")
        val outer=LinearLayout(this).apply{
            setBackgroundColor(Color.BLACK)
            isFocusableInTouchMode=true
        }
        if(wide){
            val width=(resources.configuration.screenWidthDp*.36f).toInt().coerceIn(211,278)
            outer.addView(sidebar(),dp(width),-1)
        }
        val root=box()
        root.setBackgroundColor(Color.BLACK)
        outer.addView(root,LinearLayout.LayoutParams(0,-1,1f))
        outer.setOnApplyWindowInsetsListener{v,w->
            val i=w.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(i.left,i.top,i.right,i.bottom);w
        }
        val toolbar=Toolbar(this)
        toolbar.title=if(detailContent!=null)detailTitle else page;toolbar.setTitleTextColor(Color.WHITE)
        if(detailContent!=null||history.isNotEmpty()){
            toolbar.setNavigationIcon(helium314.keyboard.latin.R.drawable.back)
            toolbar.navigationContentDescription="Back"
            toolbar.setNavigationOnClickListener{back()}
        }
        val header=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        header.addView(toolbar,LinearLayout.LayoutParams(0,-1,1f))
        root.addView(header,-1,dp(54))
        scroll=ScrollView(this);rows=box();scroll.addView(rows,-1,-2)
        detailContent?.let { content ->
            renderedPage=""
            liveSwitches.clear()
            root.addView(scroll,-1,-1)
            setContentView(outer)
            content()
            return
        }
        if(page=="DualKit"||page=="App preferences"){
            val search=EditText(this).apply{
                hint=if(page=="DualKit")"Search settings" else "Find an app"
                setSingleLine();setText(query);textSize=16f
                setPadding(dp(22),dp(8),dp(20),dp(8))
                addTextChangedListener(object:TextWatcher{
                    override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
                    override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
                    override fun afterTextChanged(s:Editable?){query=s.toString();populate()}
                })
            }
            pageSearch=search
            if(page=="DualKit"){
                header.addView(search,LinearLayout.LayoutParams(0,dp(44),1.25f))
                header.addView(ImageButton(this).apply{
                    contentDescription="About"
                    setImageResource(R.drawable.kit_info)
                    setBackgroundColor(Color.TRANSPARENT)
                    setOnClickListener{open("About")}
                },dp(52),dp(48))
            }else root.addView(search,-1,dp(48))
        }
        root.addView(scroll,-1,-1)
        renderedPage=page
        setContentView(outer);populate()
        if(page=="Setup"&&locateProvider.isNotEmpty()){
            val match=rows.findViewWithTag<View>(locateProvider)?:rows.getChildAt(0)
            locateProvider=""
            match?.post{
                if(match.isAttachedToWindow){
                    match.requestRectangleOnScreen(android.graphics.Rect(0,0,match.width,match.height),true)
                    match.foreground=android.graphics.drawable.ColorDrawable(0x354eaaff)
                    match.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED)
                    match.postDelayed({match.foreground=null},1800)
                }
            }
        }
        val offset=positions.getInt(page)
        if(offset>0)scroll.apply { post{scrollTo(0,offset)} }
    }
    private fun installed(pkg:String)=runCatching{packageManager.getApplicationInfo(pkg,0)}.isSuccess
    private fun manager(pkg:String,uri:String){
        launch(packageManager.getLaunchIntentForPackage(pkg)?:Intent(Intent.ACTION_VIEW,Uri.parse(uri)))
    }
    private fun setup(){
        val dual=Panels.lower(this)!=null
        val overlay=Settings.canDrawOverlays(this)
        if(dual){
            toggle("Dual-screen controls","enabled","",true){
                SwipeService.connected?.configureVolume()
                if(it)Access.resume(this) else Access.stop(this)
                remember();render();refreshConnection()
            }
            if(enabled()){
                if(!overlay)action("Allow display over apps","Turn this on for DualKit before connecting."){
                    launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))
                }
                providers(overlay)
                if(overlay)status("Display over apps","Allowed")
                if(SwipeService.connected!=null)status("Swipe gestures","On")
                else action("Enable Accessibility","Select DualKit in Android Accessibility and turn on the service for swipes and volume buttons."){
                    launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }else hint("Turn on dual-screen controls to reconnect. You can still use the keyboard.")
        }else hint("Android hasn’t detected a second built-in display. You can still use the keyboard.")
        val ime=getSystemService(InputMethodManager::class.java)!!
        when{
            selected()->status("Keyboard","DualKit")
            ime.enabledInputMethodList.any{it.packageName==packageName}->action("Select DualKit","Choose DualKit in the keyboard picker."){ime.showInputMethodPicker()}
            else->action("Enable DualKit keyboard","Turn on DualKit in Android’s keyboard list, then return here to select it."){launch(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))}
        }
    }
    private val magisk="com.topjohnwu.magisk"
    private val shizuku="moe.shizuku.privileged.api"
    private fun providerState(name:String):Provider{
        val method=if(ready())prefs.getString("access","") else ""
        val root=method=="root"
        val shell=method=="shell"
        if(name=="Shizuku"){
            val running=runCatching{Shizuku.pingBinder()}.getOrDefault(false)
            val allowed=running&&runCatching{Shizuku.checkSelfPermission()==0}.getOrDefault(false)
            return SetupPolicy.shizuku(shell,root,installed(shizuku),running,allowed)
        }
        val supported=Build.SUPPORTED_ABIS.firstOrNull()=="arm64-v8a"&&android.os.Process.myUid()<100000
        val paths=System.getenv("PATH").orEmpty().split(':').filter{it.startsWith("/")}
        val managerInstalled=installed(magisk)
        val binary=paths.any{java.io.File(it,"su").canExecute()} &&
            (managerInstalled||paths.any{java.io.File(it,"magisk").canExecute()})
        return SetupPolicy.magisk(root,supported,managerInstalled,binary)
    }
    private fun providerSummary(name:String):Pair<String,Int>{
        if(Panels.lower(this)==null)return "No second screen" to optional
        if(!enabled())return "Controls paused" to optional
        if(!Settings.canDrawOverlays(this))return "Allow overlays" to attention
        return when(providerState(name)){
            Provider.CONNECTED->"Connected" to good
            Provider.OPTIONAL->"Not needed" to optional
            Provider.MISSING->if(name=="Shizuku")"Not installed" to attention else "Not detected" to optional
            Provider.STOPPED->if(name=="Shizuku")"Stopped" to attention else "Check root" to attention
            Provider.AUTHORIZE->"Allow access" to attention
            Provider.READY->"Ready to connect" to accent
            Provider.UNSUPPORTED->"Unsupported" to optional
        }
    }
    private fun providers(overlay:Boolean){
        val m=providerState("Magisk")
        val sh=providerState("Shizuku")
        val root=m==Provider.CONNECTED
        val shell=sh==Provider.CONNECTED
        fun mark(name:String){rows.getChildAt(rows.childCount-1)?.tag=name}
        if(!overlay){
            rows.getChildAt(rows.childCount-1)?.tag=locateProvider
            return
        }
        if(root){
            status("Magisk","Connected");mark("Magisk")
            status("Shizuku","Not needed",optional);mark("Shizuku")
            return
        }
        if(shell){
            status("Shizuku","Connected");mark("Shizuku")
            if(!Panels.retroid()){
                status("Magisk","Not needed",optional);mark("Magisk")
                return
            }
            hint("Only stick and trigger tuning and the true-black theme need root.")
        }else{
            hint("Use Shizuku without root, or Magisk if your device is already rooted.")
            when(sh){
                Provider.MISSING->action("Get Shizuku","Open the official site, install Shizuku and start it with Wireless debugging."){
                    manager(shizuku,"https://shizuku.rikka.app/download/")
                }
                Provider.STOPPED->action("Start Shizuku","Open Shizuku, pair with Wireless debugging and tap Start. Then return here."){
                    manager(shizuku,"https://shizuku.rikka.app/guide/setup/")
                }
                Provider.AUTHORIZE,Provider.READY->action("Connect with Shizuku",if(sh==Provider.READY)"Shizuku is running." else "Shizuku is running. Tap here and allow DualKit when asked."){
                    Access.bind(this);refreshConnection()
                }
                else->Unit
            }
            mark("Shizuku")
        }
        when(m){
            Provider.AUTHORIZE->action("Connect with Magisk","Tap here and grant root access. If denied, open Magisk → Superuser and enable DualKit, then retry."){
                Access.root(this,true);refreshConnection()
            }
            Provider.STOPPED->action("Check Magisk","The manager is installed. Open Magisk and check Installed, then enable DualKit under Superuser."){
                manager(magisk,"https://topjohnwu.github.io/Magisk/install.html")
            }
            Provider.MISSING->action("Magisk setup guide","Magisk wasn’t detected. Rooting requires an unlocked bootloader and can erase data. Tap for the official guide."){
                launch(Intent(Intent.ACTION_VIEW,Uri.parse("https://topjohnwu.github.io/Magisk/install.html")))
            }
            Provider.UNSUPPORTED->hint("Magisk controls require the primary Android user on an ARM64 device.")
            else->Unit
        }
        mark("Magisk")
    }
    private var refreshId=0
    private fun refreshConnection(){
        val id=++refreshId
        val before=connection() to prefs.getString("access","")
        fun check(remaining:Int){
            window.decorView.postDelayed({
                if(id==refreshId&&!isDestroyed&&!isFinishing&&hasWindowFocus()){
                    if(before!=(connection() to prefs.getString("access",""))){remember();render();refreshConnection()}
                    else if(remaining>0)check(remaining-1)
                }
            },500)
        }
        check(20)
    }
    private data class AppRow(val pkg:String,val title:String,val icon:android.graphics.drawable.Drawable?)
    private val apps by lazy {
        packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
            .distinctBy{it.activityInfo.packageName}.filter{it.activityInfo.packageName!=packageName}
            .map{AppRow(it.activityInfo.packageName,it.loadLabel(packageManager).toString(),runCatching{it.loadIcon(packageManager)}.getOrNull())}
            .sortedBy{it.title.lowercase()}
    }
    private fun populate(){
        liveSwitches.clear();rows.removeAllViews();scroll.scrollTo(0,0)
        val root=ready()&&prefs.getString("access","")=="root"
        val pad=Panels.retroid()
        val dual=Panels.lower(this)!=null
        val rotation=listOf("Use Android settings","Lock landscape","Allow rotation")
        when(page){
            "Setup"->setup()
            "DualKit"->{
                sections(query,dual,pad,root,::homeItem)
                if(rows.childCount==0)rows.addView(text("No matching settings",16,Color.LTGRAY).apply{setPadding(dp(22),dp(20),0,0)})
            }
            "Multitasking"->{
                toggle("Swipe anywhere along the bottom","wide","When off, swipe from the handle.")
                toggle("Animate window moves","motion")
                action("Recenter handle"){prefs.edit().remove("x").apply();Lower.running?.remountEdge()}
                if(ready())action("Open switcher"){Lower.running?.show()}
            }
            "Displays"->{
                if(root&&pad)toggle("True black system theme","black","",false){Access.change(this,SettingPolicy.Change.THEME)}
                toggle("Link screen brightness","lightLinked")
                toggle("Brightness gesture on top screen","lightTop")
                toggle("Brightness gesture on bottom screen","lightBottom")
                pick("Brightness bar timeout","linger",listOf("1 second","2.5 seconds","5 seconds"),listOf(1000,2500,5000),2500)
                pick("Top rotation","rotate0",rotation);pick("Bottom rotation","rotate1",rotation)
            }
            "Keyboard & trackpad"->{
                val fixed=pinnedBySystem()
                if(!selected())hint("Select DualKit as your keyboard in Setup.")
                else if(dual&&!ready())hint("Connect in Setup to use the trackpad.")
                if(dual&&fixed)hint("Android controls keyboard placement. Choose Auto display in Retroid’s IME Pin Mode to let DualKit move the keyboard.")
                else if(dual)toggle("Pin keyboard below","below","When off, the keyboard follows the active text field.",true,layout)
                navigate("Typing and languages","Layouts, suggestions, voice input and toolbar"){launch(Intent(this,helium314.keyboard.settings.SettingsActivity::class.java))}
                if(dual&&ready()&&selected())action("Open trackpad"){trackpad()}
            }
            "Audio"->toggle("Follow media volume","speakers","Tap a screen, then use the volume buttons. Works with speakers and compatible headphones. The Call meter adjusts voice chat.")
            "Controllers"->{
                if(pad&&root)toggle("Controller filter","filter","Apply tuning to games. Center both sticks before enabling.",false){
                    Access.change(this,SettingPolicy.Change.FILTER);remember();render()
                }
                navigate("Sticks and triggers",when{
                    pad&&root&&prefs.getBoolean("filter",false)->"Edit response curves, deadzones and calibration."
                    pad&&root->"Preview only. Turn on Controller filter to apply tuning."
                    else->"Preview only. Applying tuning requires Magisk and a supported controller."
                }){launch(Intent(this,org.duo.controls.Controls::class.java))}
                if(pad&&dual&&Build.VERSION.SDK_INT>=34){
                    toggle("Controller pointer","duoPointer","Turn off the built-in mouse. Hold L3 + R3 for three seconds to toggle. Move past the hinge to cross screens.")
                    pick("Pointer speed","speed",listOf("Slow","Normal","Fast","Very fast"),listOf(65,100,135,175),100)
                }
            }
            "App preferences"->{
                apps.filter{it.title.contains(query.trim(),true)||it.pkg.contains(query.trim(),true)}.forEach{(pkg,name,icon)->
                    val custom=listOf("screen","rotation","keys","light").filter{Rules.value(this,it,pkg)!=0}
                    val labels=mapOf("screen" to "Screen","rotation" to "Rotation","keys" to "Keyboard","light" to "Brightness")
                    val items=custom.mapNotNull{labels[it]}.toMutableList()
                    if(pkg=="com.google.android.youtube"&&prefs.getBoolean("youtubeLandscape",false))items.add("Landscape layout")
                    navigate(name,items.joinToString(" · "),icon){target=pkg;open(name+" preferences")}
                }
                if(rows.childCount==0)hint("No matching apps")
            }
            "Backups"->{
                action("Export settings","Save display, gesture and application preferences."){document(true)}
                action("Restore settings"){document(false)}
            }
            "About"->{
                navigate("Diagnostics"){
                    val detail=Build.MODEL+" · Android "+Build.VERSION.RELEASE+"\nSecondary display "+(Panels.lower(this)?.displayId?:"unavailable")+"\nGesture service "+(SwipeService.connected!=null)+"\nTask service "+Access.active()
                    detail("Diagnostics"){
                        hint(detail)
                        action("Share"){launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,detail),null))}
                    }
                }
                rows.addView(text("DualKit "+BuildConfig.VERSION_NAME,18,Color.WHITE).apply{setPadding(dp(23),dp(12),0,dp(12))})
                action("Source code","Open DualKit on GitHub."){launch(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/DeathKhan/DualKit")))}
                navigate("Open-source licenses","DualKit and HeliBoard · GNU GPL v3"){open("Licenses")}
            }
            "Licenses"->for(file in listOf("LICENSE","LICENSE-Apache-2.0","LICENSE-CC-BY-SA-4.0","HeliBoard.md")){
                navigate(file){detail(file){hint(assets.open("kit/$file").bufferedReader().use{it.readText()})}}
            }
            else->{
                if(target=="com.google.android.youtube")toggle("Landscape layout","youtubeLandscape","Keep recommendations beside the video in landscape.",false)
                pick("Preferred screen",Rules.key("screen",target),listOf("Follow Android","Top on next launch","Bottom on next launch"))
                pick("Rotation",Rules.key("rotation",target),listOf("Use display setting","Landscape","Auto-rotate"))
                if(pinnedBySystem())hint("Android controls keyboard placement. Choose Auto display in Retroid’s IME Pin Mode for per-app placement.")
                else pick("Keyboard",Rules.key("keys",target),listOf(if(layout.getBoolean("below",true))"Default · Bottom" else "Default · Follow","Bottom","Follow"))
                pick("Brightness",Rules.key("light",target),listOf(if(prefs.getBoolean("lightLinked",true))"Default · Linked" else "Default · Independent","Linked","Independent"))
                val overrides=listOf("screen","rotation","keys","light").map { Rules.key(it,target) }
                val youtube=target=="com.google.android.youtube"
                if(overrides.any{prefs.getInt(it,0)!=0}||youtube&&prefs.getBoolean("youtubeLandscape",false)){
                    action("Reset app preferences"){
                        confirm("Reset these preferences?", "Only "+page.removeSuffix(" preferences")+" will return to the defaults.", "Reset"){
                                val e=prefs.edit()
                                if(youtube)e.remove("youtubeLandscape")
                                overrides.forEach{e.remove(it)}
                                e.apply();Lower.running?.updateWatchLayout()
                        }
                    }
                }
            }
        }
        if(page in listOf("Multitasking","Displays","Audio","Controllers")&&dual&&!ready())
            hint("Changes are saved. Open Setup from the main screen to connect.")
    }
    private fun document(save:Boolean){
        val i=Intent(if(save)Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
        if(save)i.putExtra(Intent.EXTRA_TITLE,"DualKit.json")
        startActivityForResult(i,if(save)1 else 2)
    }
    override fun onActivityResult(code:Int,result:Int,data:Intent?){
        super.onActivityResult(code,result,data)
        if(result!=RESULT_OK)return
        val uri=data?.data?:return

        fun allowed(k:String)=SettingPolicy.portable(k)
        try{
            if(code==1){
                val obj=JSONObject(prefs.all.filterKeys(::allowed)).put("below",layout.getBoolean("below",true))
                contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use{it.write(obj.toString())}
            }else{
                val bytes=contentResolver.openInputStream(uri)!!.use{it.readNBytes(262145)}
                require(bytes.size<=262144)
                val obj=JSONObject(String(bytes,Charsets.UTF_8))
                val data=obj.keys().asSequence().associateWith{obj.get(it)}
                require(SettingPolicy.valid(data))
                confirm("Restore settings?", "This replaces display, gesture, audio, pointer, keyboard placement and app preferences. Controller calibration and permissions stay unchanged.", "Restore"){
                        val e=prefs.edit()
                        prefs.all.keys.filter(::allowed).forEach{e.remove(it)}
                        for((k,v) in data)if(k!="below"){
                            if(v is Boolean)e.putBoolean(k,v) else e.putInt(k,v as Int)
                        }
                        e.apply()
                        layout.edit().putBoolean("below",data["below"] as Boolean).apply()
                        if(!prefs.getBoolean("duoPointer",true))SwipeService.connected?.pointer?.stop()
                        Lower.running?.remountEdge();Lower.running?.updateWatchLayout();SwipeService.connected?.configureVolume()
                        Access.note(this,"Settings restored")
                }
                return
            }
            Access.note(this,"Settings saved")
        }catch(e:Exception){Access.note(this,if(code==1)"Couldn’t save the backup." else "Invalid or unreadable backup. Your settings are unchanged.")}
    }
}
