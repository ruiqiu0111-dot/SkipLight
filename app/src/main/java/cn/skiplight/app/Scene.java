package cn.skiplight.app;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

/** A bounded read of one live application window. Never retain node text in preferences. */
final class Scene implements AutoCloseable {
    final int width,height,window;
    boolean blocked,ad,ambiguous,gesture,landing,exitText,launchExit,guide,directExit,taughtExit,unavailableExit;
    boolean ruleExit,ruleVisual,communityExit,waitingForVisibility;
    private boolean besideCutout;
    private AccessibilityNodeInfo ruleLabel;
    private boolean overlayExit;
    private final List<Rect> cutouts;
    private Rect ruleBounds;
    private String ruleText,ruleDesc,ruleId,rulePackage,targetId;
    private AccessibilityNodeInfo taughtLabel;
    private Rect taughtBounds;
    Rect movedLabel;
    int visibleLabels,insetTop,insetBottom;
    AccessibilityNodeInfo target;

    final List<AccessibilityNodeInfo> all=new ArrayList<>();
    Scene(AccessibilityNodeInfo root,int width,int height,long deadline,boolean splash,LessonPoint lesson,int safeTop,int safeBottom,
          RuleBook.Entry rule,String page,long age,List<Rect> cutouts){
        this.cutouts=cutouts;
        this.width=width;this.height=height;window=root.getWindowId();
        insetTop=safeTop;insetBottom=safeBottom;
        all.add(root);
        // Collect small exit candidates in the same complete pass as the safety
        // checks. Don't revisit 100+ unrelated controls just to look up their IDs.
        List<AccessibilityNodeInfo> candidates=new ArrayList<>();
        Rect firstExit=null;
        int[] parentIndex=new int[160];
        parentIndex[0]=-1;
        for(int n=0;n<all.size();n++){
            if(android.os.SystemClock.elapsedRealtime()>=deadline){blocked=true;return;}
            AccessibilityNodeInfo item=all.get(n);
            boolean visible=item.isVisibleToUser();
            // A splash control can be cached as invisible during an immersive
            // transition. Refresh just that candidate, never act on a hidden node.
            if(!visible&&rule!=null&&rule.core&&age<2200&&!item.isPassword()&&!item.isEditable()
                    &&rule.pkg.equals(str(item.getPackageName()))&&besideBar(item)
                    &&RuleBook.literalAd(str(item.getText()),str(item.getContentDescription()))){
                if(item.refresh())visible=item.isVisibleToUser();
                waitingForVisibility|=!visible;
            }

            if(visible&&(item.isEditable()||item.isPassword())){blocked=true;return;}
            boolean inspectLabel=visible||rule!=null&&rule.core&&!item.isPassword()&&!item.isEditable();
            String text=inspectLabel?str(item.getText()):"";
            String desc=inspectLabel?str(item.getContentDescription()):"";
            boolean placeholder=rule!=null&&RuleBook.ZH.equals(rule.pkg)
                    &&"com.zhihu.android:id/btn_skip_invisible".equals(str(item.getViewIdResourceName()));
            // During a transition the top button may not yet be marked visible.
            // A second, separate skip label is a veto only; it never supplies a target.
            if(rule!=null&&rule.core&&!placeholder&&(Policy.skip(text,true)||Policy.skip(desc,true))){
                Rect r=new Rect();item.getBoundsInScreen(r);
                if(firstExit!=null&&!Rect.intersects(firstExit,r)){
                    ambiguous=true;return;
                }
                if(firstExit==null)firstExit=r;
            }
            if(visible){
                if(Policy.risk(text)||Policy.risk(desc)){blocked=true;return;}
                ad|=Policy.adTag(text)||Policy.adTag(desc);
                if(!text.isEmpty()||!desc.isEmpty())visibleLabels++;
                guide|=Policy.onboarding(text)||Policy.onboarding(desc);
                gesture|=Policy.gestureHint(text)||Policy.gestureHint(desc);
                landing|=Policy.landingHint(text)||Policy.landingHint(desc);
                boolean exit=Policy.skip(text,true)||Policy.skip(desc,true)||Policy.icon(text)||Policy.icon(desc);
                if(!placeholder&&(exit||(rule!=null&&((text.isEmpty()&&desc.isEmpty()&&item.isClickable()
                        &&item.getChildCount()==0)||"跳过广告按钮".equals(desc)))))candidates.add(item);
                if(exit&&(fits(item)||besideBar(item))&&!text.isEmpty()&&!desc.isEmpty()
                        &&!LessonPoint.bare(text,desc)&&!RuleBook.literalAd(text,desc)
                        &&!(rule!=null&&RuleBook.TRIP.equals(rule.pkg)&&RuleBook.tripCaption(text,desc))
                        &&Policy.skip(text,true)!=Policy.skip(desc,true)){
                    unavailableExit=true;
                }
                exitText|=exit;
                if(exit&&!item.isEnabled()&&(fits(item)||besideBar(item)))unavailableExit=true;
            }
            if(all.size()+item.getChildCount()>160){blocked=true;return;}
            for(int i=0;i<item.getChildCount();i++){
                if(android.os.SystemClock.elapsedRealtime()>=deadline){blocked=true;return;}
                // The root already prefetched the first batch. For a wide list,
                // fetch each remaining child once instead of repeatedly asking
                // the app for its siblings. The same full safety scan still runs.
                AccessibilityNodeInfo child=android.os.Build.VERSION.SDK_INT>=33&&item.getChildCount()>=12
                        ?item.getChild(i,0):item.getChild(i);
                if(child!=null){
                    parentIndex[all.size()]=n;
                    all.add(child);
                }
            }
        }
        if(guide){blocked=true;return;}
        ad|=gesture&&landing;
        ruleVisual=rule!=null&&!rule.online&&!rule.nativeOnly&&!exitText&&lesson==null&&rule.sparse(page,visibleLabels,age);
        int bareCount=0,ruleCount=0;
        for(AccessibilityNodeInfo item:candidates){
            if(android.os.SystemClock.elapsedRealtime()>=deadline){blocked=true;return;}
            if(!item.isVisibleToUser()||!item.isEnabled())continue;
            String text=str(item.getText()), desc=str(item.getContentDescription());
            boolean overlay=rule!=null&&rule.pkg.equals(str(item.getPackageName()))
                    &&rule.overlayClose(text,desc,gesture,landing,age);
            boolean edge=!overlay&&!fits(item);
            boolean adLabel=RuleBook.literalAd(text,desc)||(rule!=null&&RuleBook.TRIP.equals(rule.pkg)
                    &&RuleBook.tripCaption(text,desc));
            boolean verifiedExit=rule!=null&&RuleBook.appExitId(rule.pkg,str(item.getViewIdResourceName()))
                    &&LessonPoint.bare(text,desc);
            if(edge&&(rule==null||!rule.core||!besideBar(item)||!(adLabel||verifiedExit)))continue;
            // Opt-in slow launches only. An isolated generic X never qualifies by activity class.
            Rect box=new Rect();item.getBoundsInScreen(box);
            boolean launch=splash&&visibleLabels<=10&&box.centerY()<height*.20&&box.centerX()>width*.71
                    &&("跳过".equals(Policy.compact(text))||"跳过".equals(Policy.compact(desc)))
                    &&(text.isEmpty()||"跳过".equals(Policy.compact(text)));
            boolean bare=lesson!=null&&LessonPoint.bare(text,desc);
            if(bare)bareCount++;
            boolean taught=bare&&(lesson.covers(width,height,box.centerX(),box.centerY(),box.width(),box.height())
                    ||(visibleLabels<=12&&lesson.follows(width,height,box.centerX(),box.centerY(),box.width(),box.height())));
            String id=str(item.getViewIdResourceName());
            if(overlay&&!(box.centerX()>width*.72&&box.centerY()<height*.16
                    &&Policy.fits(box.centerX(),box.centerY(),box.width(),box.height(),width,height)))continue;
            int source=RuleBook.NONE;
            if(rule!=null&&rule.pkg.equals(str(item.getPackageName()))
                    &&(lesson==null||ad||taught||adLabel||verifiedExit||Policy.explicitExit(text)||Policy.explicitExit(desc))
                    &&(!(text.isEmpty()&&desc.isEmpty())||item.getChildCount()==0)){
                source=rule.source(page,id,text,desc,visibleLabels,age,box.width(),box.height(),
                        item.isClickable(),str(item.getClassName()));
            }
            boolean byRule=overlay||source!=RuleBook.NONE;
            if(edge&&!byRule)continue;
            if(byRule&&++ruleCount>1){ambiguous=true;target=null;return;}
            if(byRule&&!rule.online&&!rule.nativeOnly&&lesson==null&&LessonPoint.bare(text,desc))ruleVisual=true;
            boolean contextual=taught||ad||launch||Policy.skipId(id);
            if(!byRule&&!Policy.skip(text,contextual)&&!Policy.skip(desc,contextual)&&
                    !(ad&&(Policy.icon(text)||Policy.icon(desc))))continue;

            AccessibilityNodeInfo candidate=item;
            int index=item.isClickable()?-1:all.indexOf(item);
            // Use the same bounded tree that passed the safety scan. Avoid extra
            // cross-process parent fetches and mixing nodes from different layouts.
            for(int depth=0;index>=0&&!candidate.isClickable()&&depth<(byRule&&!rule.online?3:1);depth++){
                index=parentIndex[index];
                if(index<0)break;
                candidate=all.get(index);
                if(byRule&&!candidate.isClickable()&&(!candidate.isEnabled()||!candidate.isVisibleToUser()
                        ||!rule.pkg.equals(str(candidate.getPackageName()))
                        ||!str(candidate.getText()).isEmpty()||!str(candidate.getContentDescription()).isEmpty()))break;
            }
            boolean upper=byRule&&rule.core&&(adLabel||verifiedExit)&&!fits(candidate)&&besideBar(candidate);
            boolean safeTarget=overlay?overlayButton(candidate,box):upper||fits(candidate);
            if(byRule&&candidate!=item&&candidate.isClickable()&&!safeTarget){
                unavailableExit=true;return;
            }
            if(!candidate.isVisibleToUser()||!candidate.isClickable()||!safeTarget||!candidate.isEnabled())continue;
            if(byRule){
                if(!rule.pkg.equals(str(candidate.getPackageName())))continue;
                if(candidate!=item){
                    String t=str(candidate.getText()),d=str(candidate.getContentDescription());
                    Rect outer=new Rect();candidate.getBoundsInScreen(outer);
                    if(!RuleBook.expectedParent(rule.pkg,id,str(candidate.getViewIdResourceName()))
                            ||!outer.contains(box)||(!t.isEmpty()||!d.isEmpty())&&
                            !LessonPoint.bare(t,d)&&!RuleBook.literalAd(t,d)&&!(overlay&&"关闭".equals(t)&&d.isEmpty())){
                        unavailableExit=true;return;
                    }
                }
                overlayExit=overlay;besideCutout=upper;communityExit=source==RuleBook.COMMUNITY;
                ruleExit=true;ruleLabel=item;ruleBounds=box;
                ruleText=text;ruleDesc=desc;ruleId=id;rulePackage=rule.pkg;
                targetId=str(candidate.getViewIdResourceName());
            }
            if(target!=null&&!candidate.equals(target)){ambiguous=true;target=null;return;}
            if(taught){
                if(!str(root.getPackageName()).equals(str(item.getPackageName()))||
                        !str(root.getPackageName()).equals(str(candidate.getPackageName())))continue;
                if(candidate!=item&&!LessonPoint.bare(str(candidate.getText()),str(candidate.getContentDescription()))&&
                        (!str(candidate.getText()).isEmpty()||!str(candidate.getContentDescription()).isEmpty()))continue;
                taughtExit=true;taughtLabel=item;taughtBounds=box;
                if(!contextWithoutLesson(ad,launch,item)&&!lesson.covers(width,height,box.centerX(),box.centerY(),box.width(),box.height()))
                    movedLabel=box;
            }
            target=candidate;
            launchExit=launch;
            directExit=Policy.explicitExit(text)||Policy.explicitExit(desc);
        }
        if(bareCount>1){ambiguous=true;target=null;}
    }
    private static boolean contextWithoutLesson(boolean ad,boolean launch,AccessibilityNodeInfo item){
        return ad||launch||Policy.skipId(str(item.getViewIdResourceName()));
    }
    String layoutKey() {
        // Do not store text, identifiers or a screenshot. Reject replay on a different view hierarchy.
        long hash=0xcbf29ce484222325L;
        for(AccessibilityNodeInfo node:all){
            hash=(hash^str(node.getClassName()).hashCode())*0x100000001b3L;
            hash=(hash^str(node.getViewIdResourceName()).hashCode())*0x100000001b3L;
            hash=(hash^node.getChildCount())*0x100000001b3L;
        }
        return Long.toHexString(hash)+"-";
    }
    boolean refreshTarget(){
        if(target==null)return false;
        String text=str(target.getText()), description=str(target.getContentDescription());
        Rect before=new Rect(),after=new Rect();
        target.getBoundsInScreen(before);
        if(!target.refresh()||!target.isClickable()||!target.isVisibleToUser()||!target.isEnabled())return false;
        target.getBoundsInScreen(after);
        if(ruleExit){
            if(ruleLabel!=target&&!ruleLabel.refresh())return false;
            Rect now=new Rect();ruleLabel.getBoundsInScreen(now);
            if(!now.equals(ruleBounds)||!ruleLabel.isEnabled()||!ruleLabel.isVisibleToUser()
                    ||ruleLabel.isPassword()||ruleLabel.isEditable()
                    ||!ruleText.equals(str(ruleLabel.getText()))||!ruleDesc.equals(str(ruleLabel.getContentDescription()))
                    ||!ruleId.equals(str(ruleLabel.getViewIdResourceName()))
                    ||!targetId.equals(str(target.getViewIdResourceName()))
                    ||!rulePackage.equals(str(ruleLabel.getPackageName()))
                    ||!rulePackage.equals(str(target.getPackageName())))return false;
        }
        if(taughtExit){
            if(taughtLabel!=target&&!taughtLabel.refresh())return false;
            Rect current=new Rect();taughtLabel.getBoundsInScreen(current);
            if(!taughtBounds.equals(current)||!taughtLabel.isVisibleToUser()||!taughtLabel.isEnabled()||
                    !LessonPoint.bare(str(taughtLabel.getText()),str(taughtLabel.getContentDescription())))return false;
        }
        return before.equals(after)&&(overlayExit?overlayButton(target,ruleBounds):besideCutout?besideBar(target):fits(target))&&text.equals(str(target.getText()))
                &&description.equals(str(target.getContentDescription()));
    }
    private boolean overlayButton(AccessibilityNodeInfo item,Rect label){
        // In immersive mode a left cutout can inflate the nominal inset across
        // the whole top edge. Check real cutout bounds for this app-owned native
        // action only. Coordinate gestures still exclude the entire strip.
        Rect r=new Rect();item.getBoundsInScreen(r);
        for(Rect notch:cutouts)if(Rect.intersects(r,notch)||Rect.intersects(label,notch))return false;
        return r.contains(label)&&r.top>=0&&r.right<=width&&r.bottom<height*.18
                &&r.centerX()>width*.72&&r.width()<width*.31&&r.height()<height*.095
                &&Policy.fits(r.centerX(),r.centerY(),r.width(),r.height(),width,height);
    }
    private boolean besideBar(AccessibilityNodeInfo item){
        // The camera can be on only one side while its nominal inset is full width.
        // Native app actions only, never a positional press in this strip.
        if(cutouts.isEmpty())return false;
        Rect b=new Rect();item.getBoundsInScreen(b);
        if(b.top<0||b.left<0||b.right>width||b.bottom>height*.17||b.top>=insetTop
                ||b.centerX()<width*.72||b.height()>height*.10||b.width()>width*.33)return false;
        for(Rect hole:cutouts)if(Rect.intersects(b,hole))return false;
        return Policy.fits(b.centerX(),b.centerY(),b.width(),b.height(),width,height);
    }
    boolean fits(AccessibilityNodeInfo item){
        Rect r=new Rect();item.getBoundsInScreen(r);
        // Android 11 can report a status strip taller than the visible bar. Keep
        // the node center on-screen; the captured image still excludes the whole strip.
        return (r.top>=insetTop||(android.os.Build.VERSION.SDK_INT==30 && r.centerY()>insetTop))
                && r.bottom<=height-insetBottom
                && Policy.fits(r.centerX(),r.centerY(),r.width(),r.height(),width,height);
    }
    static String str(CharSequence t){return t==null?"":t.toString().trim();}
    @Override public void close(){for(AccessibilityNodeInfo item:all)item.recycle();}
}
