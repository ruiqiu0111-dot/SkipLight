package cn.skiplight.app;

import android.os.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;

public final class MarkActivity extends Ui {
    private String pkg;
    private Bitmap image;
    private Patch selected;
    private final Handler timer=new Handler(Looper.getMainLooper());
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(!Local.Lesson.ready()){finish();return;}
        pkg=Local.Lesson.target;image=Local.Lesson.frame;
        LinearLayout body=col();pad(body,16,14);
        body.addView(text("标记跳过按钮",21,INK,true));
        add(body,text("在画面四角点选按钮中心，拖动可微调。下次优先匹配标记位置的“跳过”，其他样式会核对画面。",14,SUB,false),8);
        TextView save=button("保存示范",true,v->{
            if(!Local.Lesson.armed(pkg)||selected==null||!Local.allowed(this,pkg)){finish();return;}
            String data=selected.save(image.getWidth(),image.getHeight());
            if(data.isEmpty()){toast("特征不足，请点在清晰的按钮上");return;}
            Local.prefs(this).edit().putString("mark:"+pkg,Local.Lesson.layout+data).apply();
            toast("已保存示范");Local.Lesson.clear();finish();
        });
        save.setEnabled(false);save.setAlpha(.45f);
        View photo=new View(this){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
            final RectF area=new RectF();
            @Override protected void onDraw(Canvas c){
                int w=image.getWidth(),h=image.getHeight();
                float scale=Math.min((float)getWidth()/w,(float)getHeight()/h);
                area.set(0,0,w*scale,h*scale);area.offset((getWidth()-area.width())/2,(getHeight()-area.height())/2);
                c.drawBitmap(image,null,area,null);
                if(selected!=null){
                    p.setStrokeWidth(dp(3));p.setColor(0xfffe6748);p.setStyle(Paint.Style.STROKE);
                    float x=area.left+selected.x*scale,y=area.top+selected.y*scale;
                    c.drawCircle(x,y,selected.r*scale,p);c.drawCircle(x,y,dp(2),p);
                }
            }
            @Override public boolean onTouchEvent(MotionEvent e){
                if(e.getAction()==MotionEvent.ACTION_DOWN || e.getAction()==MotionEvent.ACTION_MOVE){
                    int w=image.getWidth(),h=image.getHeight();
                    int x=(int)((e.getX()-area.left)*w/area.width()),y=(int)((e.getY()-area.top)*h/area.height());
                    selected=Policy.corner(x,y,w,h)?new Patch(image,x,y,Math.round(w*.056f)):null;
                    boolean valid=selected!=null&&selected.contrast>=19;
                    save.setEnabled(valid);save.setAlpha(valid?1:.45f);invalidate();
                }
                if(e.getAction()==MotionEvent.ACTION_UP)performClick();
                return true;
            }
            @Override public boolean performClick(){
                super.performClick();
                if(!save.isEnabled())toast("请点选四角区域内、边缘清晰的按钮");
                return true;
            }
        };
        LinearLayout.LayoutParams lp=size(-1,0);lp.weight=1;lp.topMargin=dp(12);lp.bottomMargin=dp(12);body.addView(photo,lp);
        LinearLayout actions=row();
        actions.addView(button("取消",false,v->{Local.Lesson.clear();finish();}),grow());
        LinearLayout.LayoutParams second=grow();second.leftMargin=dp(12);actions.addView(save,second);add(body,actions,0);
        setContentView(body);
        timer.postDelayed(()->{toast("示范已过期");finish();},Math.max(1,Local.Lesson.expires-SystemClock.elapsedRealtime()));
    }
    @Override protected void onDestroy(){timer.removeCallbacksAndMessages(null);super.onDestroy();}
}
