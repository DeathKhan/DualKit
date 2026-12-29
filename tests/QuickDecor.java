public class QuickDecor {
public static void main(String[] args)throws Exception{
    Class<?> api=Class.forName("android.view.IWindowManager");
    Object w=Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowManagerService").invoke(null);
    api.getMethod("setShouldShowSystemDecors",int.class,boolean.class).invoke(w,2,true);
    System.out.println(api.getMethod("shouldShowSystemDecors",int.class).invoke(w,2));
}}
