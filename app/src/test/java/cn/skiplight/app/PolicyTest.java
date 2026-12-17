package cn.skiplight.app;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PolicyTest {
    @Test public void contract(){
        for(String label:new String[]{"跳过广告","关闭广告","跳过此广告","Skip Ad","SKIP ADS","5s | 跳过","跳过 ( 3 秒 )","Skip 5s","跳过3"})assertTrue(label,Policy.skip(label,false));
        for(String label:new String[]{"跳过片头","跳过引导","跳过教程","跳过登录","请勿跳过","安装","跳过并领取","Skip intro","Skip tutorial","Skip for now","跳过99秒","去下载","跳过广告进入支付","×","关闭","立即打开","跳过第1关"})assertFalse(label,Policy.skip(label,true));
        assertFalse(Policy.skip("跳过",false));assertTrue(Policy.skip("跳过",true));
        assertFalse(Policy.skip("Skip",false));assertTrue(Policy.skip("Skip",true));
    }
    @Test public void risks(){
        for(String label:new String[]{"付款","请输入密码","短信验证码","同意并继续","登录","隐私政策","skip intro","Payment","Skip tutorial","Sign in","Password"})assertTrue(label,Policy.risk(label));
        for(String p:new String[]{"com.tencent.mm","com.eg.bank","com.eg.payment","com.android.systemui","com.eg.keyboard","com.eg.authenticator","com.eg.wallet","android","com.android.settings"})assertTrue(p,Policy.denied(p,p));
        assertTrue(Policy.denied("cn.sample.abc","某某银行"));
        assertFalse(Policy.denied("cn.skiplight.fixture","SkipTest"));
        assertTrue(Policy.riskyPage("example.LoginActivity"));
    }
    @Test public void consentAndTimer(){
        for(String s:new String[]{"个人信息保护指引","服务条款","允许访问您的位置","同意","隐私声明","不同意","Privacy Policy","Consent"})assertTrue(s,Policy.risk(s));
        for(String s:new String[]{"3 秒","4s","跳过 4s","3S | 跳过","Skip 5"})assertTrue(s,Policy.ticking(s));
        for(String s:new String[]{"3","35s","验证码4","同意","跳过片头","5s以后继续","跳过","123456"})assertFalse(s,Policy.ticking(s));
    }
    @Test public void campaignContext(){
        assertTrue(Policy.gestureHint("翻转手机"));
        assertTrue(Policy.gestureHint("向上滑动"));
        assertTrue(Policy.landingHint("跳转详情页或第三方应用"));
        assertFalse(Policy.landingHint("向上滑动"));
        assertFalse(Policy.landingHint("点击跳转"));
        assertTrue(Policy.adTag("品牌推广"));
        assertFalse(Policy.adTag("关闭推广"));
    }
    @Test public void splashIsConstrained(){
        assertTrue(Policy.splashPage("com.demo.app.splash.SplashActivity"));
        assertFalse(Policy.splashPage("com.demo.app.MainActivity"));
        assertFalse(Policy.splashPage("com.demo.onboarding.SplashActivity"));
        assertTrue(Policy.onboarding("欢迎使用"));
        assertTrue(Policy.onboarding("新用户引导"));
        assertFalse(Policy.onboarding("品牌推广"));
    }
    @Test public void commercialCaptions(){
        assertTrue(Policy.adTag("互动广告"));
        assertTrue(Policy.explicitExit("跳过广告"));
        assertTrue(Policy.explicitExit("Skip Ads"));
        assertFalse(Policy.explicitExit("跳过"));
        assertFalse(Policy.explicitExit("跳过 3s"));
        assertFalse(Policy.explicitExit("跳过广告去下载"));
        assertTrue(Policy.onboarding("选择兴趣"));
        assertTrue(Policy.onboarding("选择你感兴趣的内容"));
    }
    @Test public void teachingUsesOldRecords(){
        java.nio.ByteBuffer b=java.nio.ByteBuffer.allocate(12+256);
        b.putFloat(621f/720).putFloat(243f/1560).putFloat(720f/1560);
        String old="ab34-"+java.util.Base64.getEncoder().encodeToString(b.array());
        LessonPoint point=LessonPoint.read(old);
        assertNotNull(point);assertTrue(point.covers(720,1560,621,243,138,66));
        assertTrue(point.covers(720,1560,606,243,138,66));
        assertFalse(point.covers(720,1560,532,243,138,66));
        assertFalse(point.covers(720,1560,621,320,138,66));
        assertFalse(point.covers(720,1280,621,243,138,66));
        assertNull(LessonPoint.read(""));assertNull(LessonPoint.read("aff0-bad"));
        assertNull(LessonPoint.read("x"+old));
    }
    @Test public void teachingRequiresLiteralLabel(){
        assertTrue(LessonPoint.bare("跳过",""));
        assertTrue(LessonPoint.bare("","跳过"));assertTrue(LessonPoint.bare("跳 过","跳过按钮"));
        assertFalse(LessonPoint.bare("跳过片头",""));
        assertFalse(LessonPoint.bare("跳过","立即下载"));assertFalse(LessonPoint.bare("领取","跳过"));
        assertFalse(LessonPoint.bare("跳过登录",""));assertFalse(LessonPoint.bare("×",""));
    }
    @Test public void followWithLiveLabelOnly(){
        java.nio.ByteBuffer b=java.nio.ByteBuffer.allocate(12+256);
        b.putFloat(621f/720).putFloat(243f/1560).putFloat(720f/1560);
        String key="deadbeef-"+java.util.Base64.getEncoder().encodeToString(b.array());
        LessonPoint moving=LessonPoint.read(key,true), fixed=LessonPoint.read(key,false);
        assertTrue(moving.follows(720,1560,105,243,138,66));
        assertTrue(moving.follows(720,1560,105,1350,138,66));
        assertFalse(fixed.follows(720,1560,105,243,138,66));
        assertTrue(fixed.follows(720,1560,621,243,138,66));
        assertFalse(moving.follows(720,1560,360,700,138,66));
        assertFalse(moving.follows(720,1560,491,243,138,66));
        assertFalse(moving.follows(720,1560,520,243,611,66));
        assertFalse(LessonPoint.bare("领取","跳过"));
        assertTrue(Policy.riskyPage("a.account.interest.InterestActivity"));
        assertTrue(Policy.onboarding("兴趣领域"));
    }
    @Test public void timedForms(){
        for(String s:new String[]{"跳过 00:04","00：13｜跳过","跳过: 4s","跳 过 5秒","关闭广告"})assertTrue(s,Policy.skip(s,false));
        for(String s:new String[]{"跳过 00:19","跳过 05:32","跳过 01:00","3秒后可跳过","跳过并打开","跳过片头"})assertFalse(s,Policy.skip(s,true));
    }

    @Test public void position(){
        assertTrue(Policy.fits(610,165,200,90,720,1560));
        assertTrue(Policy.corner(140,1380,720,1560));
        assertFalse(Policy.corner(360,780,720,1560));
        assertFalse(Policy.corner(710,25,720,1560));
        assertFalse(Policy.corner(650,780,720,1560));
        assertFalse(Policy.corner(1300,60,1560,720));
        assertFalse(Policy.fits(610,165,420,95,720,1560));
    }
    @Test public void bounded(){
        assertTrue(Policy.within(0));assertTrue(Policy.within(5499));assertFalse(Policy.within(5500));assertFalse(Policy.within(-1));
    }

    @Test public void marker(){
        assertTrue(Policy.adTag("广告"));assertTrue(Policy.adTag("AD"));
        assertFalse(Policy.adTag("去广告"));assertFalse(Policy.adTag("广告设置"));
        assertTrue(Policy.skipId("cn.app:id/splash_skip"));
        assertFalse(Policy.skipId("cn.app:id/tutorial_skip"));
    }
}
