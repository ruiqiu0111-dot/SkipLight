package cn.skiplight.app;

import android.content.*;
import android.content.pm.*;
import android.graphics.Bitmap;
import android.os.*;
import java.util.*;

final class Local {
    static final String EXPANDED="expandedControls";
    static final String PAUSE="pause", VISION="vision", DENY="deny", MODE="only", CHOSEN="chosen";
    static SharedPreferences prefs(Context c) {return c.getSharedPreferences("skip",0);}
    static boolean on(Context c,String key){return prefs(c).getBoolean(key,false);}
    static void toggle(Context c,String key,boolean v){prefs(c).edit().putBoolean(key,v).apply();}
    static Set<String> set(Context c,String key){return new HashSet<>(prefs(c).getStringSet(key,Collections.emptySet()));}
    static void select(Context c,String key,String pkg,boolean yes){
        Set<String> names=set(c,key);
        if(yes) names.add(pkg); else names.remove(pkg);
        prefs(c).edit().putStringSet(key,names).apply();
    }
    static String label(Context c,String pkg) {
        try {
            PackageManager pm=c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString();
        }catch(Exception e){return pkg;}
    }
    static boolean allowed(Context c,String pkg) {
        return pkg!=null&&selected(c,pkg)&&!Policy.denied(pkg,label(c,pkg));
    }
    // Called only inside a session already authorized by package name AND app label.
    // Recheck preferences on every asynchronous step, without reloading application resources.
    static boolean selected(Context c,String pkg){
        SharedPreferences p=prefs(c);
        return !p.getBoolean(PAUSE,false)&&!p.getStringSet(DENY,Collections.emptySet()).contains(pkg)
                &&(!p.getBoolean(MODE,false)||p.getStringSet(CHOSEN,Collections.emptySet()).contains(pkg));
    }
    static String learned(Context c,String pkg){return prefs(c).getString("mark:"+pkg,"");}
    static void record(Context c,String mode,long elapsed,long fromHit,long delivery) {
        SharedPreferences p=prefs(c);
        p.edit().putInt("count",p.getInt("count",0)+1).putString("last",mode)
                .putLong("ms",elapsed).putLong("afterHit",fromHit).putLong("delivery",delivery).apply();
    }
    static void clear(Context c) {
        SharedPreferences.Editor editor=prefs(c).edit().remove("last").remove("count").remove("ms").remove("afterHit").remove("delivery");
        for(String k:prefs(c).getAll().keySet()) if(k.startsWith("mark:")) editor.remove(k);
        editor.apply();
        Lesson.clear();
    }

    // One user-requested session. Full-resolution frames never leave this process.
    static final class Lesson {
        private static final Handler main=new Handler(Looper.getMainLooper());
        static String target="",layout="";
        static long expires;
        static Bitmap frame;
        static final Runnable timeout=Lesson::clear;
        static void begin(String pkg) {
            clear(); target=pkg; expires=SystemClock.elapsedRealtime()+90000;
            main.postDelayed(timeout,90000);
        }
        static boolean armed(String pkg){return !target.isEmpty() && target.equals(pkg) && SystemClock.elapsedRealtime()<expires;}
        static boolean ready(){return frame!=null && armed(target);}
        static void clear(){main.removeCallbacks(timeout);target="";layout="";frame=null;expires=0;}
    }
}
