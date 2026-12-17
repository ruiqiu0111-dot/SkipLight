package cn.skiplight.app;

import android.content.Context;
import android.graphics.*;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import java.util.List;

/** All inference runs off the accessibility main thread. */
final class Vision implements AutoCloseable {
    private TextRecognizer reader;
    private IconModel icons;
    private QuickCaption captions;
    static final class Result {
        final Patch patch;
        final String method;
        final boolean contextual;
        final int letters;
        final boolean byRule;
        Result(Patch p,String mode){this(p,mode,false);}
        Result(Patch p,String mode,boolean contextual){this(p,mode,contextual,0);}
        Result(Patch p,String mode,boolean contextual,int n){this(p,mode,contextual,n,false);}
        Result(Patch p,String mode,boolean contextual,int n,boolean viaRule){
            patch=p;method=mode;this.contextual=contextual;letters=n;byRule=viaRule;
        }
    }
    static final Result CONFLICT=new Result(null,"conflict");
    Result detect(Context c,Bitmap full,boolean hasAd,String lesson,int top,int bottom) throws Exception {
        Result fast=quick(c,full,hasAd,lesson,top,bottom,null,false);
        if(fast==CONFLICT)return null;
        return fast!=null?fast:recognize(c,full,hasAd,top,bottom,null);
    }
    Result quick(Context c,Bitmap full,boolean hasAd,String lesson,int top,int bottom,LessonPoint point,boolean rule) throws Exception {
        if(captions==null)captions=new QuickCaption();
        QuickCaption.Hit fast=captions.find(full,top,bottom,hasAd,point);
        if(fast.conflict)return CONFLICT;
        if(fast.authorized&&fast.patch!=null&&fast.patch.contrast>=18)
            return new Result(fast.patch,fast.learned?"示范快识":"文字快识",true,fast.letters);
        if(rule&&fast.letters==2&&fast.patch!=null&&fast.patch.contrast>=18)
            return new Result(fast.patch,"规则快识",true,2,true);
        Patch matched=Patch.match(full,lesson);
        if(matched!=null)return new Result(matched,"我的示范");
        // A native ad label can establish context without invoking the heavier OCR engine.
        return hasAd?icon(c,full):null;
    }
    Result recognize(Context c,Bitmap full,boolean hasAd,int top,int bottom,LessonPoint point) throws Exception {
        boolean triedIcon=hasAd;
        int w=full.getWidth(),h=full.getHeight();
        if(reader==null)reader=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        // Only recognize the two edge bands. Omit system bars and the middle of the page.
        int band=Math.round(h*.277f), split=band-top, gutter=28;
        if(split<=0||band<=bottom)return null;
        float ratio=Math.min(1f,720f/w);
        Bitmap scaled=Bitmap.createBitmap(Math.round(w*ratio),Math.round((split+gutter+band-bottom)*ratio),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(scaled); canvas.drawColor(Color.WHITE); canvas.scale(ratio,ratio);
        Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(full,new Rect(0,top,w,band),new Rect(0,0,w,split),paint);
        canvas.drawBitmap(full,new Rect(0,h-band,w,h-bottom),new Rect(0,split+gutter,w,split+gutter+band-bottom),paint);
        List<Text.TextBlock> blocks;
        try{blocks=Tasks.await(reader.process(InputImage.fromBitmap(scaled,0))).getTextBlocks();}
        finally{scaled.recycle();}
        boolean gesture=false,landing=false;
        for(Text.TextBlock block:blocks){
            if(Policy.risk(block.getText())||Policy.onboarding(block.getText()))return null;
            for(Text.Line line:block.getLines()){
                String text=Policy.compact(line.getText());
                gesture|=Policy.gestureHint(text);landing|=Policy.landingHint(text);
                if(Policy.adTag(text))hasAd=true;
            }
        }
        hasAd|=gesture&&landing;
        Patch hit=null;
        boolean explicit=false,taught=false;
        int bareLines=0;
        for(Text.TextBlock block:blocks)for(Text.Line line:block.getLines()){
            String s=line.getText();
            Rect r=line.getBoundingBox();
            if(r==null)continue;
            int x=Math.round(r.centerX()/ratio), row=Math.round(r.centerY()/ratio);
            if(row>=split && row<split+gutter)continue;
            int y=row<split?row+top:h-band+row-split-gutter;
            int tw=Math.round(r.width()/ratio),th=Math.round(r.height()/ratio);
            if(!Policy.fits(x,y,tw,th,w,h))continue;
            boolean bare=point!=null&&LessonPoint.bare(s,"");
            if(bare&&++bareLines>1)return null;
            boolean local=bare&&point.follows(w,h,x,y,tw,th);
            if(!local&&!Policy.skip(s,hasAd)&&!(hasAd&&"关闭".equals(Policy.compact(s))))continue;
            if(hit!=null)return null;
            taught=local;
            explicit=Policy.explicitExit(s);
            hit=new Patch(full,x,y,Math.round(w*.041f));
        }
        if(hit!=null&&hit.contrast>14)return new Result(hit,taught?"示范文字":"文字识别",taught||hasAd||explicit);
        return hasAd&&!triedIcon?icon(c,full):null;
    }
    Patch reconfirmCaption(Bitmap frame,Result first,boolean ad,LessonPoint lesson,int top,int bottom) {
        QuickCaption.Hit next=captions.find(frame,top,bottom,ad||first.byRule,lesson);
        if(next.conflict||!next.authorized||next.letters!=first.letters||
                next.patch==null||next.patch.contrast<18)return null;
        int dx=next.patch.x-first.patch.x,dy=next.patch.y-first.patch.y;
        // Screen transitions can shift an otherwise identical caption by a few pixels.
        return Math.hypot(dx,dy)<=frame.getWidth()*.04?next.patch:null;
    }
    private Result icon(Context c,Bitmap full) throws java.io.IOException{
        if(icons==null)icons=new IconModel(c.getAssets().open("close.bin"));
        Patch icon=icons.find(full);
        return icon==null||narrowBanner(full,icon)?null:new Result(icon,"图标识别",true);
    }

    // Flat, full-width seams next to an X often belong to an embedded banner.
    private static boolean narrowBanner(Bitmap screen,Patch p){
        int w=screen.getWidth(),h=screen.getHeight(),dir=p.y<h/2?1:-1;
        for(int d=Math.max(3,p.r/2);d<w*.24;d+=2){
            int y=p.y+dir*d, next=y+dir*3;
            if(next<=0||next>=h)break;
            int matches=0;
            for(int i=1;i<=12;i++){
                int x=w*i/13;
                if(Math.abs(Patch.gray(screen.getPixel(x,y))-Patch.gray(screen.getPixel(x,next)))>=9)matches++;
            }
            if(matches>=11)return true;
        }
        return false;
    }
    @Override public void close(){if(reader!=null)reader.close();}
}
