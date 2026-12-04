package com.magiii.televipnext.bookmark;

import org.junit.Test;
import java.lang.reflect.Method;
import java.util.Collections;
import static org.junit.Assert.*;

/** Contract tests: existing Nekogram gates and jump calling conventions remain
 * unchanged, and adding an adapter cannot silently enable an unverified fork.
 */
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
                null,null,null,jump);
    }
    @Test public void preservesBothLegacyJumpSignaturesAndArgumentOrder() throws Exception {
        NekogramBookmarkAdapter adapter=new NekogramBookmarkAdapter();
        ClassicJump classic=new ClassicJump();
        Method classicMethod=NekogramBookmarkAdapter.findJumpMethod(ClassicJump.class);
        assertNotNull(classicMethod);
        adapter.jumpToMessage(classic,bindingFor(classicMethod),881);
        assertEquals(881,classic.id);
        ForkSignatureJump fork=new ForkSignatureJump();
        Method forkMethod=NekogramBookmarkAdapter.findJumpMethod(ForkSignatureJump.class);
        assertNotNull(forkMethod);
        adapter.jumpToMessage(fork,bindingFor(forkMethod),882);
        assertEquals(882,fork.id);
        assertFalse(NekogramBookmarkAdapter.isJumpSignatureSupported(
                BadJump.class.getDeclaredMethod("move",int.class,long.class,boolean.class)));
        assertTrue(NekogramBookmarkAdapter.isJumpSignatureSupported(classicMethod));
        assertTrue(NekogramBookmarkAdapter.isJumpSignatureSupported(forkMethod));
    }
    @Test public void bindingRejectsMissingRequiredChatListOrCreateMethod() throws Exception {
        Method m=NekogramBookmarkAdapter.findJumpMethod(ClassicJump.class);
        try {
            new BookmarkClientBinding(ClassicJump.class,null,m,null,null,null,m);
            fail("missing list field must fail closed");
        }catch(IllegalArgumentException expected){}
        try {
            new BookmarkClientBinding(ClassicJump.class,ClassicJump.class.getDeclaredField("id"),null,
                    null,null,null,m);
            fail("missing view constructor must fail closed");
        }catch(IllegalArgumentException expected){}
    }
}
