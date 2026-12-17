package cn.skiplight.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;

/** Always serve an immutable in-memory snapshot; network and disk updates run off the UI thread. */
final class Rules {
    static final String PERSONAL="customSplash",MUTED="mutedRules";
    private static final String CHECKED="rulesChecked";
    private static Rules singleton;
    static synchronized Rules get(Context c){
        if(singleton==null)singleton=new Rules(c.getApplicationContext());
        return singleton;
    }
    final RuleBook builtIn;
    volatile RuleBook remote=RuleBook.EMPTY;
    private final SharedPreferences preferences;
    private final AtomicFile file;
    private final Executor executor=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<Runnable> observers=new HashSet<>();
    boolean loading;
    String status="";
    boolean failed;
    private Rules(Context c){
        preferences=Local.prefs(c);
        RuleBook base=RuleBook.EMPTY;
        try(InputStream input=c.getAssets().open("splash-rules.tsv")){
            base=RuleBook.builtIn(new InputStreamReader(input,StandardCharsets.UTF_8));
        }catch(IOException error){status="内置规则读取失败，仍使用通用识别";failed=true;}
        builtIn=base;
        file=new AtomicFile(new File(c.getNoBackupFilesDir(),"splash-667.bin"));
        try(FileInputStream input=file.openRead()){
            remote=RuleBook.decode(RuleFetch.readBounded(input,RuleFetch.MAX_BYTES));
        }catch(FileNotFoundException absent){ /* offline first run */ }
        catch(IOException error){status="本地订阅损坏，已回到内置规则";failed=true;}
    }
    long lastChecked(){return preferences.getLong(CHECKED,0);}
    private Set<String> selection(String key){return preferences.getStringSet(key,Collections.emptySet());}
    int total(){
        HashSet<String> packages=new HashSet<>(builtIn.apps.keySet());
        packages.addAll(remote.apps.keySet());
        packages.addAll(selection(PERSONAL));
        packages.removeAll(selection(MUTED));
        return packages.size();
    }
    RuleBook.Entry resolve(String pkg){
        if(selection(MUTED).contains(pkg))return null;
        RuleBook.Entry own=selection(PERSONAL).contains(pkg)?RuleBook.personal(pkg):builtIn.apps.get(pkg);
        RuleBook.Entry online=remote.apps.get(pkg);
        if(own!=null)return own.supplement(online);
        if(online!=null)return online;
        return preferences.getBoolean(Local.EXPANDED,false)?RuleBook.nativeLaunch(pkg):null;
    }
    void watch(Runnable observer){observers.add(observer);}
    void unwatch(Runnable observer){observers.remove(observer);}
    private void announce(){for(Runnable observer:new ArrayList<>(observers))observer.run();}
    void update(){run(false);}
    void reset(){run(true);}
    private void run(boolean reset){
        if(loading)return;
        loading=true;failed=false;status=reset?"正在恢复内置规则":"正在检查社区规则…";announce();
        RuleBook before=remote;
        executor.execute(()->{
            try{
                if(reset){
                    file.delete();
                    if(file.getBaseFile().exists())throw new IOException("Delete failed");
                    preferences.edit().remove(CHECKED).apply();
                    finish(RuleBook.EMPTY,"已恢复内置规则，保留本机增强和示范",false);return;
                }
                RuleBook next=RuleFetch.fetch(before.version);
                // Reject a truncated or incompatible update rather than losing known coverage.
                if(next.apps.size()<5||next.apps.size()*2<before.apps.size())throw new IOException("Incomplete");
                // Recompile an equal feed version after a parser upgrade.
                byte[] encoded=next.encode();
                boolean current=next.version==before.version&&Arrays.equals(before.encode(),encoded);
                if(!current){
                    RuleBook.decode(encoded);
                    FileOutputStream out=file.startWrite();
                    try{out.write(encoded);out.getFD().sync();}
                    catch(IOException|RuntimeException e){file.failWrite(out);throw e;}
                    file.finishWrite(out);
                    try(FileInputStream check=file.openRead()){
                        if(!Arrays.equals(encoded,RuleFetch.readBounded(check,RuleFetch.MAX_BYTES)))
                            throw new IOException("Commit failed");
                    }
                }
                preferences.edit().putLong(CHECKED,System.currentTimeMillis()).apply();
                finish(current?before:next,current?"已是最新版本 · v"+before.version:
                        "已更新至 v"+next.version+" · 兼容 "+next.apps.size()+" 个应用",false);
            }catch(IOException|RuntimeException e){
                finish(before,reset?"恢复失败，原规则仍生效":"更新失败，原规则仍生效。请检查网络或稍后重试",true);
            }
        });
    }
    private void finish(RuleBook book,String message,boolean error){
        main.post(()->{
            remote=book;status=message;failed=error;loading=false;announce();
            android.util.Log.i("SkipRules","updated="+!error+" version="+book.version+" count="+book.apps.size());
        });
    }
}
