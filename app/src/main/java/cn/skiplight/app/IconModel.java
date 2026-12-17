package cn.skiplight.app;

import android.graphics.Bitmap;
import java.io.*;

/** Evaluate local candidates only after the screen independently establishes an ad. */
final class IconModel {
    final float[][] coefficients=new float[32][Patch.SIZE];
    final float[] bias=new float[32], weights=new float[32];
    final float intercept;

    IconModel(InputStream stream) throws IOException {
        try(DataInputStream input=new DataInputStream(new BufferedInputStream(stream))){
            for(float[] row:coefficients)for(int j=0;j<row.length;j++)row[j]=input.readFloat();
            for(int i=0;i<32;i++)bias[i]=input.readFloat();
            for(int i=0;i<32;i++)weights[i]=input.readFloat();
            intercept=input.readFloat();
        }
    }
    double score(float[] data) {
        double output=intercept;
        for(int i=0;i<32;i++){
            float sum=bias[i];
            for(int j=0;j<data.length;j++)sum+=coefficients[i][j]*data[j];
            output+=Math.max(0,sum)*weights[i];
        }
        return 1/(1+Math.exp(-output));
    }
    // Require four diagonal arms distinct from the horizontal and vertical axes.
    private boolean cross(byte[] luminance,int w,int x,int y,int radius){
        for(int i=3;i<=6;i++){
            int d=radius*i/10;
            int min=255,max=0,lo=255,hi=0;
            for(int sx=-1;sx<=1;sx+=2)for(int sy=-1;sy<=1;sy+=2){
                int v=luminance[(y+sy*d)*w+x+sx*d]&255;
                min=Math.min(min,v);max=Math.max(max,v);
                int axis=luminance[y*w+x+(sx==1?sy*d:sy*d*w)]&255;
                lo=Math.min(lo,axis);hi=Math.max(hi,axis);
            }
            if(min-hi>65 || lo-max>65)return true;
        }
        return false;
    }
    Patch find(Bitmap image) {
        int w=image.getWidth(), h=image.getHeight();
        Patch best=null;
        double confidence=.995;
        int band=Math.min(h/2,(int)(h*.165)+w*75/1000+2);
        int[] pixels=new int[w*band];
        byte[] gray=new byte[w*band];
        for(int side=0;side<2;side++){
            int origin=side==0?0:h-band;
            image.getPixels(pixels,0,w,0,origin,w,band);
            for(int j=0;j<pixels.length;j++)gray[j]=(byte)Patch.gray(pixels[j]);
            for(int k:new int[]{40,55,62,72}){
            int radius=w*k/1000, step=Math.max(1,radius/20);
            if(radius<8)continue;
            for(int dx=radius+1;dx<=w*.245;dx+=step)for(int dy=Math.max(radius+1,h*4/100);dy<h*.165;dy+=step){
                for(int right=0; right<2;right++){
                    int x=right==1?w-dx:dx,y=side==0?dy:h-dy;
                    if(!Policy.corner(x,y,w,h)||!cross(gray,w,x,y-origin,radius))continue;
                    Patch p=new Patch(image,x,y,radius);
                    if(p.contrast<23)continue;
                    double s=score(p.data);
                    // Saturated blue circles have low luminance contrast with white diagonals.
                    // Also evaluate the darkest channel. Final two-frame checks keep normal luminance.
                    if(s<=.995){
                        Patch color=new Patch(image,x,y,radius,true);
                        if(color.contrast>=23)s=Math.max(s,score(color.data));
                    }
                    if(s<=.995)continue;
                    if(best!=null && Math.hypot(x-best.x,y-best.y)>.06*w)return null;
                    if(s>confidence){best=p;confidence=s;}
                }
            }
        }
        }
        return best;
    }
}
