package cn.skiplight.app;

import android.content.*;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Native controls only. No remote content is rendered as a web page. */
public final class RulesActivity extends Ui {
    private Rules rules;
    private boolean choosing;
    private String query="";
    private LinearLayout list;
    private final Map<String,String> names=new LinkedHashMap<>();
    private final Runnable refresh=this::render;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        rules=Rules.get(this);
        if(state!=null){choosing=state.getBoolean("choose");query=state.getString("query","");}
    }
    @Override protected void onResume(){super.onResume();rules.watch(refresh);render();}
    @Override protected void onPause(){rules.unwatch(refresh);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){
        out.putBoolean("choose",choosing);out.putString("query",query);super.onSaveInstanceState(out);
    }
    @Override public void onBackPressed(){back();}
    private void back(){
        if(choosing){choosing=false;query="";render();}else finish();
    }
    private void render(){
        LinearLayout root=col();pad(root,16,10);setContentView(root);
        LinearLayout head=row();
        TextView back=button("‹ 返回",false,v->back());pad(back,12,8);head.addView(back);
        TextView title=text(choosing?"本机增强":"开屏规则",20,INK,true);
        title.setGravity(Gravity.CENTER);head.addView(title,grow());
        TextView manage=text(choosing?"完成":"添加应用",14,GREEN,true);pad(manage,6,12);
        manage.setMinHeight(dp(48));manage.setGravity(Gravity.CENTER);
        manage.setOnClickListener(v->{choosing=!choosing;query="";render();});
        head.addView(manage);add(root,head,0);
        names.clear();
        if(choosing){
            add(root,text("为未收录的应用开启角落「跳过」匹配，无需写规则。只勾选确认有开屏广告的应用，仍遵守应用管理中的排除设置。",13,SUB,false),12);
            List<ResolveInfo> installed=getPackageManager().queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0);
            installed.sort(new ResolveInfo.DisplayNameComparator(getPackageManager()));
            for(ResolveInfo ri:installed){
                String pkg=ri.activityInfo.packageName;
                String label=Local.label(this,pkg);
                if(!pkg.equals(getPackageName())&&!Policy.denied(pkg,label))names.put(pkg,label);
            }
            for(String pkg:Local.set(this,Rules.PERSONAL))if(!names.containsKey(pkg))names.put(pkg,pkg);
        }else{
            LinearLayout overview=panel();pad(overview,14,13);
            LinearLayout summary=row();
            LinearLayout meta=col();
            meta.addView(text("内置 "+rules.builtIn.apps.size()+"   ·   社区 "+rules.remote.apps.size(),15,INK,true));
            long checked=rules.lastChecked();
            String last=checked>0?"v"+rules.remote.version+" · "+
                    new SimpleDateFormat("MM-dd HH:mm",Locale.CHINA).format(new Date(checked)):"离线可用";
            add(meta,text(last,12,SUB,false),5);summary.addView(meta,grow());
            TextView update=button(rules.loading?"更新中…":"更新规则",true,v->rules.update());
            update.setTextSize(14);pad(update,12,9);update.setEnabled(!rules.loading);
            summary.addView(update);overview.addView(summary,-1,-2);
            if(!rules.status.isEmpty())add(overview,text(rules.status,13,rules.failed?0xff9a4424:GREEN,false),7);
            LinearLayout options=row();
            TextView source=text("来源与隐私  ›",13,GREEN,true);pad(source,0,10);
            source.setOnClickListener(v->about());options.addView(source,grow());
            if(rules.remote.version>0){
                TextView reset=text("恢复内置",13,GREEN,true);pad(reset,0,10);reset.setEnabled(!rules.loading);
                reset.setOnClickListener(v->alert("恢复内置规则？","移除下载的社区规则。保留本机增强、示范和已关闭的规则。","恢复",rules::reset));
                options.addView(reset);
            }
            add(overview,options,3);add(root,overview,12);
            add(root,text("点应用名查看识别条件。取消勾选可停用该项规则，完全停用请在首页的应用管理中排除。",13,SUB,false),12);
            for(RuleBook.Entry e:rules.builtIn.apps.values())names.put(e.pkg,e.name);
            for(RuleBook.Entry e:rules.remote.apps.values())if(!names.containsKey(e.pkg))names.put(e.pkg,e.name);
            for(String pkg:Local.set(this,Rules.PERSONAL))if(!names.containsKey(pkg))names.put(pkg,Local.label(this,pkg));
        }
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("搜索应用名或包名");
        search.setTextSize(15);search.setText(query);search.setSelection(query.length());
        search.setBackground(shape(WHITE,14));pad(search,14,12);add(root,search,12);
        ScrollView scroll=new ScrollView(this);list=col();scroll.addView(list,-1,-2);
        LinearLayout.LayoutParams lp=size(-1,0);lp.weight=1;lp.topMargin=dp(7);root.addView(scroll,lp);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable e){query=e.toString();rows();}
        });
        rows();
    }
    private void rows(){
        list.removeAllViews();
        Set<String> personal=Local.set(this,Rules.PERSONAL),muted=Local.set(this,Rules.MUTED);
        String key=query.trim().toLowerCase(Locale.ROOT);
        for(Map.Entry<String,String> entry:names.entrySet()){
            String pkg=entry.getKey(),name=entry.getValue();
            if(!(name+" "+pkg).toLowerCase(Locale.ROOT).contains(key))continue;
            boolean builtin=rules.builtIn.apps.containsKey(pkg),added=personal.contains(pkg);
            boolean community=rules.remote.apps.containsKey(pkg);
            String source=added?"本机增强":builtin?(community?"内置 + 社区":"内置"):community?"社区":"未添加";
            LinearLayout item=row();item.setBackground(shape(WHITE,14));pad(item,12,8);
            LinearLayout desc=col();
            TextView label=text(name,15,INK,true);label.setSingleLine();label.setEllipsize(TextUtils.TruncateAt.END);desc.addView(label);
            TextView id=text(pkg,11,SUB,false);id.setSingleLine();id.setEllipsize(TextUtils.TruncateAt.MIDDLE);add(desc,id,4);
            item.addView(desc,grow());
            TextView tag=text(source,12,GREEN,true);pad(tag,7,0);item.addView(tag);
            CheckBox toggle=new CheckBox(this);toggle.setContentDescription((choosing?"增强 ":"开屏规则 ")+name);
            toggle.setMinHeight(dp(48));toggle.setChecked(choosing?added:!muted.contains(pkg));
            toggle.setOnCheckedChangeListener((button,on)->{
                if(choosing){
                    Local.select(this,Rules.PERSONAL,pkg,on);
                    if(on)Local.select(this,Rules.MUTED,pkg,false);
                    tag.setText(on?"本机增强":builtin?"内置":rules.remote.apps.containsKey(pkg)?"社区":"未添加");
                }else Local.select(this,Rules.MUTED,pkg,!on);
            });
            item.addView(toggle);
            if(choosing)item.setOnClickListener(v->toggle.toggle());
            else item.setOnClickListener(v->detail(pkg,name,toggle.isChecked()));
            add(list,item,6);
        }
        if(list.getChildCount()==0)add(list,text(choosing?"没有找到应用":"未收录，可点右上角「添加应用」",14,SUB,false),12);
    }
    private void detail(String pkg,String name,boolean enabled){
        RuleBook.Entry source=rules.remote.apps.get(pkg);
        StringBuilder note=new StringBuilder();
        if(!enabled)note.append("本项规则已关闭。通用识别仍保留。\n\n");
        if(Local.set(this,Local.DENY).contains(pkg)||(Local.on(this,Local.MODE)&&!Local.set(this,Local.CHOSEN).contains(pkg)))
            note.append("该应用已被应用管理排除，当前不会自动点击。\n\n");
        if(RuleBook.ZH.equals(pkg)){
            note.append("核对可见的跳过文字和外层点击区。搜索、评论列表和短内容页面不操作。");
        }else if(RuleBook.TRIP.equals(pkg)){
            note.append("匹配角落的「跳过广告」和倒计时，核对开屏按钮标识及外层点击区。不按固定坐标点击。");
        }else if(rules.builtIn.apps.containsKey(pkg)||Local.set(this,Rules.PERSONAL).contains(pkg)){
            note.append("在启动页核对小型角落按钮、跳过文字和应用内的可点击区域。");
        }
        if(source!=null)note.append("\n\n社区 v").append(rules.remote.version).append(" · ")
                .append(source.tests.size()).append(" 个兼容条件，按当前页面和控件逐一核对。");
        else note.append("\n\n本机没有此应用的兼容社区条件。");
        if(Local.set(this,Rules.PERSONAL).contains(pkg))note.append("\n已加入本机增强。");
        alert(name,note.toString().trim(),"知道了",null);
    }
    private void about(){
        alert("规则来源与隐私","同一应用可以同时使用内置规则与兼容社区条件。首页按应用去重。只在打开应用后的短时间内匹配角落按钮。\n\n点更新后，通过 HTTPS 从 Lin-arm / GKD_subscription（667）下载订阅，先尝试 Cloudflare Pages，失败再试 GitHub。服务方可见网络地址。不会发送应用列表、页面文字、截图或示范。\n\n只启用兼容的开屏条件，不运行外部脚本或坐标指令。版本由社区维护者决定。更新失败会保留原规则。","知道了",null);
    }
}
