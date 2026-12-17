package cn.skiplight.app;

import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.provider.Settings;
import android.app.*;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import android.text.*;
import java.util.*;

public final class MainActivity extends Ui {
    private boolean managing;
    private Rules rules;
    private final Runnable updated=()->{if(!managing)render();};
    private LinearLayout list;
    private EditText search;
    private String query="";
    private final Map<String,String> names=new LinkedHashMap<>();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean lastConnection;
    private String lessonState="";
    private final Runnable refresh=new Runnable(){
        @Override public void run(){
            if(lastConnection!=SkipService.connected||!lessonState.equals(Local.Lesson.target+Local.Lesson.ready()))render();
            handler.postDelayed(this,700);
        }
    };
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        managing=state!=null&&state.getBoolean("managing");
        rules=Rules.get(this);
    }
    @Override protected void onResume(){super.onResume();rules.watch(updated);render();handler.postDelayed(refresh,700);}
    @Override protected void onPause(){rules.unwatch(updated);handler.removeCallbacks(refresh);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putBoolean("managing",managing);}
    @Override public void onBackPressed(){if(managing){managing=false;render();}else super.onBackPressed();}
    void render(){
        lastConnection=SkipService.connected;
        lessonState=Local.Lesson.target+Local.Lesson.ready();
        if(managing)manage();else home();
    }
    private void settings(){
        try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
        catch(ActivityNotFoundException e){toast("请在系统设置中搜索「无障碍」，找到轻跃");}
    }
    private void authorize(){
        alert("允许轻跃自动操作？","在系统无障碍设置里找到「轻跃」并开启。轻跃会读取当前窗口的控件和文字，仅在应用切入前台后短时检查，匹配时可代你点击。\n\n图像识别默认关闭。画面在本机处理，点「更新规则」时会联网下载社区订阅。可随时暂停或撤销权限。","去系统设置",this::settings);
    }
    private void vision(){
        if(Local.on(this,Local.VISION)){
            Local.toggle(this,Local.VISION,false);Local.Lesson.clear();render();return;
        }
        alert("允许本机图像识别？","控件未命中时，轻跃会在启动后的几秒内短暂截取屏幕，在本机识别文字和关闭图标。画面可能含私人信息，处理后释放，不会保存截图或上传。\n\n请先排除敏感应用。开启后也可随时关闭。","同意并开启",()->{Local.toggle(this,Local.VISION,true);render();});
    }
    private void line(LinearLayout container,String title,String sub,String end,View.OnClickListener action){
        LinearLayout r=row();pad(r,16,15);
        LinearLayout info=col();info.addView(text(title,16,INK,true));
        if(sub!=null)add(info,text(sub,13,SUB,false),5);
        r.addView(info,grow());
        if(end!=null){
            TextView t=text(end,14,GREEN,true);t.setPadding(dp(12),0,0,0);r.addView(t);
        }
        if(action!=null){r.setOnClickListener(action);r.setBackgroundResource(android.R.drawable.list_selector_background);}
        container.addView(r,-1,-2);
    }
    private void lessonBanner(LinearLayout body) {
        if(Local.Lesson.target.isEmpty())return;
        LinearLayout c=panel();add(body,c,14);
        boolean ready=Local.Lesson.ready();
        line(c,ready?"画面已就绪":"等待目标应用打开",Local.label(this,Local.Lesson.target)+" · 90 秒内有效",ready?"去标记  ›":"取消",v->{
            if(ready)startActivity(new Intent(this,MarkActivity.class));
            else {Local.Lesson.clear();render();}
        });
    }
    private void home(){
        LinearLayout body=page();
        LinearLayout brand=row();
        brand.addView(new Flight(this,true),dp(36),dp(36));
        TextView word=text(" 轻跃",23,INK,true);brand.addView(word,grow());
        TextView guide=text("使用说明",14,GREEN,true);pad(guide,6,13);
        guide.setMinHeight(dp(48));guide.setGravity(Gravity.CENTER);
        guide.setOnClickListener(v->help());brand.addView(guide);
        add(body,brand,0);
        boolean connected=lastConnection, paused=Local.on(this,Local.PAUSE), active=connected&&!paused;
        FrameLayout hero=new FrameLayout(this);hero.setBackground(shape(DEEP,26));
        Flight mark=new Flight(this,false);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(105),dp(105),Gravity.TOP|Gravity.END);
        lp.topMargin=dp(6);lp.rightMargin=dp(6);hero.addView(mark,lp);
        LinearLayout top=col();pad(top,20,19);
        TextView eyebrow=text("●  "+(active?"服务已连接":connected?"已暂停":"未授权"),13,MINT,true);top.addView(eyebrow);
        TextView title=text(active?"正在守候":connected?"暂时休息":"自动跳过开屏",24,WHITE,true);
        title.setPadding(0,0,dp(66),0);add(top,title,9);
        String duration=Local.on(this,"longer")?"慢启动补查已开启，最长 15 秒":"切入应用后，仅检查前 5.5 秒";
        TextView detail=text(active?duration:connected?"暂停期间不识别，也不点击":"开启无障碍服务后即可使用",13,0xffc9e4d9,false);add(top,detail,10);
        TextView activate=button(active?"暂停自动跳过":connected?"恢复自动跳过":"开启无障碍服务",true,v->{
            Local.toggle(this,Local.PAUSE,active);Local.Lesson.clear();
            if(!connected)authorize();else render();
        });
        add(top,activate,20);
        hero.addView(top,-1,-2);add(body,hero,10);
        lessonBanner(body);
        SharedPreferences p=Local.prefs(this);
        int count=p.getInt("count",0);
        LinearLayout stat=row();pad(stat,4,2);
        stat.addView(text("已执行点击  "+count+" 次",14,INK,true),grow());
        long elapsed=p.getLong("ms",-1);
        String timing=elapsed<0?"":String.format(java.util.Locale.ROOT," · %.2f 秒",elapsed/1000.0);
        TextView recent=text(count==0?"暂无记录":p.getString("last","")+timing,13,SUB,false);
        recent.setOnClickListener(v->{
            long after=p.getLong("afterHit",-1);
            String details=after>=0&&elapsed>=after?String.format(java.util.Locale.ROOT,
                    "进入应用到识别按钮　%.2f 秒\n识别到点击完成　　　%.2f 秒\n\n",(elapsed-after)/1000.0,after/1000.0):"";
            long delivery=p.getLong("delivery",-1);
            if(delivery>=0&&after>=0&&delivery<=elapsed-after){
                details="识别方式　"+p.getString("last","")+"\n\n系统事件到达前　"+delivery+" 毫秒\n等待并查找按钮　"
                        +(elapsed-delivery-after)+" 毫秒\n复核与执行点击　"+after+" 毫秒\n\n";
            }
            alert("最近一次点击",details+"从系统发出前台事件起算，和肉眼看到按钮的时刻可能不同。查找时间含应用加载，点击完成不代表广告一定已关闭。","知道了",null);
        });
        stat.addView(recent);
        add(body,stat,14);
        LinearLayout ruleCard=panel();
        LinearLayout bar=row();pad(bar,14,12);
        LinearLayout summary=col();
        summary.addView(text("开屏规则  ›",16,INK,true));
        String current=rules.remote.version==0?"内置 "+rules.builtIn.apps.size()+" · 已启用 "+rules.total()+" 个":
                "社区 v"+rules.remote.version+" · "+rules.total()+" 个应用";
        add(summary,text(current,13,SUB,false),5);
        summary.setOnClickListener(v->startActivity(new Intent(this,RulesActivity.class)));
        bar.addView(summary,grow());
        TextView update=button(rules.loading?"更新中…":"更新规则",false,v->rules.update());
        update.setEnabled(!rules.loading);update.setTextSize(14);pad(update,12,9);bar.addView(update);
        ruleCard.addView(bar,-1,-2);
        String tip=rules.status.isEmpty()?"点更新联网下载社区规则，识别在本机完成":rules.status;
        TextView info=text(tip,12,rules.failed?0xff9a4424:SUB,false);
        info.setPadding(dp(14),0,dp(14),dp(13));
        info.setOnClickListener(v->startActivity(new Intent(this,RulesActivity.class)));
        ruleCard.addView(info,-1,-2);add(body,ruleCard,9);
        section(body,"识别与范围");
        LinearLayout controls=panel();
        boolean expanded=Local.on(this,Local.EXPANDED);
        line(controls,"扩展控件识别","查找系统默认忽略的可见按钮",expanded?"已开启  ›":"未开启  ›",v->{
            if(expanded){Local.toggle(this,Local.EXPANDED,false);render();return;}
            alert("开启扩展控件识别？","轻跃将读取更多界面控件，优先直接点击可用按钮。未收录应用也会在部分简洁启动页的前 2.2 秒内匹配角落的“跳过”。\n\n可能增加耗电或误跳引导页。仍检查敏感页面、重复目标和应用排除设置。可随时点这里关闭。","开启",()->{
                Local.toggle(this,Local.EXPANDED,true);render();
            });
        });
        rule(controls);
        line(controls,"离线图像识别","补查图片文字和关闭图标",Local.on(this,Local.VISION)?"已开启  ›":"未开启  ›",v->vision());
        rule(controls);
        String range= Local.on(this,Local.MODE)?"仅已选 "+Local.set(this,Local.CHOSEN).size()+" 个应用":"已手动排除 "+Local.set(this,Local.DENY).size()+" 个应用";
        line(controls,"应用管理与示范",range+"  ·  添加或删除示范","管理  ›",v->{managing=true;query="";render();});
        rule(controls);
        line(controls,"慢启动补查","适用于延迟出现的开屏广告",Local.on(this,"longer")?"15 秒  ›":"未开启  ›",v->{
            if(Local.on(this,"longer")){Local.toggle(this,"longer",false);render();}
            else alert("延长开屏检查？","检查时长从 5.5 秒延长至最多 15 秒。额外识别启动页右上角的“跳过”，可能增加耗电和误触。建议只勾选需要的应用。","开启补查",()->{Local.toggle(this,"longer",true);render();});
        });
        rule(controls);
        boolean fixed=Local.on(this,"fixedLesson");
        line(controls,"示范跟随","已示范的“跳过”可换到其他角落",fixed?"原位置  ›":"跟随  ›",v->{
            Local.toggle(this,"fixedLesson",!fixed);render();
            toast(fixed?"已启用四角跟随":"示范只匹配原位置");
        });
        add(body,controls,0);
        section(body,"试一试");
        LinearLayout actions=row();
        for(int i=0;i<3;i++){
            int k=i;
            TextView b=button(new String[]{"普通控件","图片文字","关闭图标"}[i],false,v->{
                if(!connected){authorize();return;}
                if(paused){toast("请先恢复自动跳过");return;}
                if(k>0&&!Local.on(this,Local.VISION)){vision();return;}
                startActivity(new Intent(this,PracticeActivity.class).putExtra("kind",k));
            });
            pad(b,2,10);b.setTextSize(14);LinearLayout.LayoutParams spec=grow();
            if(i!=0)spec.leftMargin=dp(7);actions.addView(b,spec);
        }
        add(body,actions,0);
        TextView footer=text("本机识别   ·   手动更新规则   ·   v1.5.2",12,SUB,false);
        footer.setGravity(Gravity.CENTER);add(body,footer,22);
    }
    private void help(){
        new AlertDialog.Builder(this).setTitle("使用轻跃")
            .setMessage("1   开启系统无障碍中的「轻跃」，回到首页点「普通控件」验证。\n\n2   文字嵌在图片里时，可开启离线图像识别。没有广告证据的普通 × 默认不点。\n\n3   漏跳时，在应用管理中点「示范」，打开目标应用后返回轻跃标记按钮。下次会优先识别标记位置的“跳过”，开启示范跟随后也会查找其他角落的同名按钮。自绘按钮仍需核对画面，请保持离线图像识别开启。\n\n仅处理竖屏全屏应用。系统界面和部分金融、支付应用自动排除，识别可能有遗漏。建议在管理中只选择需要的应用。统计表示执行了点击，不能证明广告已关闭。")
            .setPositiveButton("知道了",null)
            .setNeutralButton("清除示范和统计",(d,w)->alert("清除本地数据？","删除全部示范和点击统计，保留开关及应用范围。","清除",()->{Local.clear(this);render();}))
            .setNegativeButton("系统设置",(d,w)->settings()).show();
    }
    private void manage(){
        LinearLayout body=col();pad(body,16,12);setContentView(body);
        LinearLayout title=row();TextView back=button("‹ 返回",false,v->{managing=false;render();});
        title.addView(back);title.addView(text("   应用管理与示范",20,INK,true));add(body,title,0);
        lessonBanner(body);
        boolean only=Local.on(this,Local.MODE);
        LinearLayout bar=row();
        for(int i=0;i<2;i++){
            boolean val=i==1;
            TextView mode=button(val?"仅选中应用":"默认全部",val==only,v->{Local.toggle(this,Local.MODE,val);render();});
            LinearLayout.LayoutParams spec=grow();if(i>0)spec.leftMargin=dp(8);bar.addView(mode,spec);
        }
        add(body,bar,14);
        add(body,text("勾选即启用。已自动排除部分敏感应用，仍请核对。点击右侧可教轻跃识别漏掉的按钮。",13,SUB,false),12);
        search=new EditText(this);search.setHint("搜索应用名或包名");search.setSingleLine(true);search.setTextSize(15);
        search.setText(query);search.setBackground(shape(WHITE,14));pad(search,14,12);
        add(body,search,13);
        ScrollView scroll=new ScrollView(this);list=col();scroll.addView(list,-1,-2);
        LinearLayout.LayoutParams lp=size(-1,0);lp.weight=1;lp.topMargin=dp(12);body.addView(scroll,lp);
        names.clear();
        List<ResolveInfo> apps=getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0);
        apps.sort(new ResolveInfo.DisplayNameComparator(getPackageManager()));
        for(ResolveInfo a:apps){
            String pkg=a.activityInfo.packageName;
            if(!pkg.equals(getPackageName()))names.put(pkg,Local.label(this,pkg));
        }
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int len,int count){}
            public void onTextChanged(CharSequence s,int st,int b,int count){}
            public void afterTextChanged(Editable s){query=s.toString();drawList();}
        });
        drawList();
    }
    private void drawList(){
        list.removeAllViews();
        boolean only=Local.on(this,Local.MODE);
        Set<String> excluded=Local.set(this,Local.DENY),chosen=Local.set(this,Local.CHOSEN);
        for(String pkg:names.keySet()){
            String name=names.get(pkg);
            if(!(pkg+" "+name).toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT)))continue;
            boolean safe=!Policy.denied(pkg,name);
            boolean marked=!Local.learned(this,pkg).isEmpty();
            LinearLayout item=row();item.setBackground(shape(WHITE,16));pad(item,8,10);
            CheckBox check=new CheckBox(this);check.setEnabled(safe);
            check.setContentDescription("启用 "+name);
            check.setChecked(safe&&!excluded.contains(pkg)&&(!only||chosen.contains(pkg)));
            check.setOnCheckedChangeListener((v,b)->{
                if(only)Local.select(this,Local.CHOSEN,pkg,b);
                if(!only||b)Local.select(this,Local.DENY,pkg,!b);
                if(!b&&Local.Lesson.target.equals(pkg))Local.Lesson.clear();
            });
            item.addView(check,dp(44),dp(48));LinearLayout info=col();
            info.addView(text(name,15,INK,true));TextView id=text(pkg,11,SUB,false);id.setSingleLine(true);id.setEllipsize(TextUtils.TruncateAt.MIDDLE);add(info,id,3);
            info.setOnClickListener(v->{if(check.isEnabled())check.toggle();});
            item.addView(info,grow());
            if(safe){
                TextView teach=button(marked?"已示范":"示范",false,v->{
                    if(marked)new AlertDialog.Builder(this).setTitle(name).setItems(new String[]{"重新示范","删除示范"},(d,i)->{
                        if(i==0)teach(pkg,name);
                        else {Local.prefs(this).edit().remove("mark:"+pkg).apply();drawList();}
                    }).show();
                    else teach(pkg,name);
                });
                teach.setTextSize(13);pad(teach,11,9);item.addView(teach);
            }else item.addView(text("已保护  ",12,SUB,true));
            add(list,item,7);
        }
        if(list.getChildCount()==0)add(list,text("没有找到应用",15,SUB,false),20);
    }
    private void teach(String pkg,String name){
        if(!lastConnection||Local.on(this,Local.PAUSE)){toast("请先开启并恢复自动跳过");return;}
        if(!Local.allowed(this,pkg)){toast("请先勾选这个应用");return;}
        if(!Local.on(this,Local.VISION)){vision();return;}
        alert("示范 · "+name,"请确保该应用下一次打开时会出现广告。轻跃会打开它，约 1 秒后截取一帧，暂时不点击。请在 90 秒内返回轻跃，点「去标记」。\n\n仅标记广告关闭按钮。跳过登录、付款等敏感界面。没有出现广告请取消。","打开并截取",()->{
            Intent intent=getPackageManager().getLaunchIntentForPackage(pkg);
            if(intent==null){toast("无法打开该应用");return;}
            Local.Lesson.begin(pkg);
            try{startActivity(intent);}catch(Exception e){Local.Lesson.clear();toast("无法打开该应用");}
        });
    }
}
