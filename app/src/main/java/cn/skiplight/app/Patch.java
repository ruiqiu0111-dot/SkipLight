package cn.skiplight.app;

import android.graphics.Bitmap;
import java.nio.ByteBuffer;
import java.util.Base64;

/** Locally normalized, quantized appearance. No blind coordinate replay. */
final class Patch {
    static final int SIDE=16, SIZE=SIDE*SIDE;
    final int x,y,r;
    final float[] data = new float[SIZE];
    float contrast;
    Patch(Bitmap image,int x,int y,int radius) {this(image,x,y,radius,false);}
    private static int value(int pixel,boolean strongest) {
        return strongest?Math.min((pixel>>16)&255,Math.min((pixel>>8)&255,pixel&255)):gray(pixel);
    }
    Patch(Bitmap image,int x,int y,int radius,boolean strongest) {
        this.x=x; this.y=y; r=radius;
        int w=image.getWidth(),h=image.getHeight();
        if(x<r || y<r || x+r>=w || y+r>=h || r<8) return;
        int step=Math.max(1,r/22);
        float mean=0, sq=0;
        for(int i=0;i<SIZE;i++) {
            int px=x-r+(2*(i%SIDE)+1)*r/SIDE, py=y-r+(2*(i/SIDE)+1)*r/SIDE;
            float value=(value(image.getPixel(px,py),strongest)+value(image.getPixel(px+step,py),strongest)+
                    value(image.getPixel(px,py+step),strongest)+value(image.getPixel(px+step,py+step),strongest))*.25f;
            data[i]=value; mean+=value; sq+=value*value;
        }
        mean/=SIZE;
        contrast=(float)Math.sqrt(Math.max(0,sq/SIZE-mean*mean));
        for(int i=0;i<SIZE;i++)data[i]=(data[i]-mean)/Math.max(10,contrast);
    }
    static int gray(int p){return (((p>>16)&255)*77+((p>>8)&255)*150+(p&255)*29)>>8;}
    float similarity(Patch other) {
        float sim=0;
        for(int i=0;i<SIZE;i++)sim+=data[i]*other.data[i];
        return sim/SIZE;
    }
    String save(int w,int h){
        if(contrast<19 || !Policy.corner(x,y,w,h))return "";
        ByteBuffer b=ByteBuffer.allocate(12+SIZE);
        b.putFloat((float)x/w).putFloat((float)y/h).putFloat((float)w/h);
        for(float v:data)b.put((byte)Math.round(Math.max(-120,Math.min(120,v*32))));
        return Base64.getEncoder().encodeToString(b.array());
    }
    static Patch match(Bitmap bitmap,String record) {
        if(record.isEmpty())return null;
        try {
            ByteBuffer b=ByteBuffer.wrap(Base64.getDecoder().decode(record));
            int w=bitmap.getWidth(), h=bitmap.getHeight();
            int x=Math.round(b.getFloat()*w), y=Math.round(b.getFloat()*h);
            if(Math.abs(b.getFloat()-(float)w/h)>.012 || !Policy.corner(x,y,w,h))return null;
            Patch p=new Patch(bitmap,x,y,Math.round(w*.056f));
            double dot=0,len=0;
            for(float v:p.data){float z=b.get()/32f;dot+=z*v;len+=z*z;}
            if(p.contrast>=16 && dot/Math.sqrt(len*SIZE)>.93)return p;
        } catch(IllegalArgumentException|java.nio.BufferUnderflowException ignored){}
        return null;
    }
}
