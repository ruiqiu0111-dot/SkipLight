package cn.skiplight.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.util.*;

public class FocusedRulesTest {
    static final String Q=RuleBook.ZH,F=RuleBook.TRIP;
    private RuleBook.Entry builtin(String pkg)throws IOException{
        try(Reader r=new InputStreamReader(new FileInputStream("src/main/assets/splash-rules.tsv"),"UTF-8")){
            return RuleBook.builtIn(r).apps.get(pkg);
        }
    }
    private static int source(RuleBook.Entry e,String page,String id,String t,String d,int n,long age){
        return e.source(page,id,t,d,n,age,174,74,true,"android.widget.TextView");
    }
    private static RuleBook demo()throws IOException{
        return RuleBook.fromFeed("{id:667,version:45,apps:[{name:'示例',id:'"+Q+"',groups:[{name:'开屏广告',"
                +"resetMatch:'app',matchTime:10000,actionMaximum:1,rules:[{excludeActivityIds:['.OtherActivity'],"
                +"matches:'([vid=\"btn_skip\"][visibleToUser=true]) || ([text*=\"跳过\"][text.length<10][width<500 && height<300][visibleToUser=true])'}]}]}]}");
    }
    @Test public void zhihuExactIdAndExclusions()throws Exception{
        RuleBook.Entry a=builtin(Q);
        String id=Q+":id/btn_skip";
        assertEquals(RuleBook.LOCAL,source(a,Q+".HomeActivity",id,"跳过","",50,4010));
        for(String bad:new String[]{"","btn_skip","com.fake:id/btn_skip",id+"_offer"})
            assertEquals(RuleBook.NONE,source(a,Q+".HomeActivity",bad,"跳过","",50,4010));
        for(String page:new String[]{".app.SearchActivity",".comment.ui.activity.CommentListActivity",
                ".feature.short_container_feature.ui.ShortContainerHostActivity",".LoginActivity"}){
            assertEquals(RuleBook.NONE,source(a,Q+page,id,"跳过","",2,144));
        }
        for(String unsafe:new String[]{"跳过片头","跳过并领取","支付","下载",""})
            assertEquals(RuleBook.NONE,source(a,Q+".Home",id,unsafe,"",50,200));
    }
    @Test public void fliggyAllowsOnlyIndependentAdLabelsOnBusyPages()throws Exception{
        RuleBook.Entry a=builtin(F);
        for(String t:new String[]{"跳过广告","5s｜跳过广告","跳过广告 3秒"}){
            assertEquals(RuleBook.LOCAL,source(a,F+".MainActivity","",t,"",62,3600));
        }
        assertEquals(RuleBook.LOCAL,source(a,F+".MainActivity","","跳过","跳过广告",62,4200));
        for(String t:new String[]{"跳过","关闭","跳过片头","跳过广告并打开","跳过商家广告","立即领取","5s","跳过广告 36s"}){
            assertEquals(RuleBook.NONE,source(a,F+".MainActivity","",t,"",62,3600));
        }
        assertEquals(RuleBook.NONE,source(a,F+".MainActivity","","跳过广告","下载",50,2021));
        assertEquals(RuleBook.NONE,source(a,F+".MainActivity","","跳过广告","",4,5500));
        assertEquals(RuleBook.NONE,source(a,F+".CheckoutActivity","","跳过广告","",1,124));
    }
    @Test public void requireRealPackageAndVisibleLabelForTripIds()throws Exception{
        RuleBook.Entry a=builtin(F);
        for(String vid:new String[]{"splash_biz_skip_ad","splash_skip_hint_tv","ksad_splash_skip_left_view",
                "ksad_splash_skip_right_view","ksad_splash_circle_skip_left_view","ksad_splash_circle_skip_right_view",
                "anythink_myoffer_splash_skip","sdm_myoffer_splash_skip"}){
            String id=F+":id/"+vid;
            assertEquals(RuleBook.LOCAL,source(a,F+".Home",id,"跳过","",45,3700));
            for(String bad:new String[]{"","跳过片头","跳过并领取","查看详情","立即下载"}){
                assertEquals(RuleBook.NONE,source(a,F+".Home",id,bad,"",45,3700));
            }
            assertEquals(RuleBook.NONE,source(a,F+".Home","com.another:id/"+vid,"跳过","",45,3700));
        }
    }
    @Test public void matchedParentMustStillBelongToTheSameButton(){
        assertTrue(RuleBook.expectedParent(Q,Q+":id/btn_skip",Q+":id/btn_skip_hot_zone"));
        assertFalse(RuleBook.expectedParent(Q,Q+":id/btn_skip",Q+":id/btn_skip_invisible"));
        assertTrue(RuleBook.expectedParent(F,F+":id/splash_skip_hint_tv",F+":id/splash_biz_skip_ad"));
        assertFalse(RuleBook.expectedParent(F,F+":id/splash_skip_hint_tv",F+":id/download"));
        assertFalse(RuleBook.expectedParent(F,F+":id/splash_skip_hint_tv","other.demo:id/splash_biz_skip_ad"));
        assertFalse(RuleBook.appExitId(Q,Q+":id/btn_skip_invisible"));
        assertFalse(RuleBook.appExitId(F,F+":id/ms_reward_skip_button"));
    }
    @Test public void combinedRuleActuallyRunsAndCacheRestores()throws Exception{
        RuleBook remote=demo();
        RuleBook.Entry saved=RuleBook.decode(remote.encode()).apps.get(Q);
        assertEquals(2,saved.tests.size());
        for(RuleBook.Entry base:new RuleBook.Entry[]{builtin(Q),RuleBook.personal(Q)}){
            RuleBook.Entry e=base.supplement(saved);
            assertEquals(RuleBook.COMMUNITY,source(e,Q+".MainActivity",Q+":id/btn_skip","跳过","",60,4700));
            assertEquals(RuleBook.COMMUNITY,source(e,Q+".SplashActivity","","跳过","",3,700));
            assertEquals(RuleBook.LOCAL,source(e,Q+".OtherActivity",Q+":id/btn_skip","跳过","",60,4700));
            assertEquals(RuleBook.NONE,source(e,Q+".app.SearchActivity",Q+":id/btn_skip","跳过","",2,350));
        }
        RuleBook.Entry other=builtin(F);
        assertSame(other,other.supplement(saved));
    }
    @Test public void subscriptionCannotAuthorizeDangerousText()throws Exception{
        RuleBook.Entry e=demo().apps.get(Q);
        for(String text:new String[]{"领取","允许访问","跳过并立即下载","跳过片尾",""}){
            assertEquals(RuleBook.NONE,source(e,Q+".SplashActivity",Q+":id/btn_skip",text,"",5,617));
        }
    }
}
