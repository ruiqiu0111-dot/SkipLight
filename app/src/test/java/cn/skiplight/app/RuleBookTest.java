package cn.skiplight.app;
import java.io.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class RuleBookTest {
    private static final String SOURCE="{id:667,version:701,apps:[{id:'org.example.demo',name:'示例',groups:["
            +"{name:'开屏广告',matchTime:7000,actionMaximum:1,resetMatch:'app',rules:["
            +"{matches:'[text*=\"跳过\"][text.length<10][width<500 && height<300][visibleToUser=true]'}]}]}]}";
    private static void reject(String v){
        try{RuleBook.fromFeed(v);fail("unsafe input accepted");}catch(IOException expected){}
    }
    @Test public void catalog()throws Exception{
        try(Reader r=new InputStreamReader(new FileInputStream("src/main/assets/splash-rules.tsv"),"UTF-8")){
            RuleBook b=RuleBook.builtIn(r);assertEquals(27,b.apps.size());
            for(String name:new String[]{"com.sina.weibo","com.taobao.trip","com.zhihu.android"}){
                RuleBook.Entry e=b.apps.get(name);assertNotNull(e);assertTrue(e.core);
                assertTrue(e.matches(name+".MainActivity","","跳过","",4,110,180,77,true));
                assertTrue(e.matches(name+".SplashActivity","","跳过广告","",5,500,159,55,true));
                assertFalse(e.matches(name+".MainActivity","","跳过","",8,300,180,77,true));
                assertFalse(e.matches(name+".MainActivity","","跳过","",3,2800,180,77,true));
                assertFalse(e.matches(name+".LoginActivity","","跳过","",1,110,180,77,true));
                assertFalse(e.matches(name+".SplashActivity","","跳过片头","",2,110,180,77,true));
                assertFalse(e.matches(name+".SplashActivity","","立即下载","跳过",2,110,180,77,true));
            }
            for(RuleBook.Entry app:b.apps.values())assertTrue(app.matches("demo.SplashActivity","","跳过","",3,710,122,56,true));
        }
    }
    @Test public void extraLaunchOnlyAcceptsIndependentVisibleLabels(){
        RuleBook.Entry rule=RuleBook.nativeLaunch("com.travel");
        for(String value:new String[]{"跳过","跳 过","跳过广告"}){
            assertTrue(rule.matches("com.travel.Welcome","",value,"",3,100,120,40,true));
            assertTrue(rule.matches("com.travel.SplashActivity","",value,"",6,2199,120,40,true));
        }
        for(String bad:new String[]{"跳过片头","跳过并领取","立即下载","跳过新手","关闭","×",""}){
            assertFalse(rule.matches("com.travel.Welcome","com.travel:id/tt_splash_skip_btn",bad,"",2,150,120,40,true));
        }
        assertFalse(rule.matches("com.travel.Welcome","","跳过","下载",2,150,120,40,true));
        assertFalse(rule.matches("com.travel.Welcome","","立即下载","跳过",2,150,120,40,true));
    }
    @Test public void extraLaunchHasShortDeadlineAndNoHomeScreen(){
        RuleBook.Entry rule=RuleBook.nativeLaunch("com.travel");
        for(String page:new String[]{"com.travel.MainActivity","com.travel.Profile","com.travel.GuideActivity","com.travel.LoginActivity","com.travel.AdActivity",""})
            assertFalse(rule.sparse(page,2,100));
        assertFalse(rule.sparse("com.travel.Welcome",2,2200));
        assertFalse(rule.sparse("com.travel.Welcome",7,20));
        assertFalse(rule.sparse("com.travel.Welcome",2,-1));
        assertFalse(RuleBook.nativeLaunch("com.qiyi.video").overlayClose("关闭","",true,true,1050));
    }
    @Test public void overlayNeedsBothAdCues(){
        RuleBook.Entry video=RuleBook.personal("com.qiyi.video");
        assertTrue(video.overlayClose("关闭","",true,true,5290));
        assertFalse(video.overlayClose("关闭","",true,false,5290));
        assertFalse(video.overlayClose("关闭","",false,true,5290));
        assertFalse(video.overlayClose("关闭","下载",true,true,5290));
        assertFalse(video.overlayClose("关闭","",true,true,5600));
        assertFalse(RuleBook.personal("org.other").overlayClose("关闭","",true,true,500));
    }
    @Test public void requiresExplicitNativeId(){
        RuleBook.Entry e=RuleBook.personal("org.demo");
        String id="org.demo:id/tt_splash_skip_btn";
        assertTrue(e.matches("demo.SplashActivity",id,"","",1,100,150,75,true));
        for(String v:new String[]{"org.demo:id/skip","other.app:id/tt_splash_skip_btn","org.demo:id/tt_splash_skip_btn_download"})
            assertFalse(e.matches("demo.SplashActivity",v,"","",1,100,150,75,true));
        assertFalse(e.matches("demo.MainActivity",id,"","",1,100,150,75,true));
        assertFalse(e.matches("demo.SplashActivity",id,"","",1,100,150,75,false));
        assertFalse(e.matches("demo.SplashActivity",id,"立即领取","",1,100,150,75,true));
    }
    @Test public void downloadedConditionsOnlyNarrowLiveText()throws Exception{
        RuleBook pack=RuleBook.fromFeed(SOURCE);
        assertEquals(701,pack.version);RuleBook.Entry e=pack.apps.get("org.example.demo");
        assertTrue(e.online);assertTrue(e.matches("demo.SplashActivity","","跳过","",2,400,200,60,true));
        assertFalse(e.matches("demo.MainActivity","","跳过","",2,400,200,60,true));
        assertFalse(e.matches("demo.SplashActivity","","跳过","",2,400,500,60,true));
        assertFalse(e.matches("demo.SplashActivity","","跳过","",2,400,200,300,true));
        assertFalse(e.matches("demo.SplashActivity","","跳过","下载",2,400,200,60,true));
    }
    @Test public void noUntrustedActionsOrSelectorRelaxation(){
        for(String s:new String[]{"{}","<html>504</html>",SOURCE+"junk",SOURCE.replace("667","555"),
                SOURCE.replace("701","-5"),SOURCE.replace("开屏广告","权限提示"),
                SOURCE.replace("org.example.demo","com.test.bank"),SOURCE.replace("matches:","action:'back',matches:"),
                SOURCE.replace("matches:","excludeActivityIds:['X'],matches:"),SOURCE.replace("matches:","enable:false,matches:"),
                SOURCE.replace("text*=","text~="),SOURCE.replace("跳过","领取"),
                SOURCE.replace("width<500","width<800"),SOURCE.replace("rules:","enable:false,rules:"),
                SOURCE.replace("resetMatch:'app'","resetMatch:'activity'")})reject(s);
    }
    @Test public void cacheDetectsDamage()throws Exception{
        RuleBook b=RuleBook.fromFeed(SOURCE);byte[] file=b.encode();
        assertEquals(b.version,RuleBook.decode(file).version);
        assertEquals(b.apps.keySet(),RuleBook.decode(file).apps.keySet());
        file[file.length/2]^=1;
        try{RuleBook.decode(file);fail("corrupt data");}catch(IOException expected){}
    }
    @Test public void invalidLocalEntries()throws Exception{
        for(String t:new String[]{"","org.demo\t测试\t-\topen","com.example.bank\t测试\t-\tcore",
                "org.demo\t测试\t-\tcore\norg.demo\t测试\t-\tcore"}){
            try{RuleBook.builtIn(new StringReader(t));fail("invalid app");}catch(IOException expected){}
        }
    }
}
