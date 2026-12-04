package com.magiii.televipnext.bookmark;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

public class ChatBookmarkFeatureTest {
    @Test public void bookmarkSupportedClientsAreExplicit() {
        assertTrue(ChatBookmarkFeature.supportsPackage("tw.nekomimi.nekogram"));
        assertTrue(ChatBookmarkFeature.supportsPackage("org.forkgram.messenger"));
        assertFalse(ChatBookmarkFeature.supportsPackage("org.telegram.messenger"));
        assertFalse(ChatBookmarkFeature.supportsPackage(null));
    }
    @Test public void switchDefaultIsDisabled() {
        // ConfigPreferences returns false until a setting is explicitly written.
        assertFalse(com.magiii.televipnext.Configs.ConfigPreferences.getBoolean(
                com.magiii.televipnext.language.Keys.ChatBookmarks));
    }
        @Test public void englishAndKoreanLabels() {
        assertEquals("Set bookmark", ChatBookmarkFeature.labelForLanguage("en", "Set bookmark", "책갈피 지정"));
        assertEquals("책갈피 지정", ChatBookmarkFeature.labelForLanguage("ko", "Set bookmark", "책갈피 지정"));
        assertEquals("책갈피 지정", ChatBookmarkFeature.labelForLanguage("ko-KR", "Set bookmark", "책갈피 지정"));
        assertEquals("Set bookmark", ChatBookmarkFeature.labelForLanguage(null, "Set bookmark", "책갈피 지정"));
    }
}
