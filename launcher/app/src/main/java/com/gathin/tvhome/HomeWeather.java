package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Weather in the free shelf above the dock. Network access only while Home is in front. */
final class HomeWeather {
    private static final long REFRESH = 30 * 60_000L, RETRY = 5 * 60_000L;
    private static final String ACTION_CITY = "com.gathin.tvhome.weather.CHOOSE_CITY";
    private final Activity host;
    private final View root, clock, panel;
    private final TextView now, hours;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable tick = this::refresh;
    private boolean active, prompted, scrolled, busy;
    private int generation;
    private long updated;
    private String currentLine = "", hourlyLine = "";
    private float shelfY = Float.MAX_VALUE;
    private static final class Place {
        final String name, detail; final double lat, lon;
        Place(String n,String d,double a,double b){name=n;detail=d;lat=a;lon=b;}
    }

    HomeWeather(Activity host, View root, View clock) {
        this.host=host; this.root=root; this.clock=clock;
        panel=host.findViewById(R.id.homeWeather);
        now=host.findViewById(R.id.homeWeatherNow);
        hours=host.findViewById(R.id.homeWeatherHours);
        prefs=host.getSharedPreferences("home_weather", Activity.MODE_PRIVATE);
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->place());
    }

    boolean handleIntent(android.content.Intent intent) {
        if (intent == null || !ACTION_CITY.equals(intent.getAction())) return false;
        main.post(this::chooseCity);
        return true;
    }

    void resume() {
        active=true;
        if(!prefs.contains("city")) {
            if (!prompted) { prompted=true; main.postDelayed(()->{if(active) chooseCity();},800); }
            return;
        }
        if (updated==0 || SystemClock.elapsedRealtime()-updated>=REFRESH) refresh();
        else { paint(); main.removeCallbacks(tick); main.postDelayed(tick, REFRESH-(SystemClock.elapsedRealtime()-updated)); }
    }
    void pause(){ active=false; generation++; busy=false; main.removeCallbacksAndMessages(null); }
    void close(){ pause(); worker.shutdownNow(); }
    void shelf(float y){ shelfY=y; place(); }
    void scroll(boolean value){ scrolled=value; place(); }
    private int dp(int x){return Math.round(x*host.getResources().getDisplayMetrics().density);}
    private void place(){
        if(!active || currentLine.isEmpty() || scrolled || clock.getHeight()==0){panel.setVisibility(View.INVISIBLE);return;}
        int[] a=new int[2], b=new int[2];
        clock.getLocationInWindow(a); root.getLocationInWindow(b);
        float top=a[1]-b[1]+clock.getHeight()+dp(12);
        // Keep the entire weather strip above the app name; never cover the dock on compact themes.
        int h=panel.getMeasuredHeight()>0?panel.getMeasuredHeight():dp(55);
        boolean fits=top+h+dp(8)<shelfY;
        panel.setVisibility(fits?View.VISIBLE:View.INVISIBLE);
        panel.setY(top);
    }
    private void paint() {
        now.setText(currentLine); hours.setText(hourlyLine);
        panel.post(this::place);
    }
    private void chooseCity(){
        if(host.isFinishing()||host.isDestroyed())return;
        EditText input=new EditText(host);input.setSingleLine(true);input.setHint(R.string.hw_city_hint);
        input.setText(prefs.getString("city",""));
        new AlertDialog.Builder(host,android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.hw_city).setView(input)
                .setPositiveButton(R.string.hw_search,(d,w)->search(input.getText().toString().trim()))
                .setNegativeButton(android.R.string.cancel,null).show();
        input.requestFocus();
    }
    private void search(String name){
        if(name.isEmpty()||!active)return;
        final int request=++generation;
        busy=false;
        worker.execute(()->{
            ArrayList<Place> found=new ArrayList<>();
            try{
                JSONObject response=get("https://geocoding-api.open-meteo.com/v1/search?count=5&language="
                        +Locale.getDefault().getLanguage()+"&name="+URLEncoder.encode(name,"UTF-8"));
                JSONArray rows=response.optJSONArray("results");
                if(rows!=null)for(int i=0;i<rows.length();i++){
                    JSONObject r=rows.getJSONObject(i);
                    found.add(new Place(r.getString("name"),r.optString("admin1")+" · "+r.optString("country"),
                            r.getDouble("latitude"),r.getDouble("longitude")));
                }
            }catch(Exception ignored){}
            main.post(()->{
                if(!active||request!=generation||host.isDestroyed())return;
                if(found.isEmpty()){
                    new AlertDialog.Builder(host).setMessage(R.string.hw_no_city)
                        .setPositiveButton(R.string.hw_search,(d,w)->chooseCity()).setNegativeButton(android.R.string.cancel,null).show();
                    return;
                }
                String[] labels=new String[found.size()];
                for(int i=0;i<labels.length;i++)labels[i]=found.get(i).name+" · "+found.get(i).detail;
                new AlertDialog.Builder(host,android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(R.string.hw_city).setItems(labels,(d,w)->{
                        Place p=found.get(w);
                        prefs.edit().putString("city",p.name).putLong("lat",Double.doubleToLongBits(p.lat))
                              .putLong("lon",Double.doubleToLongBits(p.lon)).apply();
                        currentLine=""; hourlyLine="";updated=0;refresh();
                    }).setNegativeButton(android.R.string.cancel,null).show();
            });
        });
    }
    private void refresh(){
        main.removeCallbacks(tick);
        if(!active||busy||!prefs.contains("city"))return;
        busy=true;
        int request=++generation;
        String city=prefs.getString("city","");
        double lat=Double.longBitsToDouble(prefs.getLong("lat",0)),lon=Double.longBitsToDouble(prefs.getLong("lon",0));
        worker.execute(()->{
            String first=null,second=null;
            try{
                String where=String.format(Locale.ROOT,"latitude=%.4f&longitude=%.4f",lat,lon);
                JSONObject r=get("https://api.open-meteo.com/v1/forecast?"+where
                    +"&models=icon_seamless&timezone=auto&forecast_days=2"
                    +"&current=temperature_2m,weather_code,is_day"
                    +"&hourly=temperature_2m&daily=temperature_2m_max,temperature_2m_min");
                JSONObject cur=r.getJSONObject("current");
                JSONObject daily=r.getJSONObject("daily");
                int temp=(int)Math.round(cur.getDouble("temperature_2m"));
                String sky=host.getString(sky(cur.getInt("weather_code"),cur.optInt("is_day")==1));
                first=host.getString(R.string.hw_now,city,temp,sky,
                    (int)Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0)),
                    (int)Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0)));
                JSONObject hourly=r.getJSONObject("hourly");JSONArray times=hourly.getJSONArray("time");
                JSONArray temps=hourly.getJSONArray("temperature_2m");String start=cur.getString("time").substring(0,13);
                StringBuilder line=new StringBuilder();int count=0;
                for(int i=0;i<times.length()&&count<6;i++){
                    String time=times.getString(i);
                    if(time.length()<16||time.substring(0,13).compareTo(start)<=0||temps.isNull(i))continue;
                    if(count++>0)line.append("     ");
                    line.append(time.substring(11,16)).append("  ").append(Math.round(temps.getDouble(i))).append("°");
                }
                second=line.toString();
            }catch(Exception ignored){}
            final String result=first,detail=second;
            main.post(()->{
                if(!active||request!=generation||host.isDestroyed())return;
                busy=false;
                if(result!=null && detail!=null){currentLine=result;hourlyLine=detail;updated=SystemClock.elapsedRealtime();paint();}
                else if(currentLine.isEmpty()){currentLine=host.getString(R.string.hw_offline);hourlyLine="";paint();}
                else {hours.setText(hourlyLine+"  ·  "+host.getString(R.string.hw_stale));}
                main.postDelayed(tick,result!=null&&detail!=null?REFRESH:RETRY);
            });
        });
    }
    private static JSONObject get(String address)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(8000);c.setReadTimeout(8000);
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
            return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
        }finally{c.disconnect();}
    }
    private static int sky(int code,boolean day){
        if(code<=1)return day?R.string.hw_sunny:R.string.hw_clear;
        if(code<=3)return R.string.hw_cloud;
        if(code==45||code==48)return R.string.hw_fog;
        if(code>=95)return R.string.hw_thunder;
        if((code>=71&&code<=77)||code==85||code==86)return R.string.hw_snow;
        if(code>=51)return R.string.hw_rain;
        return R.string.hw_cloud;
    }
}
