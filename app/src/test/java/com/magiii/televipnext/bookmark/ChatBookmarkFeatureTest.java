package com.magiii.televipnext.bookmark;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ChatBookmarkFeatureTest {
    @Test public void englishAndKoreanLabels() {
        assertEquals("Set bookmark", ChatBookmarkFeature.labelForLanguage("en", "Set bookmark", "책갈피 지정"));
        assertEquals("책갈피 지정", ChatBookmarkFeature.labelForLanguage("ko", "Set bookmark", "책갈피 지정"));
        assertEquals("책갈피 지정", ChatBookmarkFeature.labelForLanguage("ko-KR", "Set bookmark", "책갈피 지정"));
        assertEquals("Set bookmark", ChatBookmarkFeature.labelForLanguage(null, "Set bookmark", "책갈피 지정"));
    }
}
