package cn.skiplight.app;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public final class RuleFetchTest {
    @Test public void acceptsExactlyTheByteLimit() throws Exception {
        byte[] source = {1, 2, 3, 4};
        assertArrayEquals(source, RuleFetch.readBounded(new ByteArrayInputStream(source), 4));
    }

    @Test public void rejectsOneByteOverTheLimit() throws Exception {
        try {
            RuleFetch.readBounded(new ByteArrayInputStream(new byte[]{1, 2, 3, 4, 5}), 4);
            fail("Expected size limit failure");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("size limit"));
        }
    }

    @Test public void countsUtf8BytesRatherThanCharacters() throws Exception {
        byte[] source = "跳过".getBytes(StandardCharsets.UTF_8);
        assertEquals(6, source.length);
        byte[] downloaded = RuleFetch.readBounded(new ByteArrayInputStream(source), 6);
        assertEquals("跳过", RuleFetch.decodeUtf8(downloaded));
        try {
            RuleFetch.readBounded(new ByteArrayInputStream(source), 5);
            fail("Expected byte-based size limit failure");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("size limit"));
        }
    }

    @Test public void stripsOptionalUtf8Bom() throws Exception {
        byte[] source = new byte[]{(byte) 0xef, (byte) 0xbb, (byte) 0xbf,
                '{', '}'};
        assertEquals("{}", RuleFetch.decodeUtf8(source));
    }

    @Test public void rejectsMalformedUtf8InsteadOfReplacingIt() throws Exception {
        for (byte[] source : new byte[][]{
                {(byte) 0x80},
                {(byte) 0xc3, 0x28},
                {(byte) 0xe2, (byte) 0x82}
        }) {
            try {
                RuleFetch.decodeUtf8(source);
                fail("Expected strict UTF-8 decoding failure");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("UTF-8"));
            }
        }
    }

    @Test public void rejectsNegativeLimits() throws Exception {
        try {
            RuleFetch.readBounded(new ByteArrayInputStream(new byte[0]), -1);
            fail("Expected invalid limit");
        } catch (IllegalArgumentException expected) {
            assertEquals("maximumBytes", expected.getMessage());
        }
    }
}
