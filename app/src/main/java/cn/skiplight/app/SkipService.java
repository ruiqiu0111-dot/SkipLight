package cn.skiplight.app;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Only a short, foreground-bound session may result in one action. */
public final class SkipService extends AccessibilityService {
    static volatile boolean connected;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Handler confirmation=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ExecutorService reader=Executors.newSingleThreadExecutor();
    private boolean reading,pendingChange;
    private int armed=-1,changeScans,treeRefreshes,visibilityChecks;
    private long lastRead;
    private volatile int token;
    private final Vision vision=new Vision();
    // Do not let a logo frame in ML Kit block an exit appearing on the next frame.
    private final ExecutorService ocrWorker=Executors.newSingleThreadExecutor();
    private final Vision ocr=new Vision();
    private boolean ocrRunning;
    private int ocrAttempts,decision;
    private final int[] checks={0,50,125,255,365,520,680,920,1190,1510,1850,2250,2770,3400,4150,4900,5340};
    private static final int SCREENSHOT_GAP=Build.VERSION.SDK_INT==30?1060:(Build.VERSION.SDK_INT>=34?340:395);
    private static final int WINDOW_SAMPLES=9, IDLE_CHECK_MS=510;
    private boolean windowCapture,confirming;
    private long lastHit=-1,nextVisual;
    private Runnable nextCheck;
    private boolean retimed;
    private int contentRevision;
    // Only an already accepted caption can retain its first image, in memory,
    // until the second frame is returned. Never compare across decisions.
    private Bitmap reference;
    private Vision.Result referenceFor;
    private int referenceTop,referenceBottom;
    private final Runnable discardFrame=()->{
        if(reference!=null)reference.recycle();
        reference=null;referenceFor=null;
    };
    private int shotGap=SCREENSHOT_GAP;
    private long start,received,lastShot=-2000;
    private Rect previousMoved;
    private long movedSince;
    private int movedWindow;
    private int duration=Policy.WINDOW_MS;
    private LessonPoint lessonPoint;
    private RuleBook.Entry profile;
    private boolean inWindow(){long age=SystemClock.elapsedRealtime()-start;return age>=0 && age<duration;}
    private int frames,topInset,bottomInset;
    private boolean busy,trial,teaching;
    private String foreground="",page="";
    private int demoId;
    private final SharedPreferences.OnSharedPreferenceChangeListener controlsChanged=(prefs,key)->{
        if(Local.EXPANDED.equals(key)){stop();configureControls();}
    };
    private void configureControls(){
        AccessibilityServiceInfo info=getServiceInfo();
        if(info==null)return;
        int prior=info.flags;
        if(Local.on(this,Local.EXPANDED))info.flags|=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
        else info.flags&=~AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
        if(info.flags!=prior)setServiceInfo(info);
    }
    @Override protected void onServiceConnected(){
        connected=true;
        Rules.get(this);
        Local.prefs(this).registerOnSharedPreferenceChangeListener(controlsChanged);
        configureControls();
    }
    @Override public void onInterrupt(){stop();}
    @Override public void onDestroy(){
        Local.prefs(this).unregisterOnSharedPreferenceChangeListener(controlsChanged);
        connected=false;stop();Local.Lesson.clear();reader.shutdown();
        worker.execute(vision::close);worker.shutdown();
        ocrWorker.execute(ocr::close);ocrWorker.shutdown();super.onDestroy();
    }
    private void stop(){
        armed=-1;pendingChange=false;token++;ui.removeCallbacksAndMessages(null);
        confirmation.removeCallbacksAndMessages(null);
        discardFrame.run();
        confirming=false;busy=false;nextCheck=null;nextVisual=0;
    }
    // A burst of layout events schedules a single scan of the current window.
    // Never let a notification rearm a cancelled session or postpone its deadline.
    private void contentChange(){
        if(armed!=token||pendingChange||!inWindow()||changeScans>=12)return;
        int generation=token;
        pendingChange=true;
        ui.postDelayed(()->{
            pendingChange=false;
            if(generation!=token||armed!=generation||!inWindow())return;
            if(reading){contentChangeAfterRead=true;return;}
            changeScans++;
            inspect(generation,true);
        },Math.max(0,lastRead+40-SystemClock.elapsedRealtime()));
    }
    private boolean contentChangeAfterRead;
    // Developer diagnostics contain no app identifiers, window strings or screenshots.
    private void trace(String code){
        if(android.util.Log.isLoggable("SkipLight",android.util.Log.DEBUG))
            android.util.Log.d("SkipLight",code+" elapsed_ms="+(SystemClock.elapsedRealtime()-start));
    }
    private boolean timerEvent(AccessibilityEvent event) {
        if(event.getEventType()!=AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED||event.isPassword()
                ||!inWindow())return false;
        boolean label="android.widget.TextView".equals(Scene.str(event.getClassName()));
        AccessibilityNodeInfo n=event.getSource();
        try{
            if(n!=null&&(n.isEditable()||n.isPassword()))return false;
            if(n!=null&&"android.widget.TextView".equals(Scene.str(n.getClassName()))
                    &&Policy.ticking(Scene.str(n.getText())))return true;
            if(!label)return false;
            // On Android 11 a changing label can arrive without an accessible source.
            // Only request another protected inspection, never act on event text.
            for(CharSequence value:event.getText())if(Policy.ticking(Scene.str(value)))return true;
            return event.getText().isEmpty()&&event.getAddedCount()==0&&event.getRemovedCount()==0;
        }finally{if(n!=null)n.recycle();}
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(e.getEventType()==AccessibilityEvent.TYPE_WINDOWS_CHANGED){
            // This event may have no package. It may request a protected re-read
            // of an already armed app, never start a session or supply a click.
            int changes=e.getWindowChanges();
            if(armed==token&&inWindow()&&(changes&(AccessibilityEvent.WINDOWS_CHANGE_ADDED|
                    AccessibilityEvent.WINDOWS_CHANGE_REMOVED|AccessibilityEvent.WINDOWS_CHANGE_ACTIVE|
                    AccessibilityEvent.WINDOWS_CHANGE_FOCUSED))!=0){
                contentRevision++;contentChange();
            }
            return;
        }
        long delivery=Math.max(0,SystemClock.uptimeMillis()-e.getEventTime());
        long arrived=SystemClock.elapsedRealtime();
        String pkg=Scene.str(e.getPackageName());
        if(pkg.isEmpty())return;
        if(e.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){
            if(!pkg.equals(foreground)||armed!=token||!inWindow())return;
            if(e.getEventType()==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED||timerEvent(e)){
                contentRevision++;
                // Allow actual content changes a few frames to draw. A stale launch
                // notification must not consume this one adjustment per sample.
                if(windowCapture&&nextCheck!=null&&!retimed&&changeScans<12){
                    retimed=true;
                    ui.removeCallbacks(nextCheck);
                    nextCheck=null;
                    planVisual(token,SystemClock.elapsedRealtime()+55);
                }
                contentChange();
            }else{
                if(inWindow())trace(e.getEventType()==AccessibilityEvent.TYPE_VIEW_CLICKED?"INPUT":"TEXT_CHANGE");
                stop();
            }
            return;
        }
        String name=Scene.str(e.getClassName());
        boolean demo=getPackageName().equals(pkg)&&PracticeActivity.running;
        if(pkg.equals(foreground)&&(!demo||demoId==PracticeActivity.serial)){
            if(Policy.riskyPage(name)||RuleBook.excluded(pkg,name)){trace("SENSITIVE_PAGE");stop();}
            else if(name.startsWith(pkg+".")||name.endsWith("Activity")){
                page=name;
                contentChange();
            }
            return;
        }
        if(armed==token&&inWindow())trace("SWITCH");
        stop();foreground=pkg;page=name;trial=demo;demoId=PracticeActivity.serial;
        if(!demo&&(getPackageName().equals(pkg)||!Local.allowed(this,pkg)))return;
        if(Local.on(this,Local.PAUSE)||Policy.riskyPage(page)||RuleBook.excluded(pkg,page)||locked())return;
        received=arrived;start=received-delivery;frames=0;
        lastHit=-1;ocrAttempts=0;decision=0;
        windowCapture=Build.VERSION.SDK_INT>=34;
        teaching=Local.Lesson.armed(pkg);
        profile=teaching||demo?null:Rules.get(this).resolve(pkg);
        lessonPoint=!teaching&&Local.on(this,Local.VISION)?LessonPoint.read(Local.learned(this,pkg),!Local.on(this,"fixedLesson")):null;
        duration=!teaching&&Local.on(this,"longer")?Policy.EXTENDED_MS:Policy.WINDOW_MS;
        if(!inWindow())return;
        trace("START");
        int generation=token;
        armed=generation;changeScans=0;treeRefreshes=0;visibilityChecks=0;
        lastRead=0;contentChangeAfterRead=false;previousMoved=null;
        for(int delay:checks)ui.postDelayed(()->inspect(generation),delay);
        if(duration>Policy.WINDOW_MS)for(int delay=5650;delay<duration;delay+=610)
            ui.postDelayed(()->inspect(generation),delay);
    }
    private boolean locked(){
        return getSystemService(KeyguardManager.class).isKeyguardLocked()||!getSystemService(PowerManager.class).isInteractive();
    }
    private boolean alive(int version){
        return token==version&&inWindow()&&!locked()&&
                (trial?PracticeActivity.running&&PracticeActivity.serial==demoId&&!Local.on(this,Local.PAUSE):Local.selected(this,foreground));
    }
    private Scene scene(int generation,String expected,long deadline,boolean splash,LessonPoint point,
                        RuleBook.Entry rule,String activity){
        if(generation!=token||SystemClock.elapsedRealtime()>=deadline)return null;
        AccessibilityNodeInfo root=Build.VERSION.SDK_INT>=34
                ?getRootInActiveWindow(AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_BREADTH_FIRST
                        |AccessibilityNodeInfo.FLAG_PREFETCH_UNINTERRUPTIBLE)
                :getRootInActiveWindow();
        if(root==null){trace("NO_ROOT");return null;}
        boolean ok=false;
        WindowMetrics metrics=getSystemService(WindowManager.class).getMaximumWindowMetrics();
        Rect display=metrics.getBounds();
        Insets bars=metrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        if(generation!=token){root.recycle();return null;}
        int w=display.width(),h=display.height();
        int contentTop=bars.top;
        Rect bounds=new Rect();
        List<AccessibilityWindowInfo> windows=getWindows();
        for(AccessibilityWindowInfo window:windows){
            if(window.getId()==root.getWindowId() && window.isActive() && window.isFocused()
                    &&window.getType()==AccessibilityWindowInfo.TYPE_APPLICATION){
                window.getBoundsInScreen(bounds);
                ok=bounds.width()>=w*.97&&bounds.height()>=h*.82;
            }
        }
        for(AccessibilityWindowInfo window:windows){
            if(window.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD)ok=false;
            if(window.getId()!=root.getWindowId()&&window.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION){
                window.getBoundsInScreen(bounds);
                if(bounds.intersects(bars.left,bars.top,w-bars.right,h-bars.bottom)){
                    // Android 11 may report the nominal status bar rather than its full cutout height.
                    // Exclude the entire measured strip from both native and visual clicks.
                    boolean statusStrip=Build.VERSION.SDK_INT==30 && bars.top>0
                            && window.getType()==AccessibilityWindowInfo.TYPE_SYSTEM
                            && !window.isActive()&&!window.isFocused() && bounds.top==0
                            && bounds.left==0&&bounds.right==w&&bounds.bottom<=h*.105;
                    if(statusStrip) contentTop=Math.max(contentTop,bounds.bottom);
                    else ok=false;
                }
            }
            window.recycle();
        }
        if(!ok||w>h||generation!=token||!expected.equals(Scene.str(root.getPackageName()))){
            trace(!ok?"INACTIVE_WINDOW":"CHANGED_WINDOW");root.recycle();return null;
        }
        DisplayCutout cutout=metrics.getWindowInsets().getDisplayCutout();
        Scene s=new Scene(root,w,h,deadline,splash,point,contentTop,bars.bottom,
                rule,activity,SystemClock.elapsedRealtime()-start,
                cutout==null?java.util.Collections.emptyList():cutout.getBoundingRects());
        return s;
    }
    // Coalesce scans. Background binder reads must never stall the service event loop.
    private void readWindow(int version,Consumer<Scene> callback) {
        if(reader.isShutdown()){callback.accept(null);return;}
        final long deadline=start+duration;
        final String expected=foreground;
        final boolean splash=duration>Policy.WINDOW_MS&&Policy.splashPage(page);
        final LessonPoint point=lessonPoint;
        final RuleBook.Entry rule=profile;
        final String activity=page;
        final long queued=SystemClock.elapsedRealtime();
        reader.execute(()->{
            Scene current=null;
            try{current=scene(version,expected,deadline,splash,point,rule,activity);}
            catch(RuntimeException ignored){trace("WINDOW_"+ignored.getClass().getSimpleName());}
            final Scene snapshot=current;
            final long captured=SystemClock.elapsedRealtime();
            getMainExecutor().execute(()->{
                try(Scene s=snapshot){
                    if(!alive(version)||!expected.equals(foreground)||(rule!=null&&!activity.equals(page))
                            ||SystemClock.elapsedRealtime()-captured>300){
                        callback.accept(null);return;
                    }
                    if(s!=null){
                        topInset=s.insetTop;bottomInset=s.insetBottom;
                        if(android.util.Log.isLoggable("SkipLight",android.util.Log.DEBUG))
                            trace("SCAN nodes="+s.all.size()+" ms="+(captured-queued));
                    }
                    callback.accept(s);
                }catch(RuntimeException ex){if(version==token)stop();}
            });
        });
    }
    private void planVisual(int version,long requested){
        long due=Math.max(requested,lastShot+shotGap);
        if(nextCheck!=null){
            if(nextVisual<=due)return;
            ui.removeCallbacks(nextCheck);
        }
        nextVisual=due;
        nextCheck=()->{
            if(version!=token)return;
            nextCheck=null;
            long ready=Math.max(lastRead+30,nextVisual);
            if(ready>SystemClock.elapsedRealtime()){
                planVisual(version,ready);return;
            }
            nextVisual=0;
            inspect(version);
        };
        ui.postDelayed(nextCheck,Math.max(0,due-SystemClock.elapsedRealtime()));
    }
    // A native button may have become actionable while the screen was captured.
    // All paths share the same live target and session checks.
    private boolean applyNode(int version,Scene s){
        long found=SystemClock.elapsedRealtime();
        if(!s.refreshTarget())return false;
        if(!alive(version)||!inWindow()){trace("LATE_NODE");stop();return true;}
        if(s.taughtExit&&(!Local.on(this,Local.VISION)||Local.learned(this,foreground).isEmpty()))return true;
        if(!Policy.within(found-start)&&!s.ad&&!s.taughtExit&&!s.launchExit&&!s.directExit&&
                !Policy.skipId(Scene.str(s.target.getViewIdResourceName())))return true;
        if(!s.target.performAction(AccessibilityNodeInfo.ACTION_CLICK))return false;
        String method=s.ruleExit?(s.communityExit?"社区规则":profile.nativeOnly?"扩展控件":"开屏规则"):s.taughtExit?"示范控件":"控件识别";
        trace(s.ruleExit?"ACTION_RULE":s.taughtExit?"ACTION_TAUGHT_NODE":"ACTION_NODE");stop();
        long completed=SystemClock.elapsedRealtime();
        if(!trial)Local.record(this,method,completed-start,completed-found,received-start);
        return true;
    }
    private void inspect(int version){inspect(version,false);}
    private void inspect(int version,boolean eventDriven){
        if((confirming&&!eventDriven)||armed!=version||!inWindow())return;
        final boolean duringConfirmation=confirming;
        if(reading){contentChangeAfterRead=true;return;}
        if(SystemClock.elapsedRealtime()-lastRead<30||!alive(version))return;
        reading=true;lastRead=SystemClock.elapsedRealtime();
        readWindow(version,s->{
            reading=false;
            if(contentChangeAfterRead){contentChangeAfterRead=false;contentChange();}
            if(s==null)return;
            if(!inWindow()){trace("LATE_READ");stop();return;}
            if(s.ad||s.exitText||s.gesture||s.landing)
                trace("CUES ad="+s.ad+" exit="+s.exitText+" gesture="+s.gesture+" landing="+s.landing+" target="+(s.target!=null)+" splash="+Policy.splashPage(page)+" launchExit="+s.launchExit);
            if(s.blocked||s.ambiguous){trace(s.blocked?"GUARDED":"AMBIGUOUS");stop();return;}
            long age=SystemClock.elapsedRealtime()-start;
            if(teaching){
                if(!Local.Lesson.armed(foreground)||Local.Lesson.ready()){stop();return;}
                if(age>=1000 && !busy && frames<2) {
                    String layout=s.layoutKey();
                    capture(version,s.window,layout,s.ad,bitmap->{
                        if(Local.Lesson.armed(foreground)&&!Local.Lesson.ready()){
                            Local.Lesson.layout=layout;
                            Local.Lesson.frame=bitmap;
                            stop();
                        }else bitmap.recycle();
                    });
                }
                return;
            }
            if(s.unavailableExit){previousMoved=null;return;}
            if(s.waitingForVisibility){
                if(visibilityChecks++<6)ui.postDelayed(()->inspect(version),45);
                return;
            }
            // A small overlay may be returned before its labels are exposed.
            // Drop only that app subtree at most twice. Do not invalidate a
            // visual confirmation or request new captures here.
            long sinceWindow=SystemClock.elapsedRealtime()-received;
            if(Build.VERSION.SDK_INT>=33&&profile!=null&&profile.core&&!s.exitText
                    &&s.all.size()<=32&&!confirming&&treeRefreshes<2
                    &&sinceWindow>=(treeRefreshes==0?40:240)&&sinceWindow<1000){
                treeRefreshes++;
                clearCachedSubtree(s.all.get(0));
                ui.postDelayed(()->inspect(version),40);
            }
            // When a taught caption relocates, wait for the launch animation to settle.
            if(s.movedLabel!=null){
                long now=SystemClock.elapsedRealtime();
                if(previousMoved==null||movedWindow!=s.window||!previousMoved.equals(s.movedLabel)){
                    previousMoved=new Rect(s.movedLabel);movedWindow=s.window;movedSince=now;
                    ui.postDelayed(()->inspect(version),98);
                    return;
                }
                if(now-movedSince<75||now-received<215)return;
            }else previousMoved=null;
            if(applyNode(version,s))return;
            // New native controls can become clickable during a pending visual
            // confirmation. A non-match must leave the two-frame gesture path intact.
            if(duringConfirmation||confirming)return;
            // On Android 11 a second capture needs a longer interval. Avoid spending
            // the first capture on the system launch animation.
            int firstVisualMs=windowCapture?0:(Build.VERSION.SDK_INT==30?565:245);
            int limit=windowCapture?WINDOW_SAMPLES:3;
            boolean normal=SystemClock.elapsedRealtime()-received>=firstVisualMs
                    &&age<(windowCapture?Policy.WINDOW_MS-650:4100)&&frames<limit;
            boolean extra=age>=Policy.WINDOW_MS&&age<duration-700 && frames<limit+2 &&
                    age-(lastShot-start)>=1800;
            if(!busy&&(normal||extra)&&SystemClock.elapsedRealtime()>=nextVisual&&Local.on(this,Local.VISION)){
                int win=s.window;
                boolean ad=s.ad;
                String layout=s.layoutKey(), record=Local.learned(this,foreground);
                String learned=record.startsWith(layout)?record.substring(layout.length()):"";
                boolean visualRule=s.ruleVisual;
                capture(version,win,layout,ad,image->analyze(version,win,layout,image,ad,learned,visualRule));
            }
        });
    }
    private void capture(int version,int win,String layout,boolean expectedAd,Consumer<Bitmap> receive){
        capture(version,win,layout,expectedAd,false,receive);
    }
    private void capture(int version,int win,String layout,boolean expectedAd,boolean requireRule,Consumer<Bitmap> receive){
        long now=SystemClock.elapsedRealtime();
        if(!alive(version)||now-lastShot<shotGap){confirming=false;return;}
        if(nextCheck!=null)ui.removeCallbacks(nextCheck);
        nextCheck=null;nextVisual=0;retimed=false;
        busy=true;lastShot=now;frames++;
        final boolean useWindow=windowCapture&&!teaching;
        trace((useWindow?"WINDOW_FRAME_":"FRAME_")+frames);
        try{
            TakeScreenshotCallback callback=new TakeScreenshotCallback(){
                @Override public void onFailure(int reason){
                    if(token!=version)return;
                    busy=false;confirming=false;trace("CAPTURE_DENIED_"+reason);
                    if(reason==ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                        backoff(version);
                    } else if(useWindow && (reason==ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR ||
                            reason==ERROR_TAKE_SCREENSHOT_INVALID_WINDOW)) {
                        windowCapture=false;
                    } else stop();
                }
                @Override public void onSuccess(ScreenshotResult result){
                    final HardwareBuffer buffer=result.getHardwareBuffer();
                    if(!alive(version)){buffer.close();return;}
                    readWindow(version,s->{
                        if(version!=token){buffer.close();return;}
                        busy=false;confirming=false;
                        try(HardwareBuffer ignored=buffer){
                            if(s==null||s.window!=win||s.blocked||s.ambiguous||s.unavailableExit||s.ad!=expectedAd||
                                    (requireRule&&!s.ruleVisual)||!s.layoutKey().equals(layout)){
                                trace("CONTEXT_CHANGED");return;
                            }
                            if(s.waitingForVisibility)return;
                            if(!teaching&&s.movedLabel==null&&s.ruleExit&&s.target!=null&&applyNode(version,s))return;
                            if(buffer.getWidth()!=s.width||buffer.getHeight()!=s.height){
                                trace("WINDOW_SIZE_CHANGED");windowCapture=false;return;
                            }
                            if(!alive(version)||SystemClock.elapsedRealtime()-now>1050)return;
                            Bitmap hardware=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                            if(hardware==null)return;
                            Bitmap copy=hardware.copy(Bitmap.Config.ARGB_8888,false);
                            hardware.recycle();
                            if(copy!=null)receive.accept(copy);
                        }
                    });
                }
            };
            if(useWindow && Build.VERSION.SDK_INT>=34)takeScreenshotOfWindow(win,getMainExecutor(),callback);
            else takeScreenshot(Display.DEFAULT_DISPLAY,getMainExecutor(),callback);
        }catch(RuntimeException ex){busy=false;stop();}
    }
    private void backoff(int version){
        shotGap=Math.min(1200,shotGap+100);
        ui.postDelayed(()->inspect(version),shotGap);
    }
    private void analyze(int version,int window,String layout,Bitmap image,boolean ad,String learned,boolean visualRule){
        busy=true;
        int top=topInset,bottom=bottomInset;
        LessonPoint point=lessonPoint;
        boolean fastOnly=frames==1&&SystemClock.elapsedRealtime()-received<450;
        final long frameAt=lastShot;
        worker.execute(()->{
            Vision.Result result=null;
            try {result=vision.quick(this,image,ad,learned,top,bottom,point,visualRule);}
            catch(Exception | LinkageError ex){/* No fast decision. */}
            Vision.Result choice=result;
            getMainExecutor().execute(()->{
                if(version==token)busy=false;
                if(!alive(version)||!Local.on(this,Local.VISION)){image.recycle();return;}
                boolean transfer=false;
                try{
                    if(choice==Vision.CONFLICT){trace("CONFLICT");stop();return;}
                    if(choice!=null){
                        // Visible text can change after a node refresh. Every visual gesture
                        // requires a second, independently captured, current window image.
                        if(choice.letters>0&&windowCapture&&shotGap<500
                                &&image.getAllocationByteCount()<=12*1024*1024
                                &&!getSystemService(android.app.ActivityManager.class).isLowRamDevice()){
                            confirmation.removeCallbacks(discardFrame);
                            discardFrame.run();
                            reference=image;referenceFor=choice;transfer=true;
                            referenceTop=top;referenceBottom=bottom;
                            confirmation.postDelayed(discardFrame,520);
                        }
                        confirm(version,window,layout,ad,point,choice);
                        return;
                    }
                    // Bound idle sampling. A real layout change can bring the next
                    // sample forward as soon as the system interval permits.
                    if(windowCapture&&frames<WINDOW_SAMPLES){
                        planVisual(version,lastShot+IDLE_CHECK_MS);
                    }else if(fastOnly)planVisual(version,lastShot+shotGap);
                    if(!fastOnly&&!ocrRunning&&!ocrWorker.isShutdown()&&ocrAttempts<2){
                        transfer=true;
                        recognize(version,window,layout,ad,point,image,top,bottom,frameAt);
                    }
                }finally{if(!transfer)image.recycle();}
            });
        });
    }

    private void recognize(int version,int win,String layout,boolean ad,LessonPoint point,
                           Bitmap image,int top,int bottom,long frameAt){
        ocrRunning=true;ocrAttempts++;trace("OCR_BEGIN");
        final int baseline=decision;
        ocrWorker.execute(()->{
            Vision.Result result=null;
            try{result=ocr.recognize(this,image,ad,top,bottom,point);}
            catch(Exception | LinkageError ex){ /* Never guess. */ }
            finally{image.recycle();}
            final Vision.Result choice=result;
            getMainExecutor().execute(()->{
                ocrRunning=false;
                if(choice!=null&&version==token)
                    offerOcr(version,win,layout,ad,point,choice,baseline,frameAt,0);
            });
        });
    }
    private void offerOcr(int version,int win,String layout,boolean ad,LessonPoint point,
                          Vision.Result choice,int baseline,long frameAt,int retries){
        if(!alive(version)||decision!=baseline||confirming||!Local.on(this,Local.VISION)
                ||SystemClock.elapsedRealtime()-frameAt>4500)return;
        if(busy){
            if(retries<5)ui.postDelayed(()->offerOcr(version,win,layout,ad,point,choice,
                    baseline,frameAt,retries+1),40);
            return;
        }
        confirm(version,win,layout,ad,point,choice);
    }
    private void confirm(int version,int window,String layout,boolean ad,LessonPoint point,Vision.Result choice){
        if(!Policy.within(SystemClock.elapsedRealtime()-start)&&!ad&&!choice.contextual)return;
        lastHit=SystemClock.elapsedRealtime();
        trace("HIT_"+choice.method);
        decision++;
        busy=true;confirming=true;
        confirmation.postDelayed(()->{
            if(version!=token)return;
            busy=false;
            if(!alive(version)||!Local.on(this,Local.VISION)){confirming=false;return;}
            int revision=contentRevision;
            capture(version,window,layout,ad,choice.byRule,b->{
                if(revision!=contentRevision){trace("UPDATED_DURING_CAPTURE");b.recycle();return;}
                if(choice.letters!=0){
                    confirmCaption(version,choice,b,ad,point,revision);
                    return;
                }
                try {
                    Patch before=choice.patch;
                    Patch after=new Patch(b,before.x,before.y,before.r);
                    if(before.y>topInset && before.y<b.getHeight()-bottomInset &&
                            before.similarity(after)>.87&&alive(version)&&Local.on(this,Local.VISION)){
                        press(before,choice.method);
                    }
                }finally{b.recycle();}
            });
        },Math.max(0,lastShot+shotGap-lastHit));
    }
    private void confirmCaption(int version,Vision.Result choice,Bitmap bitmap,boolean ad,LessonPoint lesson,int revision){
        int top=topInset,bottom=bottomInset;
        long captured=SystemClock.elapsedRealtime();
        busy=true;confirming=true;
        final Bitmap first=referenceFor==choice&&referenceTop==top&&referenceBottom==bottom?reference:null;
        if(first!=null){
            confirmation.removeCallbacks(discardFrame);
            reference=null;referenceFor=null;
        }
        worker.execute(()->{
            Patch next=null;
            try{
                // Full pixel equality preserves the first frame's uniqueness check.
                // A changed pixel, inset or format requires a complete new scan.
                if(first!=null&&first.sameAs(bitmap)){
                    trace("PIXELS_IDENTICAL");next=choice.patch;
                }else next=vision.reconfirmCaption(bitmap,choice,ad,lesson,top,bottom);
            }catch(RuntimeException ignored){ /* failed second read: no action */ }
            finally{if(first!=null)first.recycle();bitmap.recycle();}
            Patch confirmed=next;
            getMainExecutor().execute(()->{
                if(version!=token)return;
                busy=false;confirming=false;
                if(!alive(version)||!Local.on(this,Local.VISION))return;
                if(confirmed==null||revision!=contentRevision||SystemClock.elapsedRealtime()-captured>230){
                    trace("CAPTION_CHANGED");return;
                }
                trace("CAPTION_VERIFIED");
                press(confirmed,choice.method);
            });
        });
    }
    private void press(Patch p,String method){
        stop();
        boolean example=trial;
        final long origin=start,hit=lastHit,delivery=received-start;
        Path path=new Path(); path.moveTo(p.x,p.y);
        GestureDescription gesture=new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path,0,windowCapture?18:55)).build();
        if(!inWindow()){trace("LATE_GESTURE");return;}
        dispatchGesture(gesture,new GestureResultCallback(){
            @Override public void onCompleted(GestureDescription g){
                trace("ACTION_VISUAL_"+method);
                long now=SystemClock.elapsedRealtime();
                if(!example)Local.record(SkipService.this,method,now-origin,hit>=origin?now-hit:-1,delivery);
            }
        },null);
    }
}
