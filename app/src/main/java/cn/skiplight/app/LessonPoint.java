package cn.skiplight.app;

import java.nio.ByteBuffer;
import java.util.Base64;

/** Existing saved samples encode a layout hash, a separator, then a 12-byte
 * geometry header followed by a 16x16 luminance descriptor. No screenshot needed. */
final class LessonPoint {
    private final float fx,fy,aspect;
    private final boolean adaptive;
    private LessonPoint(float fx,float fy,float aspect,boolean adaptive){this.fx=fx;this.fy=fy;this.aspect=aspect;this.adaptive=adaptive;}
    static LessonPoint read(String record){return read(record,true);}
    static LessonPoint read(String record,boolean adaptive) {
        if(record==null || record.isEmpty())return null;
        int dash=record.indexOf('-');
        if(dash<1||dash>16||!record.substring(0,dash).matches("[0-9a-f]+"))return null;
        try {
            byte[] raw=Base64.getDecoder().decode(record.substring(dash+1));
            if(raw.length!=12+Patch.SIZE)return null;
            ByteBuffer b=ByteBuffer.wrap(raw);
            float x=b.getFloat(),y=b.getFloat(),a=b.getFloat();
            if(!(0<x&&x<1&&0<y&&y<1&&0<a&&a<=1))return null;
            return new LessonPoint(x,y,a,adaptive);
        }catch(IllegalArgumentException bad){return null;}
    }
    static boolean bare(String text,String description){
        String t=Policy.compact(text),d=Policy.compact(description);
        return ("跳过".equals(t)&&(d.isEmpty()||"跳过".equals(d)||"跳过按钮".equals(d)))
                || (t.isEmpty()&&"跳过".equals(d));
    }
    // Only live, unambiguous skip labels can move. Never extrapolate an icon's coordinates.
    boolean follows(int width,int height,int cx,int cy,int w,int h) {
        if(covers(width,height,cx,cy,w,h))return true;
        boolean nearEdge=cx-w/2<=width*.12||cx+w/2>=width*.88;
        return adaptive&&nearEdge&&Policy.fits(cx,cy,w,h,width,height) && (cx<=width*.28||cx>=width*.72)
                && (cy<=height*.215||cy>=height*.785)&&w<=width*.32 && h<=width*.145;
    }
    boolean covers(int width,int height,int cx,int cy,int w,int h) {
        if(!Policy.fits(cx,cy,w,h,width,height)||Math.abs((float)width/height-aspect)>.012f)return false;
        // The live exit must still cover the marked spot. The stored point is never tapped.
        int mx=Math.round(fx*width),my=Math.round(fy*height);
        return Policy.corner(mx,my,width,height)&&Math.abs(mx-cx)<=Math.min(w/2,width*.065f)
                &&Math.abs(my-cy)<=Math.min(h/2,width*.05f);
    }
}
