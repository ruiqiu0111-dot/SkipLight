package cn.skiplight.app;

import com.google.gson.*;
import java.io.*;
import java.util.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.regex.*;

/** Data only. No selector code, remote click coordinates or arbitrary patterns are executed. */
final class RuleBook {
    static final int FEED=667;
    static final RuleBook EMPTY=new RuleBook(0,Collections.emptyMap());
    final int version;
    final Map<String,Entry> apps;
    private RuleBook(int v,Map<String,Entry> a){version=v;apps=Collections.unmodifiableMap(a);}
    static final class Entry {
        final String pkg,name,activity;
        final boolean core,online,nativeOnly;
        final Set<String> tests;
        Entry(String p,String n,String a,boolean c,boolean o,Set<String> t){
            this(p,n,a,c,o,t,false);
        }
        private Entry(String p,String n,String a,boolean c,boolean o,Set<String> t,boolean only){
            pkg=p;name=n;activity=a;core=c;online=o;tests=Collections.unmodifiableSet(t);nativeOnly=only;
        }
        Entry supplement(Entry extra){
            if(extra==null||!extra.online||!pkg.equals(extra.pkg))return this;
            return new Entry(pkg,name,activity,core,false,extra.tests,nativeOnly);
        }
        boolean launch(String page){
            if(Policy.riskyPage(page))return false;
            if(!activity.equals("-")&&Arrays.asList(activity.split(",")).contains(page))return true;
            if(Policy.splashPage(page))return true;
            String simple=page.substring(page.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
            return START_PAGES.contains(simple);
        }
        boolean sparse(String page,int labels,long age){
            if(nativeOnly){
                if(age<0||age>=2200||labels>6||page.isEmpty()||Policy.riskyPage(page))return false;
                String simple=page.substring(page.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
                return LAUNCH_ONLY.contains(simple);
            }
            // A package alone never authorizes a click. Require an uncluttered
            // initial surface, strictly bounded age and a literal corner button.
            return age>=0&&age<3500&&labels<=(core?12:8)&&!Policy.riskyPage(page)
                    &&(launch(page)||(core&&age<2200&&labels<=6&&!page.isEmpty()));
        }
        boolean overlayClose(String text,String desc,boolean gesture,boolean landing,long age){
            return !online&&!nativeOnly&&"com.qiyi.video".equals(pkg)&&Policy.within(age)&&gesture&&landing
                    &&"关闭".equals(text)&&(desc.isEmpty()||"关闭".equals(desc));
        }
        boolean matches(String page,String id,String text,String desc,int labels,long age,
                        int width,int height,boolean clickable){
            return source(page,id,text,desc,labels,age,width,height,clickable,"android.widget.TextView")!=NONE;
        }
        // The two sources are evaluated on the same live node. An online selector
        // cannot authorize an arbitrary label, a touch coordinate or a new action.
        int source(String page,String id,String text,String desc,int labels,long age,
                   int width,int height,boolean clickable,String className){
            if(!Policy.within(age)||Policy.riskyPage(page)||excluded(pkg,page))return NONE;
            boolean explicit=literalAd(text,desc),bare=LessonPoint.bare(text,desc);
            boolean compact=sparse(page,labels,age);
            if(nativeOnly)return compact&&(bare||explicit)?LOCAL:NONE;
            String vid=localId(pkg,id);
            boolean inLaunch=launch(page);
            boolean verifiedId=appExitId(pkg,id)&&(bare||explicit)&&!page.isEmpty()&&width<500&&height<300;
            if(!tests.isEmpty()&&(verifiedId||(compact&&(inLaunch||core&&ZH.equals(pkg))))){
                for(String condition:tests){
                    if(condition.startsWith("CS1:")){
                        if(CommunitySelector.matches(condition,pkg,page,vid,text,desc,width,height,clickable,className))
                            return COMMUNITY;
                    }else if(bare&&compact&&inLaunch){
                        // 1.5.0/1.5.1 cache. The next manual update recompiles from source.
                        if(condition.startsWith("id:")&&vid.equals(condition.substring(3)))return COMMUNITY;
                        if((condition.equals("text")||condition.equals("click")&&clickable)
                                &&text.contains("跳过")&&text.length()<10&&width<500&&height<300)return COMMUNITY;
                    }
                }
            }
            if(online)return NONE;
            if(verifiedId)return LOCAL;
            // An explicit ad exit may sit on top of an already populated home page.
            // Keep the sparse-page requirement for generic two-character buttons.
            if(core&&explicit)return LOCAL;
            if(TRIP.equals(pkg)&&tripCaption(text,desc))return LOCAL;
            if(!compact)return NONE;
            if(bare||explicit)return LOCAL;
            return text.isEmpty()&&desc.isEmpty()&&clickable&&inLaunch&&NATIVE_IDS.contains(vid)?LOCAL:NONE;
        }
    }
    static final int NONE=0,LOCAL=1,COMMUNITY=2;
    static final String ZH="com.zhihu.android",TRIP="com.taobao.trip";
    // Exact resource names observed in Fliggy 10.0.16.104. These are hints
    // only: the visible label, bounds, ownership and sensitivity checks still apply.
    private static final Set<String> TRIP_IDS=new HashSet<>(Arrays.asList(
            "splash_biz_skip_ad","splash_skip_hint_tv","ksad_splash_skip_left_view",
            "ksad_splash_skip_right_view","ksad_splash_circle_skip_left_view",
            "ksad_splash_circle_skip_right_view","anythink_myoffer_splash_skip","sdm_myoffer_splash_skip"));
    static boolean appExitId(String pkg,String id){
        String vid=localId(pkg,id);
        return ZH.equals(pkg)&&("btn_skip".equals(vid)||"btn_skip_hot_zone".equals(vid))
                ||TRIP.equals(pkg)&&TRIP_IDS.contains(vid);
    }
    static boolean expectedParent(String pkg,String labelId,String parentId){
        if(parentId.isEmpty())return true; // Older releases may omit view IDs.
        String vid=localId(pkg,labelId);
        if(ZH.equals(pkg)&&"btn_skip".equals(vid))
            return "btn_skip_hot_zone".equals(localId(pkg,parentId));
        if(TRIP.equals(pkg)&&"splash_skip_hint_tv".equals(vid))
            return "splash_biz_skip_ad".equals(localId(pkg,parentId));
        return true;
    }
    static boolean excluded(String pkg,String page){
        if(!ZH.equals(pkg))return false;
        String relative=page.startsWith(pkg+".")?page.substring(pkg.length()):page;
        return relative.equals(".app.SearchActivity")||relative.equals(".comment.ui.activity.CommentListActivity")
                ||relative.equals(".feature.short_container_feature.ui.ShortContainerHostActivity");
    }
    static boolean tripCaption(String text,String desc){
        // Travel screens can be populated before the overlay is attached.
        // Only allow a self-contained ad caption, not an isolated counter.
        if(text.length()>24||desc.length()>24)return false;
        String t=Policy.compact(text),d=Policy.compact(desc);
        boolean primary=t.contains("跳过广告")&&Policy.skip(text,false);
        boolean spoken=d.contains("跳过广告")&&Policy.skip(desc,false);
        return primary&&(d.isEmpty()||d.equals(t)||d.equals("跳过")||d.equals("跳过广告")||d.equals("跳过广告按钮"))
                ||spoken&&(t.isEmpty()||t.equals("跳过")||t.equals("跳过广告"));
    }
    static boolean literalAd(String text,String desc){
        String t=Policy.compact(text),d=Policy.compact(desc);
        return ("跳过广告".equals(t)&&(d.isEmpty()||d.equals(t)||"跳过广告按钮".equals(d)))||
                (t.isEmpty()&&("跳过广告".equals(d)||"跳过广告按钮".equals(d)));
    }
    // Unknown applications only get a narrow, text-only launch rule. No main
    // screens, coordinates, image inference, unlabeled icons or third-party IDs.
    private static final Set<String> LAUNCH_ONLY=new HashSet<>(Arrays.asList(
            "splash","splashactivity","splashadactivity","splashscreen","splashscreenactivity",
            "welcome","welcomeactivity","welcomescreenactivity","launchactivity","startupactivity"));
    private static final Set<String> START_PAGES=new HashSet<>(Arrays.asList(
            "splashactivity","splashadactivity","splashscreenactivity","welcomescreenactivity",
            "welcomeactivity","launchactivity","launcheractivity","startsplashactivity","activitywelcome",
            "splashscreen","adactivity","startupactivity","adlaunchactivity"));
    private static final Set<String> NATIVE_IDS=new HashSet<>(Arrays.asList(
            "splash_skip_label","splash_skip_btn","splash_ad_skip","splash_ad_skip_btn",
            "splash_skip_view","tt_splash_skip_btn","ksad_splash_circle_skip_view","hiad_skip_text"));
    private static final Pattern PKG=Pattern.compile("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[A-Za-z][a-zA-Z0-9_]*)+");
    static boolean valid(String pkg){return pkg!=null&&pkg.length()<=160&&PKG.matcher(pkg).matches()
            &&!pkg.startsWith("cn.skiplight.")&&!Policy.denied(pkg,"");}
    static String localId(String pkg,String id){
        String prefix=pkg+":id/";
        return id.startsWith(prefix)?id.substring(prefix.length()):"";
    }
    static Entry personal(String pkg){return new Entry(pkg,"","-",true,false,Collections.emptySet());}
    static Entry nativeLaunch(String pkg){return new Entry(pkg,"","-",false,false,Collections.emptySet(),true);}
    static RuleBook builtIn(Reader data)throws IOException{
        Map<String,Entry> result=new LinkedHashMap<>();
        BufferedReader input=new BufferedReader(data);
        String row;
        while((row=input.readLine())!=null){
            if(row.trim().isEmpty())continue;
            String[] f=row.split("\t",-1);
            if(f.length!=4||!valid(f[0])||result.containsKey(f[0])||f[1].isEmpty()
                    ||!(f[3].equals("core")||f[3].equals("standard")))throw new IOException("Invalid catalog");
            result.put(f[0],new Entry(f[0],f[1],f[2],f[3].equals("core"),false,Collections.emptySet()));
        }
        if(result.isEmpty())throw new IOException("Empty catalog");
        return new RuleBook(1,result);
    }

    // Scope is one visible node. Never relax a disabled group, payment, custom
    // action or a predicate requiring uninspected parts of a page.
    private static final Set<String> GROUP_FIELDS=new HashSet<>(Arrays.asList("name","key","desc","matchTime",
            "actionMaximum","resetMatch","order","priorityTime","actionMaximumKey","fastQuery","rules",
            "enable","snapshotUrls","exampleUrls","excludeSnapshotUrls","forcedTime"));

    private static String part(JsonObject j,String key){
        JsonElement e=j.get(key);
        return e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString()?e.getAsString():"";
    }
    private static int number(JsonObject j,String key){
        JsonElement e=j.get(key);
        if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber())return -1;
        String value=e.getAsString();
        return value.matches("[1-9][0-9]{0,8}")?Integer.parseInt(value):-1;
    }
    private static boolean enabled(JsonObject j){
        return !j.has("enable")||enabledValue(j.get("enable"));
    }
    private static boolean enabledValue(JsonElement v){
        return v!=null&&v.isJsonPrimitive()&&v.getAsJsonPrimitive().isBoolean()&&v.getAsBoolean();
    }
    private static void collect(JsonObject g,String pkg,Set<String> accepted){
        if(!"开屏广告".equals(part(g,"name"))||!GROUP_FIELDS.containsAll(g.keySet())||!enabled(g)
                ||!"app".equals(part(g,"resetMatch"))||number(g,"matchTime")<3500
                ||number(g,"actionMaximum")!=1||!g.has("rules")||!g.get("rules").isJsonArray())return;
        for(JsonElement raw:g.getAsJsonArray("rules")){
            if(!raw.isJsonObject())continue;
            JsonObject r=raw.getAsJsonObject();
            if(r.has("excludeMatches")||(r.has("matches")&&r.has("anyMatches")))continue;
            if(r.has("matches")&&r.get("matches").isJsonArray()&&r.getAsJsonArray("matches").size()!=1)continue;
            accepted.addAll(CommunitySelector.compile(r,pkg));
        }
    }
    // Store only validated primitives, never the full subscription or other actions.
    // The checksum detects accidental local corruption. Origin authentication is HTTPS.
    private static byte[] digest(byte[] body)throws IOException{
        try{return MessageDigest.getInstance("SHA-256").digest(body);}
        catch(NoSuchAlgorithmException e){throw new IOException(e);}
    }
    byte[] encode()throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        DataOutputStream d=new DataOutputStream(out);
        d.writeInt(FEED);d.writeInt(version);d.writeInt(apps.size());
        for(Entry e:apps.values()){
            d.writeUTF(e.pkg);d.writeUTF(e.name);d.writeInt(e.tests.size());
            for(String condition:e.tests)d.writeUTF(condition);
        }
        d.write(digest(out.toByteArray()));
        return out.toByteArray();
    }
    static RuleBook decode(byte[] data)throws IOException{
        int size=data.length-32;
        if(size<12||!MessageDigest.isEqual(digest(Arrays.copyOf(data,size)),
                Arrays.copyOfRange(data,size,data.length)))throw new IOException("Invalid checksum");
        DataInputStream input=new DataInputStream(new ByteArrayInputStream(data,0,size));
        int type=input.readInt(),v=input.readInt(),count=input.readInt();
        if(type!=FEED||v<1||count<1||count>6000)throw new IOException("Invalid book");
        Map<String,Entry> result=new LinkedHashMap<>();
        for(int i=0;i<count;i++){
            String pkg=input.readUTF(),name=input.readUTF();
            int n=input.readInt();
            if(!valid(pkg)||result.containsKey(pkg)||n<1||n>24||Policy.denied(pkg,name))throw new IOException("Invalid entry");
            Set<String> conditions=new TreeSet<>();
            for(int j=0;j<n;j++){
                String c=input.readUTF();
                if(!c.equals("click")&&!c.equals("text")&&!c.matches("id:[A-Za-z0-9_]{1,72}")
                        &&!CommunitySelector.valid(c))
                    throw new IOException("Invalid condition");
                conditions.add(c);
            }
            result.put(pkg,new Entry(pkg,name,"-",false,true,conditions));
        }
        if(input.available()!=0)throw new IOException("Trailing data");
        return new RuleBook(v,result);
    }
    static RuleBook fromFeed(String text)throws IOException{
        try{
            if(text.length()>3*1024*1024)throw new IOException("Too large");
            JsonObject doc=JsonParser.parseString(text).getAsJsonObject();
            int v=number(doc,"version");
            if(number(doc,"id")!=FEED||v<1)throw new IOException("Wrong subscription");
            JsonArray apps=doc.getAsJsonArray("apps");
            if(apps==null||apps.size()>6000)throw new IOException("Unexpected size");
            Map<String,Entry> result=new LinkedHashMap<>();
            for(JsonElement raw:apps){
                if(!raw.isJsonObject())throw new IOException("Bad entry");
                JsonObject app=raw.getAsJsonObject();
                String pkg=part(app,"id"),name=part(app,"name");
                if(!valid(pkg)||!enabled(app)||Policy.denied(pkg,name)||Policy.riskyPage(pkg+".SplashActivity")||!app.has("groups")
                        ||!app.get("groups").isJsonArray()||name.length()>64)continue;
                Set<String> checks=new TreeSet<>();
                for(JsonElement group:app.getAsJsonArray("groups"))
                    if(group.isJsonObject())collect(group.getAsJsonObject(),pkg,checks);
                if(checks.isEmpty()||checks.size()>24)continue;
                if(result.containsKey(pkg))throw new IOException("Duplicate app");
                if(name.isEmpty()||name.matches("(?s).*[\\p{Cntrl}\\p{Cf}].*"))name=pkg;
                result.put(pkg,new Entry(pkg,name,"-",false,true,checks));
            }
            if(result.isEmpty())throw new IOException("No usable rules");
            return new RuleBook(v,result);
        }catch(RuntimeException|StackOverflowError ex){throw new IOException("Rules rejected",ex);}
    }
}
