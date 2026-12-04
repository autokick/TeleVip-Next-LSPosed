package com.magiii.televipnext.bookmark;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

public class ChatBookmarkFeatureTest {
    @Test public void bookmarkSupportedClientsAreExplicit() {
        assertTrue(ChatBookmarkFeature.supportsPackage("tw.nekomimi.nekogram"));
        assertFalse(ChatBookmarkFeature.supportsPackage("org.forkgram.messenger"));
        assertFalse(ChatBookmarkFeature.supportsPackage("org.telegram.messenger"));
        assertFalse(ChatBookmarkFeature.supportsPackage(null));
    }
    @Test public void numericIdHandlesRealBundleNumberTypes() {
        assertEquals(123L, NekogramBookmarkAdapter.numericId(Integer.valueOf(123)));
        assertEquals(2147483648L, NekogramBookmarkAdapter.numericId(Long.valueOf(2147483648L)));
        assertEquals(-123L, NekogramBookmarkAdapter.numericId(Integer.valueOf(-123)));
        assertEquals(0L, NekogramBookmarkAdapter.numericId(null));
        assertEquals(0L, NekogramBookmarkAdapter.numericId("123"));
        assertEquals(0L, NekogramBookmarkAdapter.numericId(Double.valueOf(123.5)));
    }
    private static class ObfuscatedFragment {
        @SuppressWarnings("unused") private android.os.Bundle payload;
    }
    private static class ObfuscatedChat extends ObfuscatedFragment {}
    @Test public void inheritedBundleCanBeFoundWithoutPublicGetter() {
        java.lang.reflect.Field found = NekogramBookmarkAdapter.findArgumentsField(ObfuscatedChat.class);
        assertTrue(found != null);
        assertEquals("payload", found.getName());
        assertEquals(android.os.Bundle.class, found.getType());
    }
        @Test public void switchDefaultIsDisabled() {
        // The feature requires explicit opt-in.
        assertFalse(com.magiii.televipnext.Configs.ConfigPreferences.getBoolean(
                com.magiii.televipnext.language.Keys.ChatBookmarks));
    }
    static class RawMessage { @SuppressWarnings("unused") int serialNumber; }
    static class Wrapper { @SuppressWarnings("unused") RawMessage rawOwner; }
    static class Cell {
        @SuppressWarnings("unused") private Wrapper messageGetter(){ return null; }
        @SuppressWarnings("unused") private int other(){ return 0; }
    }
    @Test public void mappedNekogramGetterMustMatchReturnType() {
        java.lang.reflect.Method getter=ChatBookmarkFeature.findNoArgObjectMethod(Cell.class,"messageGetter",Wrapper.class);
        assertTrue(getter!=null);
        assertEquals("messageGetter", getter.getName());
        assertTrue(ChatBookmarkFeature.findNoArgObjectMethod(Cell.class,"other",Wrapper.class)==null);
        assertTrue(ChatBookmarkFeature.findNoArgObjectMethod(Cell.class,"messageGetter",RawMessage.class)==null);
    }
    @Test public void obfuscatedRawMessageCanBeIdentifiedByType() throws Exception {
        java.lang.reflect.Field owner=Wrapper.class.getDeclaredField("rawOwner");
        assertTrue(ChatBookmarkFeature.isExpectedRawMessageField(owner,RawMessage.class));
        java.lang.reflect.Field id=RawMessage.class.getDeclaredField("serialNumber");
        assertEquals(int.class,id.getType());
    }
        private abstract static class FakeChatListBase extends android.view.ViewGroup {
        protected FakeChatListBase(){ super((android.content.Context)null); }
        @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){ return false; }
    }
    private abstract static class FakeObfuscatedChatList extends FakeChatListBase {}
    @Test public void findsAndroidDispatchMethodOnInheritedListClass() {
        java.lang.reflect.Method m=ChatBookmarkFeature.findTouchDispatchMethod(FakeObfuscatedChatList.class);
        assertTrue(m!=null);
        assertEquals(FakeChatListBase.class,m.getDeclaringClass());
        assertEquals(boolean.class,m.getReturnType());
        assertEquals(android.view.MotionEvent.class,m.getParameterTypes()[0]);
    }
    @Test public void neverHooksFrameworkWideTouchDispatcher() {
        assertTrue(ChatBookmarkFeature.findTouchDispatchMethod(android.view.ViewGroup.class)==null);
        assertTrue(ChatBookmarkFeature.findTouchDispatchMethod(String.class)==null);
    }
        @Test public void groupedAlbumRequiresMultipleVisibleTiles() {
        assertFalse(ChatBookmarkFeature.shouldRenderGroupRow(0));
        assertFalse(ChatBookmarkFeature.shouldRenderGroupRow(1));
        assertTrue(ChatBookmarkFeature.shouldRenderGroupRow(2));
        assertTrue(ChatBookmarkFeature.shouldRenderGroupRow(3));
    }
        @Test public void groupedAlbumUsesOneStableCheckpointAcrossSiblingTiles() {
        // Every tile in one album resolves to the saved checkpoint.
        assertEquals(120, ChatBookmarkFeature.stableAnchorId(120,117,true));
        assertEquals(120, ChatBookmarkFeature.stableAnchorId(120,119,true));
        assertEquals(120, ChatBookmarkFeature.stableAnchorId(120,120,true));
        assertEquals(119, ChatBookmarkFeature.stableAnchorId(120,119,false));
        assertEquals(0, ChatBookmarkFeature.stableAnchorId(120,0,true));
    }
    @Test public void albumPinRemainsValidAcrossViewportThresholds() {
        // No y-coordinate or visible-cell count is part of the semantic pin.
        assertTrue(ChatBookmarkFeature.shouldKeepPinnedAlbumRow(120,120,1234L,1234L,
                1080,1080,2));
        assertTrue(ChatBookmarkFeature.shouldKeepPinnedAlbumRow(120,120,1234L,1234L,
                1080,1080,2));
        assertFalse(ChatBookmarkFeature.shouldKeepPinnedAlbumRow(120,120,1234L,1234L,
                1080,1080,0));
        assertFalse(ChatBookmarkFeature.shouldKeepPinnedAlbumRow(120,120,1234L,4321L,
                1080,1080,2));
        assertFalse(ChatBookmarkFeature.shouldKeepPinnedAlbumRow(120,120,1234L,1234L,
                1080,1920,2));
        assertFalse(ChatBookmarkFeature.shouldKeepPinnedAlbumRow(120,119,1234L,1234L,
                1080,1080,2));
    }
    @Test public void partialAlbumDoesNotShowPrematureDivider() {
        assertFalse(ChatBookmarkFeature.allPinnedRowCellsAttached(0,2));
        assertFalse(ChatBookmarkFeature.allPinnedRowCellsAttached(1,2));
        assertTrue(ChatBookmarkFeature.allPinnedRowCellsAttached(2,2));
        assertFalse(ChatBookmarkFeature.allPinnedRowCellsAttached(2,0));
    }
    @Test public void crossingAlbumViewportEdgeNeverSchedulesAnotherLayout() {
        assertTrue(ChatBookmarkFeature.needsInsetRelayout(true,true,true));
        for(int i=0;i<100;i++) {
            // Alternating fully/partially visible rows are drawing changes,
            // never another RecyclerView measurement/layout feedback loop.
            assertFalse(ChatBookmarkFeature.needsInsetRelayout(i%2==0,false,true));
        }
        assertTrue(ChatBookmarkFeature.needsInsetRelayout(true,false,false));
        assertFalse(ChatBookmarkFeature.needsInsetRelayout(false,false,false));
    }
    @Test public void formatsMessageNumbersWithoutEnglishWordOrder() {
        assertEquals("Message #121 selected",ChatBookmarkFeature.formatBookmarkNumber("Message #%d selected",121));
        assertEquals("メッセージ #121 を選択しました",ChatBookmarkFeature.formatBookmarkNumber("メッセージ #%d を選択しました",121));
        assertEquals("메시지 #121 선택됨",ChatBookmarkFeature.formatBookmarkNumber("메시지 #%d 선택됨",121));
    }
        @Test public void englishAndKoreanLabels() {
        assertEquals("Set bookmark", ChatBookmarkFeature.labelForLanguage("en", "Set bookmark", "책갈피 지정"));
        assertEquals("책갈피 지정", ChatBookmarkFeature.labelForLanguage("ko", "Set bookmark", "책갈피 지정"));
        assertEquals("책갈피 지정", ChatBookmarkFeature.labelForLanguage("ko-KR", "Set bookmark", "책갈피 지정"));
        assertEquals("Set bookmark", ChatBookmarkFeature.labelForLanguage(null, "Set bookmark", "책갈피 지정"));
    }
}
