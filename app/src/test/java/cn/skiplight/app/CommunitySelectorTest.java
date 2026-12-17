package cn.skiplight.app;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import java.util.Set;
import static org.junit.Assert.*;

public final class CommunitySelectorTest {
    private static JsonObject json(String value) {
        return JsonParser.parseString(value).getAsJsonObject();
    }
    private static Set<String> compile(String value) {
        return CommunitySelector.compile(json(value), "com.zhihu.android");
    }
    private static boolean match(Set<String> rules, String activity, String id, String text,
                                int width, int height) {
        for (String rule : rules)
            if (CommunitySelector.matches(rule, "com.zhihu.android",
                    "com.zhihu.android" + activity, id, text, "", width, height, true,
                    "android.widget.TextView")) return true;
        return false;
    }

    @Test public void zhihuTopLevelOrAndActivityExclusion() {
        Set<String> rules=compile("{activityIds:['.LauncherActivity'],"
                +"excludeActivityIds:['.app.SearchActivity','.comment.ui.activity.CommentListActivity'],"
                +"matches:'([vid=\\\"btn_skip\\\"][visibleToUser=true]) || "
                +"([text*=\\\"跳过\\\"][text.length<10][width<500 && height<300][visibleToUser=true])'}");
        assertEquals(2,rules.size());
        assertTrue(match(rules,".LauncherActivity","btn_skip","跳过",150,64));
        assertTrue(match(rules,".LauncherActivity","other","跳过广告",200,64));
        assertFalse(match(rules,".app.SearchActivity","btn_skip","跳过",150,64));
        assertFalse(match(rules,".LauncherActivity","btn_skip","跳过",500,64));
        assertFalse(match(rules,".LauncherActivity","btn_skip","跳过片头",150,64));
        assertFalse(match(rules,".LauncherActivity","btn_skip","跳过并领取",150,64));
    }

    @Test public void vidOnlyStillNeedsIndependentVisibleSkipLabel() {
        Set<String> rules=compile("{matches:'[vid=\\\"btn_skip\\\"][visibleToUser=true]'}");
        assertEquals(1,rules.size());
        assertTrue(match(rules,".LauncherActivity","btn_skip","跳过",150,64));
        assertFalse(CommunitySelector.matches(rules.iterator().next(),"com.zhihu.android",
                "com.zhihu.android.LauncherActivity","btn_skip","","",150,64,true,"TextView"));
        assertFalse(match(rules,".LoginActivity","btn_skip","跳过",150,64));
    }

    @Test public void classDescClickAndSimpleActivityAreSupported() {
        Set<String> rules=compile("{activityIds:'com.zhihu.android.WelcomeActivity',"
                +"matches:'TextView[desc*=\\\"跳过广告\\\"][text.length<=10][width<500 && height<=299]"
                +"[visibleToUser=true][clickable=true]'}");
        assertEquals(1,rules.size());
        assertTrue(CommunitySelector.matches(rules.iterator().next(),"com.zhihu.android",
                "com.zhihu.android.WelcomeActivity","skip","跳过广告","跳过广告",
                160,60,true,"android.widget.TextView"));
        assertFalse(CommunitySelector.matches(rules.iterator().next(),"com.zhihu.android",
                "com.zhihu.android.MainActivity","skip","跳过广告","跳过广告",
                160,60,true,"android.widget.TextView"));
        assertFalse(CommunitySelector.matches(rules.iterator().next(),"com.zhihu.android",
                "com.zhihu.android.WelcomeActivity","skip","跳过广告","跳过广告",
                160,60,false,"android.widget.TextView"));
    }

    @Test public void rejectsAmbiguousArraysExclusionsAndUnsafeSelectors() {
        assertTrue(compile("{matches:['[text*=\\\"跳过\\\"][text.length<10][visibleToUser=true]',"
                +"'[vid=\\\"btn_skip\\\"][visibleToUser=true]']}").isEmpty());
        assertTrue(compile("{matches:'[text*=\\\"跳过\\\"][text.length<10][visibleToUser=true]',"
                +"anyMatches:'[vid=\\\"btn_skip\\\"][visibleToUser=true]'}").isEmpty());
        assertTrue(compile("{matches:'[text*=\\\"跳过\\\"][text.length<10][visibleToUser=true]',"
                +"excludeMatches:'[text=\\\"帮助\\\"]'}").isEmpty());
        for(String selector:new String[]{
                "[text~=\\\"跳过.*\\\"][text.length<10][visibleToUser=true]",
                "[text*=\\\"跳过\\\"][text.length<11][visibleToUser=true]",
                "[text*=\\\"跳过\\\"][text.length<10][width<501 && height<300][visibleToUser=true]",
                "[vid=\\\"reward_video_skip\\\"]",
                "[text*=\\\"跳过\\\"][text.length<10][visibleToUser=true] - *",
                "@[clickable=true] > [text*=\\\"跳过\\\"][text.length<10][visibleToUser=true]"
        })assertTrue(selector,compile("{matches:'"+selector+"'}").isEmpty());
        assertTrue(CommunitySelector.compile(json("{activityIds:'X',matches:"
                +"'[text*=\\\"跳过\\\"][text.length<10][visibleToUser=true]'}"),
                "com.zhihu.android").isEmpty());
    }

    @Test public void implicitVisibilityStillRequiresALiteralLabel(){
        Set<String> rules=compile("{matches:'[vid=\"skip\"]'}");
        assertEquals(1,rules.size());
        assertTrue(match(rules,".WelcomeActivity","skip","跳过",130,65));
        assertFalse(match(rules,".WelcomeActivity","skip","立即下载",130,65));
        assertFalse(match(rules,".WelcomeActivity","skip","",130,65));
    }
    @Test public void anyMatchesArrayIsOnlyAnExplicitIndependentOr() {
        Set<String> rules=compile("{anyMatches:['[text*=\\\"跳过\\\"][text.length<10][visibleToUser=true]',"
                +"'[vid=\\\"btn_skip\\\"][visibleToUser=true]']}");
        assertEquals(2,rules.size());
        assertTrue(match(rules,".LauncherActivity","btn_skip","跳过",150,64));
    }

    @Test public void serializedSelectorIsStrictAndWriteUtfSafe() throws Exception {
        for(String encoded:compile("{activityIds:['.LauncherActivity'],"
                +"matches:'([vid=\\\"btn_skip\\\"][visibleToUser=true]) || "
                +"([text*=\\\"跳过\\\"][text.length<10][visibleToUser=true])'}")){
            assertTrue(CommunitySelector.valid(encoded));
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
            new java.io.DataOutputStream(bytes).writeUTF(encoded);
            assertTrue(CommunitySelector.valid(new java.io.DataInputStream(
                    new java.io.ByteArrayInputStream(bytes.toByteArray())).readUTF()));
        }
        assertFalse(CommunitySelector.valid("CS1:AAAA"));
    }
}
