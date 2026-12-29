package org.duo.lower;

/** A manager APK alone is not proof of root or of an active Shizuku service. */
final class SetupPolicy {
    enum Provider { CONNECTED, OPTIONAL, MISSING, STOPPED, AUTHORIZE, READY, UNSUPPORTED }
    static String searchProvider(String query){
        String q=query.trim().toLowerCase(java.util.Locale.ROOT);
        if(q.length()<2)return "";
        if("shizuku".startsWith(q)||q.contains("shizuku"))return "Shizuku";
        if("magisk".startsWith(q)||q.contains("magisk")||q.equals("root"))return "Magisk";
        return "";
    }
    static Provider magisk(boolean connected,boolean supported,boolean manager,boolean binary){
        if(connected)return Provider.CONNECTED;
        if(!supported)return Provider.UNSUPPORTED;
        if(binary)return Provider.AUTHORIZE;
        return manager?Provider.STOPPED:Provider.MISSING;
    }
    static Provider shizuku(boolean connected,boolean hasRoot,boolean installed,boolean running,boolean authorized){
        if(connected)return Provider.CONNECTED;
        if(hasRoot)return Provider.OPTIONAL;
        if(!running)return installed?Provider.STOPPED:Provider.MISSING;
        return authorized?Provider.READY:Provider.AUTHORIZE;
    }
}
