package cn.skiplight.app;

import android.graphics.*;
import java.util.ArrayList;

/** Narrow, on-device shortcut for two known captions. All other text stays with OCR.
 * Templates are rendered from this device's system font, never from an ad. */
final class QuickCaption {
    private static final int SIDE=16;
    private final ArrayList<Glyphs> shapes=new ArrayList<>();
    private static final class Glyphs{
        final int letters;
        final float[] pixels;
        Glyphs(int count,float[] values){letters=count;pixels=values;}
    }

    QuickCaption(){
        Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setColor(Color.WHITE);
        for(String word:new String[]{"跳过","跳过广告"}){
            for(int size:new int[]{22,24,26,28,30,32,34,36,40,46,52,60}){
                ink.setTextSize(size);
                int w=(word.length()+1)*size,h=size*2;
                Bitmap bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                Canvas canvas=new Canvas(bmp);
                canvas.drawColor(Color.BLACK);
                canvas.drawText(word,size/2f,size*1.25f,ink);
                int[] rgb=new int[w*h];bmp.getPixels(rgb,0,w,0,0,w,h);bmp.recycle();
                byte[] values=new byte[w*h];
                int l=w,t=h,r=0,b=0;
                for(int i=0;i<rgb.length;i++){
                    int gray=rgb[i]&255;values[i]=(byte)gray;
                    if(gray>=155){l=Math.min(l,i%w);r=Math.max(r,i%w);t=Math.min(t,i/w);b=Math.max(b,i/w);}
                }
                if(r<=l||b<=t)continue;
                float[] vector=sample(values,w,l,t,r,b,word.length(),1);
                if(vector!=null)shapes.add(new Glyphs(word.length(),vector));
            }
        }
    }
    private static float[] sample(byte[] src,int stride,int l,int t,int r,int b,int n,int sign){
        int cols=SIDE*n, width=r-l+1,height=b-t+1;
        float[] a=new float[cols*SIDE];
        for(int row=0;row<SIDE;row++){
            int y0=t+row*height/SIDE,y1=t+(row+1)*height/SIDE;
            for(int col=0;col<cols;col++){
                int x0=l+col*width/cols,x1=l+(col+1)*width/cols;
                int sum=0;
                for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++)sum+=src[y*stride+x]&255;
                a[(col/SIDE)*SIDE*SIDE+row*SIDE+col%SIDE]=sign*(float)sum/Math.max(1,(x1-x0)*(y1-y0));
            }
        }
        for(int letter=0;letter<n;letter++){
            int lo=letter*SIDE*SIDE,hi=lo+SIDE*SIDE;
            float avg=0,sq=0;
            for(int i=lo;i<hi;i++)avg+=a[i];
            avg/=SIDE*SIDE;
            for(int i=lo;i<hi;i++){a[i]-=avg;sq+=a[i]*a[i];}
            float norm=(float)Math.sqrt(sq);
            if(norm<SIDE*20)return null;
            for(int i=lo;i<hi;i++)a[i]/=norm;
        }
        return a;
    }
    private boolean matches(float[] data,int count){
        if(data==null)return false;
        for(Glyphs template:shapes){
            if(count!=template.letters)continue;
            boolean ok=true;
            float total=0;
            for(int ch=0;ch<count;ch++){
                int offset=ch*SIDE*SIDE;
                float correlation=0;
                for(int i=offset;i<offset+SIDE*SIDE;i++)correlation+=data[i]*template.pixels[i];
                if(correlation<.70f){ok=false;break;}
                total+=correlation;
            }
            if(ok&&total/count>.79f)return true;
        }
        return false;
    }
    static final class Hit {
        Patch patch;
        boolean conflict;
        boolean authorized;
        boolean learned;
        int letters;
    }

    Hit find(Bitmap screen,int top,int bottom,boolean ad,LessonPoint lesson) {
        int w=screen.getWidth(),h=screen.getHeight();
        Hit hit=new Hit();
        int width=(w+1)/2,height=(int)(h*.27f);
        int unit=Math.max(2,w/205);
        if(height<32||width<80||w>2500||h>4600)return hit;
        int[] colors=new int[height*width];
        byte[] gray=new byte[colors.length];
        int cols=(width+unit-1)/unit,rows=(height+unit-1)/unit;
        int[] todo=new int[cols*rows];
        byte[] marks=new byte[todo.length];
        for(int corner=0;corner<4;corner++){
            int ox=(corner%2==0)?w-width:0;
            int oy=corner<2?top:h-height;
            int ch=height-(corner<2?top:bottom);
            if(ch<32)continue;
            screen.getPixels(colors,0,width,ox,oy,width,ch);
            // One pass for both polarities. A block may contain both dark and light pixels.
            java.util.Arrays.fill(marks,(byte)0);
            for(int y=0;y<ch;y++){
                int row=(y/unit)*cols;
                for(int x=0;x<width;x++){
                    int i=y*width+x,g=Patch.gray(colors[i]);
                    gray[i]=(byte)g;
                    if(g>=194)marks[row+x/unit]|=1;
                    else if(g<=65)marks[row+x/unit]|=2;
                }
            }
            for(int sign=1;sign>=-1;sign-=2){
                int threshold=sign==1?194:-65, bit=sign==1?1:2;
                int examined=0;
                for(int first=0;first<marks.length;first++){
                    if((marks[first]&bit)==0)continue;
                    int l=width,t=ch,r=-1,b=-1,tail=1;
                    int left=cols,right=0,up=rows,down=0;
                    todo[0]=first;marks[first]&=~bit;
                    for(int head=0;head<tail;head++){
                        int block=todo[head],cx=block%cols,cy=block/cols;
                        for(int y=Math.max(0,cy-2);y<=Math.min(rows-1,cy+2);y++){
                            for(int x=Math.max(0,cx-2);x<=Math.min(cols-1,cx+2);x++){
                                int pos=y*cols+x;
                                if((marks[pos]&bit)!=0){marks[pos]&=~bit;todo[tail++]=pos;}
                            }
                        }
                        left=Math.min(left,cx);right=Math.max(right,cx);
                        up=Math.min(up,cy);down=Math.max(down,cy);
                    }
                    // Conservatively reject large backgrounds before reading individual pixels.
                    // The two outer cells may each contribute only one pixel.
                    if((down-up-1)*unit+2>w*.098||(right-left-1)*unit+2>w*.345
                            ||(down-up+1)*unit<16||(right-left+1)*unit<32)continue;
                    for(int j=0;j<tail;j++){
                        int cx=todo[j]%cols,cy=todo[j]/cols;
                        for(int y=cy*unit;y<Math.min(ch,(cy+1)*unit);y++)
                            for(int x=cx*unit;x<Math.min(width,(cx+1)*unit);x++)
                                if(sign*(gray[y*width+x]&255)>=threshold){
                                    l=Math.min(l,x);r=Math.max(r,x);t=Math.min(t,y);b=Math.max(b,y);
                                }
                    }
                    int bw=r-l+1,bh=b-t+1;
                    if(bh<16||bw<32||bh>w*.098||bw>w*.345||l<2||t<2||r>=width-2||b>=ch-2)continue;
                    float ratio=(float)bw/bh;
                    int n=ratio>=1.78f&&ratio<=2.42f?2:ratio>=3.68f&&ratio<=4.85f?4:0;
                    if(n==0||bw<n*SIDE||++examined>18)continue;
                    int x=ox+(l+r)/2,y=oy+(t+b)/2;
                    if(!Policy.fits(x,y,bw,bh,w,h))continue;
                    // Reject a detached suffix such as the second half of a tutorial label.
                    int gap=Math.max(unit,bh*2/5);
                    int adjacent=0;
                    for(int yy=t;yy<=b;yy++)for(int xx=Math.max(0,l-gap);xx<=Math.min(width-1,r+gap);xx++){
                        if((xx<l||xx>r)&&sign*(gray[yy*width+xx]&255)>=threshold)adjacent++;
                    }
                    if(adjacent>bh/2)continue;
                    if(!matches(sample(gray,width,l,t,r,b,n,sign),n))continue;
                    if(hit.patch!=null){hit.conflict=true;return hit;}
                    hit.letters=n;
                    hit.learned=n==2&&lesson!=null&&lesson.follows(w,h,x,y,bw,bh);
                    hit.authorized=n==4||ad||hit.learned;
                    hit.patch=new Patch(screen,x,y,Math.round(w*.041f));
                }
            }
        }
        return hit;
    }
}
