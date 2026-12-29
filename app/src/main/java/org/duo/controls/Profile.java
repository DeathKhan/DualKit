package org.duo.controls;

import java.io.*;
import java.nio.file.Files;
import java.util.*;

final class Profile {
    static class Channel {
        int curve=100,dead=0,full=100;
        int[] range={10000,10000,10000,10000};
        boolean measured(){for(int n:range)if(n!=10000)return true;return false;}
        float response(float r){
            float t=Math.min(1,Math.max(0,(100*r-dead)/(full-dead))),d=t-.5f,v=curve*.01f;
            return t+(v>=1?(v-1)*(4*d*d*d-d):2*(1-v)*(t*t*t-t));
        }
        String encode(boolean stick){
            String s=curve+" "+dead+" "+full;
            if(stick)for(int n:range)s+=" "+n;
            return s;
        }
    }
    final Channel[] channels={new Channel(),new Channel(),new Channel(),new Channel()};
    boolean enabled=true;
    private int nonce;
    private final File base;
    Profile(File dir){
        base=dir;
        try{
            String[] a=read("saved").trim().split(" ");
            int k=1;enabled=a[0].equals("1");
            for(int i=0;i<4;i++){
                Channel c=channels[i];
                c.curve=Integer.parseInt(a[k++]);c.dead=Integer.parseInt(a[k++]);c.full=Integer.parseInt(a[k++]);
                if(c.curve<50||c.curve>200||c.dead<0||c.dead>40||c.full>100||c.full<=c.dead||i<2&&c.full<50)throw new IOException();
                if(i<2)for(int j=0;j<4;j++){
                    int n=Integer.parseInt(a[k++]);if(n<6000||n>10000)throw new IOException();c.range[j]=n;
                }
            }
        }catch(Exception invalid){
            enabled=true;
            for(int i=0;i<4;i++)channels[i]=new Channel();
        }
    }
    private String read(String name)throws IOException{return new String(Files.readAllBytes(new File(base,name).toPath()));}
    private void write(String name,String text)throws IOException{
        File tmp=new File(base,name+".tmp");
        Files.write(tmp.toPath(),(text+"\n").getBytes());
        if(!tmp.renameTo(new File(base,name)))throw new IOException();
    }
    void measure(int stick,long end)throws IOException{
        if(stick<0)Files.deleteIfExists(new File(base,"measure").toPath());
        else write("measure",stick+" "+end);
    }
    void send()throws IOException{
        String saved="",stock="";
        for(int i=0;i<4;i++){
            saved+=" "+channels[i].encode(i<2);stock+=" "+new Channel().encode(i<2);
        }
        nonce=1+new Random().nextInt(Integer.MAX_VALUE-1);
        write("saved",(enabled?"1":"0")+saved);
        new File(base,"profile.reply").createNewFile();
        write("profile",nonce+(enabled?saved:stock));
    }
    String status(){
        try{
            String[] r=read("profile.reply").trim().split(" ");
            if(r.length==2&&r[0].equals(""+nonce))return r[1];
        }catch(IOException ignored){}
        return "";
    }
}
