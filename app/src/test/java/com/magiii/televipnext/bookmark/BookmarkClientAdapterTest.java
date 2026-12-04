package com.magiii.televipnext.bookmark;

import org.junit.Test;
import java.lang.reflect.Method;
import java.util.Collections;
import static org.junit.Assert.*;

/** Coverage for adapter registration and host symbol discovery. */
public class BookmarkClientAdapterTest {
    @Test public void registryOnlyActivatesTheVerifiedNekogramAdapter() {
        assertEquals(Collections.singleton(NekogramBookmarkAdapter.PACKAGE),
                BookmarkClientRegistry.registeredPackages());
        assertTrue(BookmarkClientRegistry.supportsPackage("tw.nekomimi.nekogram"));
        assertFalse(BookmarkClientRegistry.supportsPackage("org.forkgram.messenger"));
        assertFalse(BookmarkClientRegistry.supportsPackage("org.telegram.messenger"));
        assertFalse(BookmarkClientRegistry.supportsPackage(null));
        assertTrue(BookmarkClientRegistry.find("tw.nekomimi.nekogram") instanceof NekogramBookmarkAdapter);
        assertNull(BookmarkClientRegistry.find("xyz.nextalone.nagram"));
    }

    public static class ClassicJump {
        public int id=-1;
        @SuppressWarnings("unused") public void move(int msg,int second,int third,int fourth,boolean fifth,boolean sixth) {
            id=msg;
        }
    }
    public static class ForkSignatureJump {
        public int id=-1;
        @SuppressWarnings("unused") public void move(int msg,int second,boolean third,int fourth,boolean fifth,int sixth) {
            id=msg;
        }
    }
    public static class BadJump {
        @SuppressWarnings("unused") public void move(int msg,long second,boolean third) {}
    }
    private static BookmarkClientBinding bindingFor(Method jump) throws Exception {
        return new BookmarkClientBinding(ClassicJump.class,
                ClassicJump.class.getDeclaredField("id"),
                ClassicJump.class.getDeclaredMethod("move",int.class,int.class,int.class,int.class,boolean.class,boolean.class),
                jump);
    }
    @Test public void supportsBothJumpSignaturesAndArgumentOrder() throws Exception {
        NekogramBookmarkAdapter adapter=new NekogramBookmarkAdapter();
        ClassicJump classic=new ClassicJump();
        Method classicMethod=NekogramBookmarkAdapter.findJumpMethod(ClassicJump.class);
        assertNotNull(classicMethod);
        adapter.jumpToMessage(classic,bindingFor(classicMethod),101);
        assertEquals(101,classic.id);
        ForkSignatureJump fork=new ForkSignatureJump();
        Method forkMethod=NekogramBookmarkAdapter.findJumpMethod(ForkSignatureJump.class);
        assertNotNull(forkMethod);
        adapter.jumpToMessage(fork,bindingFor(forkMethod),102);
        assertEquals(102,fork.id);
        assertFalse(NekogramBookmarkAdapter.isJumpSignatureSupported(
                BadJump.class.getDeclaredMethod("move",int.class,long.class,boolean.class)));
        assertTrue(NekogramBookmarkAdapter.isJumpSignatureSupported(classicMethod));
        assertTrue(NekogramBookmarkAdapter.isJumpSignatureSupported(forkMethod));
    }
    static class ChatWithLists {
        @SuppressWarnings("unused") OwnedList messages;
        @SuppressWarnings("unused") OtherList suggestions;
    }
    static class OwnedList {
        @SuppressWarnings("unused") ChatWithLists chat;
    }
    static class OtherList {
        @SuppressWarnings("unused") Object unrelated;
    }
    @Test public void recognizesChatOwnedListByFieldType() {
        assertTrue(NekogramBookmarkAdapter.isChatOwnedListType(OwnedList.class,ChatWithLists.class));
        assertFalse(NekogramBookmarkAdapter.isChatOwnedListType(OtherList.class,ChatWithLists.class));
    }
    static class ViewFactory {
        @SuppressWarnings("unused") android.view.View x(android.content.Context c){return null;}
    }
    static class AmbiguousFactories {
        @SuppressWarnings("unused") android.view.View x(android.content.Context c){return null;}
        @SuppressWarnings("unused") android.view.View y(android.content.Context c){return null;}
    }
    @Test public void requiresUniqueContextToViewMethod() {
        assertNotNull(NekogramBookmarkAdapter.findCreateViewMethod(ViewFactory.class));
        assertNull(NekogramBookmarkAdapter.findCreateViewMethod(AmbiguousFactories.class));
    }
    static class MappedAccount {
        @SuppressWarnings("unused") static int q=2;
        @SuppressWarnings("unused") int x=3;
        @SuppressWarnings("unused") static long y=4;
    }
    @Test public void selectedAccountMustBeStaticIntFromMapping() throws Exception {
        assertEquals("q",NekogramBookmarkAdapter.findSelectedAccountField(MappedAccount.class,"q").getName());
        assertNull(NekogramBookmarkAdapter.findSelectedAccountField(MappedAccount.class,"x"));
        assertNull(NekogramBookmarkAdapter.findSelectedAccountField(MappedAccount.class,"y"));
        assertNull(NekogramBookmarkAdapter.findSelectedAccountField(MappedAccount.class,"missing"));
    }
    @Test public void bindingRejectsMissingRequiredChatListOrCreateMethod() throws Exception {
        Method m=NekogramBookmarkAdapter.findJumpMethod(ClassicJump.class);
        try {
            new BookmarkClientBinding(ClassicJump.class,null,m,m);
            fail("missing list field must fail closed");
        }catch(IllegalArgumentException expected){}
        try {
            new BookmarkClientBinding(ClassicJump.class,ClassicJump.class.getDeclaredField("id"),null,m);
            fail("missing view constructor must fail closed");
        }catch(IllegalArgumentException expected){}
    }
}
