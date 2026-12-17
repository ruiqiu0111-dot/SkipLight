package cn.skiplight.app;

import java.util.Locale;
import java.util.regex.Pattern;

/** No OS dependencies. An isolated "skip" needs separate advertising context. */
final class Policy {
    static final int WINDOW_MS = 5500, EXTENDED_MS=15000;
    static boolean splashPage(String name) {
        String page=name.toLowerCase(Locale.ROOT);
        return (page.endsWith("splashactivity")||page.endsWith("splashadactivity")||
                page.endsWith(".splashscreen")||page.endsWith(".adactivity"))&&!riskyPage(name);
    }
    static boolean onboarding(String text){
        return text.contains("选择兴趣")||text.contains("感兴趣的内容")||text.contains("偏好设置")||
                text.contains("新手")||text.contains("新用户")||text.contains("引导")||
                text.contains("滑动了解")||text.contains("开始体验")||text.contains("下一步")||
                text.contains("欢迎使用")||text.contains("立即体验")||text.contains("功能介绍")||
                INTRO.matcher(text).find();
    }
    static boolean gestureHint(String s) {
        return s.contains("翻转手机")||s.contains("摇一摇")||s.contains("向上滑动")||s.contains("扭动手机")
                ||s.contains("扭一扭")||s.contains("倾斜或点击");
    }
    static boolean landingHint(String s) {
        return s.contains("跳转")&&(s.contains("第三方应用")||s.contains("第三方APP")||s.contains("广告详情"));
    }
    private static final String TIMER = "(?:(?:[0-9]|1[0-5])(?:秒|s|sec)?|00[:：](?:0[0-9]|1[0-5]))";
    private static final Pattern SPACE=Pattern.compile("[\\s\\u00a0\\u3000|｜·()（）【】\\[\\]/,，]+");
    private static final Pattern COLON=Pattern.compile("(?<![0-9])[:：]|[:：](?![0-9])");
    private static final Pattern INTRO=Pattern.compile("tutorial|onboarding|get started|next step|welcome to|兴趣领域|兴趣推荐|兴趣偏好|选择喜好|精选博主|设置偏好|完善资料|选择你的兴趣|选择你喜欢",Pattern.CASE_INSENSITIVE);
    private static final Pattern SKIP = Pattern.compile("(?:"+ TIMER +")?(?:跳过(?:此)?(?:广告)?|关闭广告|skip(?:ad|ads|advertisement)?)(?:" + TIMER + ")?");
    private static final Pattern RISK = Pattern.compile("支付|转账|收款|付款|密码|验证码|指纹|人脸验证|刷脸|授权|协议|登录|注册|隐私政策|同意并|开户|银行卡|确认购买|去结算|跳过片头|跳过片尾|跳过引导|跳过教程|跳过新手|密码管理|\\b(?:password|pin|otp|login|sign in|permission|authorize|payment|checkout|skip intro|skip tutorial|terms of service)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern FINANCE = Pattern.compile("bank|wallet|pay(?:ment|pal)?|alipay|finance|mobilebank|stocktrade|authenticator|keychain|password|keepass|creditcard|securid|icbc|cmbchina|cmb\\.pb|ccb\\.ccb|com\\.boc|abchina|955|unionpay|com\\.tencent\\.mm$|com\\.tencent\\.wework$|com\\.android\\.|com\\.google\\.android\\.(?:permission|packageinstaller|inputmethod|apps\\.authenticator)|systemui|permissioncontroller|packageinstaller|\\.settings(?:\\.|$)|launcher|keyguard|keyboard|inputmethod|securitycenter",Pattern.CASE_INSENSITIVE);
    static boolean denied(String pkg, String label) {
        return pkg == null || pkg.isEmpty() || "android".equals(pkg) || FINANCE.matcher(pkg).find()
                || label.matches(".*(?:银行|支付|钱包|理财|证券|金融|信用卡|保险|借贷|密码|验证器|身份认证|云闪付|微信|数字人民币|手机管家|系统设置|输入法).*");
    }
    private static final Pattern CONSENT = Pattern.compile(
            "隐私|个人信息保护|个人信息处理|用户须知|服务条款|使用条款|服务规则|同意并|同意且|不同意|接受条款|权限申请|申请权限|允许访问|是否允许|请求访问|开启定位|允许使用|请阅读并|我已阅读"
            +"|\\b(?:privacy|personal information|terms of use|allow access|consent|agree and continue|accept all)\\b",Pattern.CASE_INSENSITIVE);
    private static final Pattern CONSENT_BUTTON=Pattern.compile("同意|我同意|同意使用|同意继续|允许|拒绝|接受");
    private static final Pattern AD_LABEL=Pattern.compile("广告|广告剩余[0-9]{1,2}秒|ad|advertisement|sponsored|广告反馈|广告详情|广告信息|推广广告|品牌推广|商业推广|广告推广|互动广告|广告标识");
    private static final Pattern CLOSE=Pattern.compile("(?i)×|✕|x|关闭|close|关闭按钮|关闭广告");
    private static final Pattern RISKY_PAGE=Pattern.compile("login|sign.?in|payactivity|password|passcode|permission|onboard|tutorial|biometric|checkout|register|keyguard|authactivity|grantpermission|consent|fingerprint|privacy|agreement|termsactivity|interestactivity|account[.]recommend|guideactivity",Pattern.CASE_INSENSITIVE);
    private static final Pattern SKIP_ID=Pattern.compile("(?:splash|advert|ad_|_ad|tt_).*skip|skip.*(?:splash|advert|_ad)",Pattern.CASE_INSENSITIVE);
    static boolean risk(String raw) {
        if(raw.isEmpty())return false;
        return RISK.matcher(raw).find() || CONSENT.matcher(raw).find()
                || CONSENT_BUTTON.matcher(raw.trim()).matches();
    }
    static boolean ticking(String text) {
        if(text.length()>24)return false;
        String timer=compact(text);
        return timer.matches("(?:[0-9]|1[0-5])(?:秒|s|sec)") ||
                (timer.matches(".*[0-9].*") && SKIP.matcher(timer).matches());
    }
    static String compact(String text) {
        if(text.isEmpty())return "";
        return COLON.matcher(SPACE.matcher(text.toLowerCase(Locale.ROOT)).replaceAll("")).replaceAll("");
    }
    static boolean adTag(String raw) {
        if (raw.isEmpty()||raw.length()>26) return false;
        return AD_LABEL.matcher(compact(raw)).matches();
    }

    static boolean explicitExit(String text) {
        if(!skip(text,false))return false;
        String s=compact(text);
        return s.contains("广告")||s.contains("skipad");
    }
    static boolean skip(String text, boolean ad) {
        if(text.isEmpty() || text.length()>30) return false;
        String s=compact(text);
        if (!SKIP.matcher(s).matches()) return false;
        return ad || s.contains("广告") || s.contains("skipad") || s.matches(".*[0-9].*");
    }
    static boolean skipId(String id) {
        return !id.isEmpty()&&SKIP_ID.matcher(id).find();
    }
    static boolean corner(int x,int y,int width,int height) {
        if (width<240 || height<width || x<width*.022 || x>width*.978 || y<height*.029 || y>height*.955) return false;
        return (x<width*.32 || x>width*.68) && (y<height*.255 || y>height*.745);
    }

    static boolean fits(int x,int y,int w,int h,int width,int height) {
        return corner(x,y,width,height) && w>=width*.025 && w<=width*.36 && h>=width*.015 && h<=width*.17;
    }
    static boolean icon(String label) {
        return !label.isEmpty()&&CLOSE.matcher(label).matches();
    }
    static boolean riskyPage(String name) {
        return RISKY_PAGE.matcher(name).find();
    }
    static boolean within(long elapsed) { return elapsed>=0 && elapsed<WINDOW_MS; }
}
