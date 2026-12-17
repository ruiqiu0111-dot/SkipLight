package cn.skiplight.fixture;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.util.Log;

/** Separate process and UID, no cooperation with SkipService, only a recipient of clicks. */
public class AdActivity extends Activity {
    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        String mode=getIntent().getStringExtra("mode");
        final String kind=mode==null?"teach":mode;
        if(kind.startsWith("rule_")){
            ruleScene(kind);
            return;
        }
        FrameLayout body=new FrameLayout(this);body.setBackgroundColor(0xfff4f7fd);
        boolean logo=kind.equals("x")||kind.equals("genericX")||kind.equals("bannerClose")
                ||kind.equals("iconNoAd")||kind.equals("darkClose")||kind.equals("brightX")
                ||kind.equals("outlineX")||kind.equals("bigX");
        boolean learnedShape=kind.matches("teach|otherPage|moved");
        boolean canvas=logo||kind.startsWith("ocr")||learnedShape||kind.equals("changed")
                ||kind.equals("secure")||kind.equals("descriptionOnly");
        boolean ad=!kind.matches("genericX|bare|teach|otherPage|moved|changed|countdown|intro|ocrBare|ocrTimed"
                +"|cornerNoAd|iconNoAd|downloadCard|campaign|nativePlayerClose|nativeGuide|nativeFeed|adidBare|flipAd|swipeAd|swipeHelp|bannerClose|lateExplicit|interests");
        TextView info=new TextView(this);info.setTextSize(22);info.setGravity(Gravity.CENTER);
        info.setText(kind.equals("pay")?"支付密码":kind.equals("guide")?"登录引导":"SAMPLE");
        if(kind.equals("privacy"))info.setText("个人信息保护指引");
        if(kind.equals("terms"))info.setText("服务条款");
        if(kind.equals("permission"))info.setText("允许访问您的位置");
        if(kind.equals("campaign"))info.setText("活动说明");
        if(kind.equals("nativeGuide"))info.setText("新用户福利说明");
        if(kind.equals("nativeFeed"))info.setText("今日推荐");
        if(kind.equals("videoNotSkippable"))info.setText("广告 · 暂不支持跳过");
        if(kind.equals("popup"))info.setText("限时活动");
        if(kind.equals("flipAd"))info.setText("翻转手机\n跳转至详情页面或第三方应用");
        if(kind.equals("swipeAd"))info.setText("向上滑动\n跳转详情页或第三方应用");
        if(kind.equals("swipeHelp"))info.setText("向上滑动");
        if(kind.equals("interests"))info.setText("选择兴趣");
        if(kind.equals("edit")){EditText input=new EditText(this);input.setHint("搜索");body.addView(input,-1,-2);}
        body.addView(info,-1,-1);
        if(ad){
            TextView tag=new TextView(this);tag.setText(kind.equals("interactive")?"互动广告":"广告");tag.setTextSize(18);
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.START|Gravity.TOP);
            lp.setMargins(dp(26),dp(38),0,0);body.addView(tag,lp);
            if(kind.equals("ocrContextGone"))tag.postDelayed(()->tag.setText("帮助"),1150);
        }
        final String value=kind.equals("countdown")?"5s | 跳过":kind.equals("countdownBottom")?"3秒 | 跳过":
                kind.equals("timerCustom")?"2 秒 | 跳过":kind.equals("edgeTimer")?"5s | 跳过":kind.equals("intro")?"跳过片头":
                kind.equals("flipAd")?"关闭":kind.equals("swipeAd")||kind.equals("swipeHelp")?"跳过":
                kind.equals("descriptionOnly")?"":kind.equals("inlineDismiss")?"":
                kind.equals("parentSkip")?"跳过广告":kind.equals("adidBare")?"跳过":
                kind.matches("cornerNoAd|interactive|interests")?"跳过":kind.equals("downloadCard")?"立即下载":
                kind.equals("videoNotSkippable")?"继续观看":
                kind.equals("nativeGuide")?"跳过引导":kind.equals("nativeFeed")?"关闭":
                kind.equals("campaign")?"跳过活动说明":kind.equals("bigX")?"": 
                kind.equals("ocrContextGone")?"跳过":kind.equals("spaces")?"跳 过 | 4 秒":
                kind.equals("bracket")?"跳过（4秒）":kind.equals("delayed")?"跳过广告":
                kind.equals("ocrIntroEn")?"Skip intro":
                kind.equals("english")?"Skip Ad":kind.equals("bare")||kind.equals("ocrBare")?"跳过":
                kind.equals("ocrTimed")?"跳过 5s":kind.equals("ocrIntro")?"跳过片头":kind.equals("ocr")?"跳过广告":kind.equals("simple")?"跳过":"跳过广告";
        View button;
        if(canvas){
            button=new View(this){
                final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas c){
                    float w=getWidth(),h=getHeight();
                    int fill=kind.equals("brightX")?0xff1687ff:kind.equals("outlineX")?Color.WHITE:0xff203449;
                    paint.setColor(fill);c.drawRoundRect(0,0,w,h,h/2,h/2,paint);
                    paint.setColor(kind.equals("outlineX")?0xff203449:Color.WHITE);paint.setStrokeWidth(dp(3));
                    if(logo){
                        float r=w*.18f;
                        c.drawLine(w/2-r,h/2-r,w/2+r,h/2+r,paint);
                        c.drawLine(w/2+r,h/2-r,w/2-r,h/2+r,paint);
                    }else if(learnedShape){
                        c.drawCircle(w/2,h/2,dp(12),paint);paint.setColor(0xff203449);
                        c.drawRect(w/2-dp(6),h/2-dp(2),w/2+dp(6),h/2+dp(2),paint);
                    }else if(kind.equals("changed")){
                        c.drawRect(w/2-dp(9),h/2-dp(6),w/2+dp(9),h/2+dp(6),paint);
                    }else{
                        paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(dp(18));
                        c.drawText(value,w/2,h/2-(paint.ascent()+paint.descent())/2,paint);
                    }
                }
            };
            button.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }else{
            Button b=new Button(this);b.setAllCaps(false);b.setTextSize(15);b.setText(value);button=b;
        }
        if(kind.equals("descriptionOnly"))button.setContentDescription("Skip Ad");
        if(kind.equals("adidBare")){
            button.setContentDescription(null);
            button.setAccessibilityDelegate(new View.AccessibilityDelegate(){
                @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo node){
                    super.onInitializeAccessibilityNodeInfo(host,node);
                    node.setViewIdResourceName("cn.fixture:id/splash_skip");
                }
            });
        }
        if(kind.equals("bigX")||kind.equals("outlineX"))button.setContentDescription("关闭广告");
        if(kind.equals("descriptionOnly")||kind.equals("bigX")||kind.equals("outlineX"))
            button.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        if(kind.equals("parentSkip")){
            View leaf=button;
            LinearLayout wrapper=new LinearLayout(this);
            wrapper.setGravity(Gravity.CENTER);
            wrapper.addView(leaf,new LinearLayout.LayoutParams(-1,-1));
            leaf.setOnClickListener(null);leaf.setClickable(false);
            button=wrapper;
        }
        button.setOnClickListener(v->{
            Log.i("SkipFixture","CLICK "+kind);info.setText("RECEIVED");v.setVisibility(View.GONE);
        });
        final View clickTarget=button;
        int buttonWidth=logo?44:112, buttonHeight=logo?44:48;
        if(kind.equals("bigX")){buttonWidth=56;buttonHeight=56;}
        if(kind.equals("bannerClose")){buttonWidth=34;buttonHeight=34;}
        if(kind.equals("wideButton")){buttonWidth=250;buttonHeight=140;}
        int gravity=kind.equals("middle")||kind.equals("popup")?Gravity.CENTER:Gravity.TOP|Gravity.END;
        if(kind.equals("topLeft")||kind.equals("edgeTimer")||kind.equals("descriptionOnly")||kind.equals("adidBare"))gravity=Gravity.TOP|Gravity.START;
        if(kind.equals("bottomLeft")||kind.equals("cornerNoAd")||kind.equals("iconNoAd"))gravity=Gravity.BOTTOM|Gravity.START;
        if(kind.equals("bottomRight")||kind.equals("countdownBottom")||kind.equals("timerCustom")||kind.equals("darkClose"))gravity=Gravity.BOTTOM|Gravity.END;
        if(kind.equals("wideButton"))gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;
        FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(dp(buttonWidth),dp(buttonHeight),gravity);
        if(gravity== (Gravity.BOTTOM|Gravity.START))pos.setMargins(dp(20),0,0,dp(35));
        else if(gravity==(Gravity.BOTTOM|Gravity.END))pos.setMargins(0,0,dp(20),dp(35));
        else if(gravity==(Gravity.TOP|Gravity.START))pos.setMargins(dp(kind.equals("edgeTimer")?10:20),dp(35),0,0);
        else pos.setMargins(0,dp(35),dp(20),0);
        if(kind.equals("otherPage")){
            TextView title=new TextView(this);title.setText("Second screen");body.addView(title,-2,-2);
        }
        if(kind.equals("moved")){
            pos.gravity=Gravity.TOP|Gravity.START;
            pos.leftMargin=dp(24);
            body.setOnClickListener(v->Log.i("SkipFixture","CLICK "+kind));
        }
        if(kind.equals("twoCorners")){
            Button second=new Button(this);second.setAllCaps(false);second.setText("跳过广告");
            second.setOnClickListener(v->Log.i("SkipFixture","CLICK "+kind));
            FrameLayout.LayoutParams other=new FrameLayout.LayoutParams(dp(112),dp(48),Gravity.BOTTOM|Gravity.START);
            other.setMargins(dp(20),0,0,dp(35));body.addView(second,other);
        }
        if(kind.equals("inlineDismiss")){
            TextView card=new TextView(this);card.setText("广告推荐   ×");card.setTextSize(18);
            card.setContentDescription("推荐内容关闭");
            FrameLayout.LayoutParams cardPos=new FrameLayout.LayoutParams(-1,dp(130),Gravity.CENTER);
            card.setOnClickListener(v->Log.i("SkipFixture","CLICK "+kind));body.addView(card,cardPos);
        }
        if(kind.equals("videoNotSkippable")){
            clickTarget.setEnabled(false);clickTarget.setClickable(false);
        }
        if(kind.equals("nativeFeed")){
            clickTarget.setOnClickListener(v->Log.i("SkipFixture","CLICK "+kind));
        }
        if(kind.equals("inlineDismiss"))clickTarget.setVisibility(View.GONE);
        if(kind.equals("campaign")
                ||kind.equals("downloadCard")||kind.equals("wideButton")
                ||kind.equals("nativeGuide")||kind.equals("bannerClose")
                ||kind.equals("inlineDismiss")||kind.equals("popup")||kind.equals("videoNotSkippable")
                ||kind.equals("nativeFeed")||kind.equals("cornerNoAd")||kind.equals("iconNoAd")){
            body.setClickable(true);
            body.setOnClickListener(v->Log.i("SkipFixture","CLICK "+kind));
        }
        if(kind.equals("bannerClose")){
            FrameLayout banner=new FrameLayout(this);banner.setBackgroundColor(0xffddecff);
            TextView tag=new TextView(this);tag.setText("广告");tag.setTextSize(15);
            banner.addView(tag,-2,-2);banner.addView(clickTarget,pos);
            body.addView(banner,-1,dp(80));
        }else if(kind.equals("delayed")||kind.equals("tick")){
            if(kind.equals("tick")){
                TextView ticker=new TextView(this);ticker.setText("5s");
                body.addView(ticker,-2,-2);
                body.postDelayed(()->{
                    ticker.setText("4s");ticker.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED);
                },640);
            }
            body.postDelayed(()->body.addView(clickTarget,pos),1350);
        }else if(kind.equals("lateExplicit"))body.postDelayed(()->body.addView(clickTarget,pos),8100);
        else if(kind.equals("late"))body.postDelayed(()->body.addView(clickTarget,pos),6100);
        else if(kind.equals("covered")||kind.equals("away"))body.postDelayed(()->body.addView(clickTarget,pos),1250);
        else body.addView(clickTarget,pos);
        if(kind.equals("popup")){
            TextView dialog=new TextView(this);dialog.setText("限时特惠  立即领取");
            dialog.setGravity(Gravity.CENTER);dialog.setBackgroundColor(Color.WHITE);dialog.setClickable(true);
            dialog.setOnClickListener(v->Log.i("SkipFixture","CLICK "+kind));
            FrameLayout.LayoutParams dialogPos=new FrameLayout.LayoutParams(dp(290),dp(210),Gravity.CENTER);
            body.addView(dialog,dialogPos);
        }
        if(kind.equals("ambiguous")){
            Button other=new Button(this);other.setText("跳过广告");other.setOnClickListener(v->Log.i("SkipFixture","CLICK "+kind));
            FrameLayout.LayoutParams second=new FrameLayout.LayoutParams(dp(112),dp(48),Gravity.BOTTOM|Gravity.START);
            second.setMargins(dp(19),0,0,dp(40));body.addView(other,second);
        }
        if(kind.equals("ocrGone")){
            body.setOnClickListener(v->Log.i("SkipFixture","CLICK "+kind));
            body.postDelayed(()->clickTarget.setVisibility(View.INVISIBLE),700);
        }
        if(kind.equals("secure"))getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(body);Log.i("SkipFixture","OPEN "+kind);
    }

    /**
     * Isolated cases for package and resource-id rules. These run only in the
     * fixture app. They deliberately omit an "广告" marker unless the case is
     * testing a safety guard, so ordinary generic skip detection cannot qualify.
     */
    private void ruleScene(String kind){
        FrameLayout page=new FrameLayout(this);
        page.setBackgroundColor(0xfff4f7fd);
        TextView title=new TextView(this);
        title.setTextSize(22);title.setGravity(Gravity.CENTER);
        title.setTextColor(0xff29394a);
        if(kind.equals("rule_permission"))title.setText("允许访问您的位置");
        else if(kind.equals("rule_payment"))title.setText("支付密码");
        else if(kind.equals("rule_guide"))title.setText("选择兴趣");
        else title.setText("SAMPLE");
        page.addView(title,-1,-1);

        if(kind.equals("rule_full_parent")){
            page.setId(R.id.splash_skip_parent);
            page.setClickable(true);
            page.setOnClickListener(v->Log.i("SkipFixture","CLICK "+kind));
            TextView label=new TextView(this);
            label.setId(R.id.splash_skip_label);label.setText("跳过");
            label.setTextSize(16);label.setGravity(Gravity.CENTER);
            label.setTextColor(Color.WHITE);label.setBackgroundColor(0xff344b61);
            label.setClickable(false);
            FrameLayout.LayoutParams labelPos=new FrameLayout.LayoutParams(dp(112),dp(48),
                    Gravity.TOP|Gravity.END);
            labelPos.setMargins(0,dp(35),dp(20),0);
            page.addView(label,labelPos);
            Log.i("SkipFixture","OPEN "+kind);
            setContentView(page);return;
        }
        if(kind.equals("rule_duplicate")){
            addRuleControl(page,kind,"跳过",R.id.splash_skip_label,Gravity.TOP|Gravity.END);
            addRuleControl(page,kind,"跳过",R.id.splash_skip_label,Gravity.BOTTOM|Gravity.START);
        }else{
            final int controlId=R.id.splash_skip_label;
            final String label=kind.equals("rule_download")?"立即下载":
                    kind.equals("rule_intro")?"跳过片头":"跳过";
            final int gravity=kind.equals("rule_top_left")?Gravity.TOP|Gravity.START:
                    kind.equals("rule_bottom_right")?Gravity.BOTTOM|Gravity.END:
                    kind.equals("rule_bottom_left")?Gravity.BOTTOM|Gravity.START:
                            Gravity.TOP|Gravity.END;
            View button;
            if(kind.equals("rule_icon")){
                TextView icon=new TextView(this);
                icon.setText("");
                icon.setContentDescription(null);
                button=icon;
            }else{
                TextView text=new TextView(this);
                text.setText(label);
                text.setTextSize(16);text.setGravity(Gravity.CENTER);
                text.setTextColor(Color.WHITE);
                text.setBackgroundColor(0xff344b61);
                button=text;
            }
            // Bare corner cases have no ID hint; only the package rule can supply context.
            if(!kind.startsWith("rule_top_")&&!kind.startsWith("rule_bottom_"))button.setId(controlId);
            button.setClickable(true);
            button.setOnClickListener(v->{
                Log.i("SkipFixture","CLICK "+kind);
                v.setVisibility(View.GONE);
                if(kind.equals("rule_parent"))title.setText("RECEIVED");
            });
            if(kind.equals("rule_disabled"))button.setEnabled(false);
            if(kind.equals("rule_image")){
                button.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            if(kind.equals("rule_misleading")){
                ((TextView)button).setText("立即下载");
                button.setContentDescription("跳过");
            }
            if(kind.equals("rule_parent")||kind.equals("rule_nested")){
                LinearLayout parent=new LinearLayout(this);
                parent.setId(R.id.splash_skip_parent);
                parent.setGravity(Gravity.CENTER);
                parent.setClickable(true);
                parent.setBackgroundColor(0xff344b61);
                button.setBackgroundColor(Color.TRANSPARENT);
                button.setOnClickListener(null);button.setClickable(false);
                parent.setOnClickListener(v->{
                    Log.i("SkipFixture","CLICK "+kind);
                    v.setVisibility(View.GONE);title.setText("RECEIVED");
                });
                if(kind.equals("rule_nested")){
                    button.setId(View.NO_ID);
                    FrameLayout wrapper=new FrameLayout(this);
                    wrapper.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                    wrapper.addView(button,dp(112),dp(48));button=wrapper;
                }
                parent.addView(button,new LinearLayout.LayoutParams(dp(112),dp(48)));
                button=parent;
            }
            FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(dp(112),dp(48),gravity);
            if((gravity&Gravity.BOTTOM)==Gravity.BOTTOM)
                pos.setMargins(0,0,dp((gravity&Gravity.RIGHT)==Gravity.RIGHT?20:0),dp(35));
            else pos.setMargins(dp((gravity&Gravity.LEFT)==Gravity.LEFT?20:0),dp(35),
                    dp((gravity&Gravity.RIGHT)==Gravity.RIGHT?20:0),0);
            if(kind.equals("rule_countdown")){
                TextView countdown=(TextView)button;
                countdown.setText("5 s");
                page.addView(button,pos);
                page.postDelayed(()->{
                    countdown.setText("4 s | 跳过");
                    countdown.sendAccessibilityEvent(
                            android.view.accessibility.AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED);
                },700);
                Log.i("SkipFixture","OPEN "+kind);
                setContentView(page);return;
            }
            page.addView(button,pos);
        }
        Log.i("SkipFixture","OPEN "+kind);
        setContentView(page);
    }

    private void addRuleControl(FrameLayout page,String kind,String label,int id,int gravity){
        TextView button=new TextView(this);
        button.setId(id);button.setText(label);button.setTextSize(16);
        button.setGravity(Gravity.CENTER);button.setTextColor(Color.WHITE);
        button.setBackgroundColor(0xff344b61);button.setClickable(true);
        button.setOnClickListener(v->{
            Log.i("SkipFixture","CLICK "+kind);
            v.setVisibility(View.GONE);
        });
        FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(dp(112),dp(48),gravity);
        if((gravity&Gravity.BOTTOM)==Gravity.BOTTOM)
            pos.setMargins(dp(20),0,0,dp(35));
        else pos.setMargins(0,dp(35),dp(20),0);
        page.addView(button,pos);
    }
}
