package org.duo.lower;
import java.util.*;
import static org.duo.lower.SetupPolicy.*;
import static org.duo.lower.SetupPolicy.Provider.*;
import static org.duo.lower.SettingPolicy.*;

public final class SettingsTest {
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    public static void main(String[] args){
        for(String query:new String[]{"shi","ShIzUkU"," shizuku ","Shizuku setup"})
            check(searchProvider(query).equals("Shizuku"),"Shizuku should not resolve to the active root connection");
        for(String query:new String[]{"mag","Magisk","root"})
            check(searchProvider(query).equals("Magisk"),"Magisk search");
        for(String query:new String[]{"","s","screen","setup","rotation"})
            check(searchProvider(query).isEmpty(),"ordinary settings search");
        check(magisk(true,true,false,false)==CONNECTED,"hidden Magisk with live root");
        check(magisk(false,true,true,false)==STOPPED,"manager alone");
        check(magisk(false,true,false,true)==AUTHORIZE,"root prompt required");
        check(magisk(false,true,false,false)==MISSING,"no root detected");
        check(magisk(false,false,true,true)==UNSUPPORTED,"unsupported architecture");
        check(shizuku(false,true,false,false,false)==OPTIONAL,"no second setup with root");
        check(shizuku(true,false,true,true,true)==CONNECTED,"Shizuku connected");
        check(shizuku(false,false,false,false,false)==MISSING,"install Shizuku");
        check(shizuku(false,false,true,false,true)==STOPPED,"stale grant");
        check(shizuku(false,false,true,true,false)==AUTHORIZE,"permission needed");
        check(shizuku(false,false,true,true,true)==READY,"bind service");
        System.out.println("Magisk and Shizuku setup states passed");
        StartGate gate=new StartGate();
        Object first=gate.begin();
        check(first!=null&&gate.begin()==null,"duplicate startup");
        gate.cancel();
        Object second=gate.begin();
        check(second!=null&&!gate.finish(first)&&gate.begin()==null,"late callback after pause");
        check(gate.finish(second)&&gate.begin()!=null,"retry after failure");
        check(!valid(Map.of()),"empty object would erase preferences");
        check(!valid(Map.of("wide",true)),"incomplete backup");
        Map<String,Object> old=new HashMap<>();
        old.put("below",false);
        check(valid(old),"minimal legacy backup");
        for(String key:List.of("enabled","access","filter","black","setup","rule.bad.name","rule.screen.","rule.keys...","x"))
            check(!valid(Map.of("below",true,key,1)),key);
        for(Object value:List.of("100",100.0,100.9,101,-1,0,200,true))
            check(!valid(Map.of("below",false,"speed",value)),"speed "+value);
        for(int n:List.of(65,100,135,175))check(valid(Map.of("below",true,"speed",n)),"speed "+n);
        for(int n:List.of(1000,2500,5000))check(valid(Map.of("below",true,"linger",n)),"linger "+n);
        check(!valid(Map.of("below",true,"linger",3333)),"unselectable duration");
        check(!valid(Map.of("below",0)),"wrong type");
        for(String key:List.of("screen","keys","rotation","light")){
            String k="rule."+key+".org.example.game_2";
            for(int n=-1;n<=3;n++)check(valid(Map.of("below",true,k,n))==(n>=0&&n<=2),k+n);
        }
        for(boolean global:new boolean[]{false,true}){
            check(resolve(0,global)==global,"inherit");
            for(boolean v:new boolean[]{false,true})check(resolve(choice(v),global)==v,"override");
        }
        check(Change.THEME.theme()&&!Change.THEME.bridge()&&!Change.THEME.filter(),"theme restarts input");
        check(Change.FILTER.filter()&&!Change.FILTER.bridge()&&!Change.FILTER.theme(),"filter restarts displays");
        for(Change c:List.of(Change.START,Change.STOP))check(c.bridge()&&c.filter()&&c.theme(),"master "+c);
        System.out.println("Backup validation, app overrides and independent service changes passed");
    }
}
