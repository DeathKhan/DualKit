package org.duo.controls;
import android.graphics.*;
import android.view.View;
final class Graph extends View{
    final Controls app;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path line=new Path();
    float value;
    Graph(Controls a){super(a);app=a;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    void stroke(int color,float width){
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width*getResources().getDisplayMetrics().density);
        p.setStrokeCap(Paint.Cap.ROUND);p.setColor(color);
    }
    void label(Canvas c,String s,float x,float y,Paint.Align align){
        p.setStyle(Paint.Style.FILL);p.setTextAlign(align);p.setColor(Controls.MUTED);p.setTextSize(app.dp(11));
        c.drawText(s,x,y,p);
    }
    @Override protected void onDraw(Canvas c){
        Profile.Channel ch=app.measuring?app.original:app.current();
        float l=app.dp(7),r=getWidth()-l,t=app.dp(9),b=getHeight()-app.dp(28),h=b-t,w=r-l;
        if(h<=0||w<=0)return;
        p.setColor(0x19a9d9ff);p.setStyle(Paint.Style.FILL);
        c.drawRect(l,t,l+w*ch.dead/100f,b,p);
        stroke(0xff283230,1);
        for(int i=0;i<5;i++){
            float x=l+w*i/4,y=t+h*i/4;
            c.drawLine(x,t,x,b,p);c.drawLine(l,y,r,y,p);
        }
        stroke(0xff65716e,1);c.drawLine(l,b,r,t,p);
        line.reset();line.moveTo(l,b);
        for(int i=1;i<=200;i++)line.lineTo(l+w*i/200,b-h*ch.response(i/200f));
        stroke(Controls.ACCENT,2.3f);c.drawPath(line,p);
        if(value>.001f&&(app.measuring||app.profile.enabled)){
            float lo=0,hi=1;
            for(int i=0;i<16;i++){float mid=(lo+hi)/2;if(ch.response(mid)<value)lo=mid;else hi=mid;}
            float x=l+w*hi,y=b-h*value;
            stroke(0x9871ebca,1);c.drawLine(x,b,x,y,p);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);c.drawCircle(x,y,app.dp(4),p);
        }
        label(c,"0%",l,b+app.dp(20),Paint.Align.LEFT);
        label(c,app.tab<2?"Stick travel":"Trigger pull",(r+l)/2,b+app.dp(20),Paint.Align.CENTER);
        label(c,"100%",r,b+app.dp(20),Paint.Align.RIGHT);
    }
}
