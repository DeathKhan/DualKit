package org.duo.lower;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** WindowManager lists visible windows front to back. */
final class PanelWindows {
    final Set<String> owners=new HashSet<>();
    boolean blocked,competing;
    static PanelWindows read(BufferedReader lines,int display)throws IOException{
        PanelWindows result=new PanelWindows();
        boolean lower=false,ourPanel=false;
        String pkg=null;
        for(String line;(line=lines.readLine())!=null;){
            String field=line.trim();
            if(field.startsWith("Window #")){lower=false;pkg=null;}
            else if(field.startsWith("mDisplayId="))lower=field.startsWith("mDisplayId="+display+" ");
            else if(field.startsWith("pfl=")&&field.contains("HIDE_NON_SYSTEM_OVERLAY_WINDOWS"))
                result.blocked=true;
            else if(lower&&field.startsWith("mOwnerUid=")){
                int pos=field.indexOf(" package=");
                if(pos>=0)pkg=field.substring(pos+9).split(" ",2)[0];
            }else if(lower&&pkg!=null&&field.startsWith("mAttrs=")&&
                    (field.contains(" ty=PRESENTATION ")||field.contains(" ty=PRIVATE_PRESENTATION "))){
                result.owners.add(pkg);
                if(pkg.equals("org.dualkit.app"))ourPanel=true;
                else if(!ourPanel)result.competing=true;
            }
        }
        return result;
    }
    boolean needsOverlay(){return competing&&!blocked;}
}
