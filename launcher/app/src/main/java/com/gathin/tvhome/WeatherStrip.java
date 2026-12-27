package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import java.util.ArrayList;
import java.util.Locale;

/** Responsive, passive weather shelf. Draws native graphics; no images or extra permissions. */
public final class WeatherStrip extends View {
    static final class Hour {
        final String time; final double temp; final int code; final boolean day;
        Hour(String time,double temp,int code,boolean day){this.time=time;this.temp=temp;this.code=code;this.day=day;}
    }
    static final class Report {
        final String city,sky; final double temp,high,low; final int code; final boolean day; final ArrayList<Hour> hours;
        Report(String city,String sky,double temp,double high,double low,int code,boolean day,ArrayList<Hour> hours){
            this.city=city;this.sky=sky;this.temp=temp;this.high=high;this.low=low;this.code=code;this.day=day;this.hours=hours;
        }
    }
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface normal=Typeface.create("sans-serif",Typeface.NORMAL);
    private final Typeface medium=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private Report report; private boolean stale,offline;
    private LinearGradient background;
    public WeatherStrip(Context c, AttributeSet attrs){super(c,attrs);setFocusable(false);}
    void update(Report r,boolean old,boolean error){report=r;stale=old;offline=error;invalidate();}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){
        background=w>0&&h>0?new LinearGradient(0,0,w,h,0xDE152B4A,0xDE452A62,Shader.TileMode.CLAMP):null;
    }
    private float dp(float n){return n*getResources().getDisplayMetrics().density;}
    private String deg(double n){return String.format(Locale.getDefault(),"%.1f°",n);}
    private void text(Canvas c,String s,float x,float mid,float size,int color,Paint.Align align,float max,boolean bold){
        p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextAlign(align);p.setTypeface(bold?medium:normal);
        p.setTextSize(size);float measured=p.measureText(s);
        if(measured>max&&max>0)p.setTextSize(Math.max(dp(9),size*max/measured));
        Paint.FontMetrics f=p.getFontMetrics();c.drawText(s,x,mid-(f.ascent+f.descent)/2,p);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
        float radius=dp(16),pad=dp(15);RectF rect=new RectF(dp(1),dp(1),w-dp(1),h-dp(1));
        p.setStyle(Paint.Style.FILL);p.setShader(background);c.drawRoundRect(rect,radius,radius,p);p.setShader(null);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(0x66D2C9FF);c.drawRoundRect(rect,radius,radius,p);p.setStyle(Paint.Style.FILL);
        if(report==null){
            if(offline)text(c,getResources().getString(R.string.hw_offline),w/2,h/2,dp(19),Color.WHITE,Paint.Align.CENTER,w-2*pad,false);
            return;
        }
        Report r=report;
        // The header and forecast share all the available height; the columns stretch across the complete dock width.
        float split=h*.46f;
        float icon=Math.min(dp(45),split*.82f);float x=pad+icon+dp(10);
        icon(c,r.code,r.day,pad,Math.max(0,(split-icon)/2),icon,icon);
        float titleSize=Math.min(dp(16),split*.30f);
        float detailSize=Math.min(dp(23),split*.43f);
        String city=getResources().getString(R.string.hw_heading,r.city);
        if(stale)city+=" · "+getResources().getString(R.string.hw_stale);
        text(c,city,x,split*.27f,titleSize,0xCFFFFFFF,Paint.Align.LEFT,w*.50f-x,true);
        text(c,r.sky,x,split*.73f,detailSize,Color.WHITE,Paint.Align.LEFT,w*.50f-x,true);
        text(c,deg(r.temp)+"C",w-pad,split*.28f,Math.min(dp(28),split*.49f),Color.WHITE,Paint.Align.RIGHT,w*.40f,true);
        text(c,getResources().getString(R.string.hw_range,deg(r.high),deg(r.low)),w-pad,split*.77f,
             Math.min(dp(15),split*.32f),0xCFFFFFFF,Paint.Align.RIGHT,w*.48f,false);
        p.setColor(0x38FFFFFF);p.setStrokeWidth(dp(1));c.drawLine(pad,split,w-pad,split,p);
        int n=Math.min(r.hours.size(),6)+1;
        float cell=(w-2*pad)/n, rem=h-split;
        for(int i=0;i<n;i++){
            Hour v=i==0?new Hour(getResources().getString(R.string.hw_now_label),r.temp,r.code,r.day):r.hours.get(i-1);
            float cx=pad+cell*(i+.5f);
            text(c,v.time,cx,split+rem*.18f,Math.min(dp(15),rem*.29f),i==0?Color.WHITE:0xD3FFFFFF,Paint.Align.CENTER,cell-dp(6),i==0);
            float is=Math.min(dp(30),rem*.42f);
            icon(c,v.code,v.day,cx-is/2,split+rem*.49f-is/2,is,is);
            text(c,deg(v.temp),cx,split+rem*.86f,Math.min(dp(19),rem*.32f),Color.WHITE,Paint.Align.CENTER,cell-dp(6),true);
        }
    }
    private void color(int c){p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(c);}
    private void icon(Canvas c,int code,boolean day,float x,float y,float w,float h){
        c.save();c.translate(x,y);c.scale(w/48f,h/48f);
        boolean clear=code<=1,partial=code==1||code==2;
        if(clear||partial){
            float sx=partial?15:24,sy=partial?14:23;
            if(day){
                color(0xFFFFCC68);c.drawCircle(sx,sy,partial?8:11,p);
                p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(2.4f);
                for(int i=0;i<8;i++){double a=i*Math.PI/4;float r=partial?11:15,R=r+4;
                    c.drawLine(sx+(float)Math.cos(a)*r,sy+(float)Math.sin(a)*r,sx+(float)Math.cos(a)*R,sy+(float)Math.sin(a)*R,p);}
                p.setStyle(Paint.Style.FILL);
            }else{
                color(0xFFF4E4BD);Path moon=new Path();moon.moveTo(sx+7,sy-10);
                moon.cubicTo(sx-5,sy-15,sx-15,sy-1,sx-7,sy+8);moon.cubicTo(sx-1,sy+15,sx+10,sy+8,sx+11,sy+2);
                moon.cubicTo(sx-1,sy+6,sx-4,sy-4,sx+7,sy-10);moon.close();c.drawPath(moon,p);
            }
        }
        if(!clear||partial){
            color(0xFFDCE6F4);c.drawCircle(17,24,10,p);c.drawCircle(27,20,13,p);c.drawCircle(37,27,9,p);
            c.drawRoundRect(new RectF(8,24,46,36),7,7,p);
            color(0xFFF7FAFF);c.drawCircle(13,28,8,p);c.drawCircle(21,27,7,p);
            c.drawRoundRect(new RectF(6,29,30,37),6,6,p);
            if(code==45||code==48){p.setStrokeWidth(2);p.setStrokeCap(Paint.Cap.ROUND);color(0xFFC1D9EB);
                c.drawLine(13,40,38,40,p);c.drawLine(19,45,33,45,p);}
            else if(code>=95){color(0xFFFFCF68);Path bolt=new Path();bolt.moveTo(26,33);bolt.lineTo(18,42);bolt.lineTo(25,42);bolt.lineTo(22,48);bolt.lineTo(35,37);bolt.lineTo(27,37);bolt.close();c.drawPath(bolt,p);}
            else if((code>=71&&code<=77)||code==85||code==86){color(0xFFF2F7FF);c.drawCircle(14,42,2,p);c.drawCircle(25,45,2,p);c.drawCircle(37,42,2,p);}
            else if(code>=51){color(0xFF72D8FF);p.setStrokeWidth(2.5f);p.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(15,39,12,44,p);c.drawLine(27,39,24,44,p);c.drawLine(39,39,36,44,p);}
        }
        c.restore();
    }
}
