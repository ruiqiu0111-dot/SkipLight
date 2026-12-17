package cn.skiplight.app;

import android.os.Bundle;
import android.view.*;
import android.widget.*;
import android.graphics.*;

/** Trial windows use the real service. No automatic timer pretends a click happened. */
public final class PracticeActivity extends Ui {
    static boolean running;
    static int serial;
    boolean done;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        int type=getIntent().getIntExtra("kind",0);
        FrameLayout screen=new FrameLayout(this);
        LinearLayout guide=col();guide.setGravity(Gravity.CENTER);pad(guide,28,30);
        guide.addView(new Flight(this,true),dp(98),dp(98));
        guide.addView(text(type==0?"控件演示":type==1?"图片文字演示":"图标演示",26,INK,true));
        TextView explain=text("这是轻跃内置的模拟广告。\n等待自动跳过，或点右上角手动结束。\n本页不会计入统计。",15,SUB,false);
        explain.setGravity(Gravity.CENTER);add(guide,explain,20);
        screen.addView(guide,-1,-1);
        TextView tag=text("广告",13,SUB,false);pad(tag,10,6);tag.setBackground(shape(PALE,12));
        FrameLayout.LayoutParams tl=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START);
        tl.setMargins(dp(20),dp(32),0,0);screen.addView(tag,tl);
        View skip;
        if(type==0){
            skip=button("跳过广告",false,v->finishDemo());
        }else{
            skip=new View(this){
                final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas canvas){
                    float w=getWidth(),h=getHeight();
                    brush.setColor(DEEP);brush.setStyle(Paint.Style.FILL);
                    canvas.drawRoundRect(0,0,w,h,h/2,h/2,brush);
                    brush.setColor(WHITE);
                    if(type==1){
                        brush.setTextAlign(Paint.Align.CENTER);brush.setTextSize(dp(17));brush.setFakeBoldText(true);
                        canvas.drawText("跳过广告",w/2,h/2-(brush.ascent()+brush.descent())/2,brush);
                    }else{
                        brush.setStrokeWidth(dp(3));float a=w*.18f;
                        canvas.drawLine(w/2-a,h/2-a,w/2+a,h/2+a,brush);
                        canvas.drawLine(w/2+a,h/2-a,w/2-a,h/2+a,brush);
                    }
                }
            };
            skip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            skip.setOnClickListener(v->finishDemo());
        }
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(type==2?42:102),dp(type==2?42:48),Gravity.TOP|Gravity.END);
        lp.setMargins(0,dp(28),dp(16),0);screen.addView(skip,lp);
        setContentView(screen);
    }
    void finishDemo(){
        if(done)return;
        done=true;running=false;
        LinearLayout page=page();page.setGravity(Gravity.CENTER);
        page.addView(new Flight(this,true),dp(86),dp(86));
        page.addView(text("已收到点击",26,INK,true));
        TextView b=button("回到轻跃",true,v->finish());add(page,b,30);
    }
    @Override protected void onResume(){super.onResume();running=!done;serial++;}
    @Override protected void onPause(){running=false;super.onPause();}
}
