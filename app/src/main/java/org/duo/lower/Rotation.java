package org.duo.lower;
import java.util.*;
import java.io.*;

final class Rotation {
    private final Map<Integer,String> prior=new HashMap<>(),last=new HashMap<>();
    private String command(int id,String... action)throws IOException{
        List<String> cmd=new ArrayList<>(Arrays.asList("/system/bin/cmd","window","user-rotation","-d",Integer.toString(id)));
        Collections.addAll(cmd,action);
        Process p=new ProcessBuilder(cmd).redirectErrorStream(true).start();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(p.getInputStream()))){
            String answer=in.readLine();
            if(p.waitFor()!=0)throw new IOException();
            return answer==null?"":answer.trim();
        }catch(InterruptedException e){throw new IOException(e);}
    }
    synchronized void apply(int id,int mode,int landscape)throws IOException{
        if(mode==0&&!prior.containsKey(id))return;
        String want=mode==0?prior.get(id):mode==1?"lock "+landscape:"free";
        if(want.equals(last.get(id))&&mode!=0)return;
        if(!prior.containsKey(id)){
            String saved=command(id);
            if(!saved.matches("free|lock [0-3]"))return;
            prior.put(id,saved);
        }
        command(id,want.split(" "));last.put(id,want);
        if(mode==0){prior.remove(id);last.remove(id);}
    }
}
