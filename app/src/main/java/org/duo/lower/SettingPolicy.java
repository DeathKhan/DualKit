package org.duo.lower;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The portable subset. Never import permission state or device-specific services. */
final class SettingPolicy {
    private static final Set<String> FLAGS=Set.of("wide","speakers","lightLinked","lightTop",
        "lightBottom","duoPointer","motion","youtubeLandscape","below");
    private static final Set<String> CHOICES=Set.of("speed","linger","rotate0","rotate1");
    private static final Pattern RULE=Pattern.compile("rule[.](screen|rotation|light|keys)[.][A-Za-z][A-Za-z0-9_]*(?:[.][A-Za-z][A-Za-z0-9_]*)*");
    static boolean portable(String key){
        return FLAGS.contains(key)||CHOICES.contains(key)||RULE.matcher(key).matches();
    }
    static boolean valid(Map<String,?> data){
        // Every backup since 0.1.0 contains the keyboard placement flag.
        if(!(data.get("below") instanceof Boolean))return false;
        for(Map.Entry<String,?> item:data.entrySet()){
            String k=item.getKey();
            Object v=item.getValue();
            if(!portable(k))return false;
            if(FLAGS.contains(k)){
                if(!(v instanceof Boolean))return false;
            }else{
                if(!(v instanceof Integer))return false;
                int n=(Integer)v;
                if(k.equals("speed")){if(n!=65&&n!=100&&n!=135&&n!=175)return false;}
                else if(k.equals("linger")){if(n!=1000&&n!=2500&&n!=5000)return false;}
                else if(n<0||n>2)return false;
            }
        }
        return true;
    }
    static boolean resolve(int override,boolean global){return override==0?global:override==1;}
    static int choice(boolean value){return value?1:2;}
    // An overlay change may recreate the activity before the binder arrives.
    static final class StartGate {
        private Object pending;
        synchronized Object begin(){
            if(pending!=null)return null;
            return pending=new Object();
        }
        synchronized boolean finish(Object ticket){
            if(ticket==null||ticket!=pending)return false;
            pending=null;
            return true;
        }
        synchronized void cancel(){pending=null;}
    }
    enum Change { START, STOP, THEME, FILTER;
        boolean bridge(){return this==START||this==STOP;}
        boolean filter(){return bridge()||this==FILTER;}
        boolean theme(){return bridge()||this==THEME;}
    }
}
