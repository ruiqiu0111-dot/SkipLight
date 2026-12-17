package cn.skiplight.app;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.util.TypedValue;

class Ui extends Activity {
    static final int PAPER=0xfff5f7f4, WHITE=0xffffffff, INK=0xff102f28, SUB=0xff536b63,
            GREEN=0xff00694f, MINT=0xffc0fb98, PALE=0xffe3f2e9, LINE=0xffe7eee9, DEEP=0xff073e35;
    int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    LinearLayout group(int dir){
        LinearLayout v=new LinearLayout(this);v.setOrientation(dir);
        if(dir==LinearLayout.HORIZONTAL)v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    LinearLayout col(){return group(LinearLayout.VERTICAL);}
    LinearLayout row(){return group(LinearLayout.HORIZONTAL);}
    LinearLayout.LayoutParams size(int w,int h){return new LinearLayout.LayoutParams(w,h);}
    LinearLayout.LayoutParams grow(){return new LinearLayout.LayoutParams(0,-2,1);}
    void add(LinearLayout box,View child,int above){
        LinearLayout.LayoutParams lp=size(-1,-2);lp.topMargin=dp(above);box.addView(child,lp);
    }
    LinearLayout panel(){
        LinearLayout panel=col();panel.setBackground(shape(WHITE,21));panel.setClipToOutline(true);return panel;
    }
    void pad(View view,int x,int y){view.setPadding(dp(x),dp(y),dp(x),dp(y));}
    TextView text(String value,int size,int color,boolean bold) {
        TextView v=new TextView(this);v.setText(value);v.setTextColor(color);v.setTextSize(TypedValue.COMPLEX_UNIT_SP,size);
        v.setIncludeFontPadding(false);v.setLineSpacing(dp(2),1);
        if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    TextView button(String name,boolean strong,View.OnClickListener click) {
        TextView v=text(name,15,strong?DEEP:GREEN,true);pad(v,14,10);
        v.setGravity(Gravity.CENTER);v.setMinHeight(dp(48));
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x22000000),
                shape(strong?MINT:PALE,16),null));v.setOnClickListener(click);return v;
    }
    void rule(LinearLayout parent) {
        View v=new View(this);v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp=size(-1,dp(1));lp.leftMargin=dp(18);lp.rightMargin=dp(18);parent.addView(v,lp);
    }
    void section(LinearLayout body,String title) {
        TextView t=text(title,16,INK,true);t.setPadding(dp(3),0,0,dp(10));add(body,t,21);
    }
    LinearLayout page(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout v=col();v.setPadding(dp(18),dp(12),dp(18),dp(30));
        scroll.addView(v,-1,-2);
        FrameLayout container=new FrameLayout(this);container.addView(scroll,new FrameLayout.LayoutParams(Math.min(dp(600),getResources().getDisplayMetrics().widthPixels),-1,Gravity.CENTER_HORIZONTAL));
        setContentView(container);return v;
    }
    void alert(String title,String msg,String action,Runnable yes) {
        AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle(title).setMessage(msg)
                .setPositiveButton(action,(dialog,which)->{if(yes!=null)yes.run();});
        if(yes!=null)d.setNegativeButton("取消",null);
        d.show();
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    static final class Flight extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final boolean small;
        public Flight(Context c,android.util.AttributeSet attrs){super(c,attrs);small=false;}
        Flight(Context c,boolean small){super(c);this.small=small;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void ribbon(Canvas canvas,int ink,float x,float y,float endX,float endY,float tipX,float tipY) {
            paint.setColor(ink);paint.setStyle(Paint.Style.FILL);
            Path path=new Path();path.moveTo(x,y);path.quadTo(x+33,y-5,endX,endY);
            path.lineTo(tipX,tipY);path.quadTo(x+35,y+18,x,y);canvas.drawPath(path,paint);
        }
        void star(Canvas canvas,float x,float y,float scale){
            Path s=new Path();s.moveTo(x-scale,y);s.quadTo(x,y,x,y-scale);s.quadTo(x,y,x+scale,y);s.quadTo(x,y,x,y+scale);s.quadTo(x,y,x-scale,y);canvas.drawPath(s,paint);
        }
        @Override protected void onDraw(Canvas c){
            c.scale(getWidth()/100f,getHeight()/100f);
            if(!small){
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.65f);paint.setColor(0x384ef4b2);
                for(int i=0;i<4;i++) c.drawCircle(67,43,33+i*9,paint);
            }
            ribbon(c,small?GREEN:MINT,6,60,59,15,68,32);
            ribbon(c,small?0xff63b981:WHITE,22,76,76,29,85,45);
            paint.setColor(small?GREEN:MINT);star(c,83,17,12);if(!small){star(c,15,37,6);star(c,77,78,8);}
        }
    }
}
