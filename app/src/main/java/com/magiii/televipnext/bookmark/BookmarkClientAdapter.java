package com.magiii.televipnext.bookmark;

/** Host-client compatibility boundary. Shared bookmark UI, storage, touch and
 * album layout live in ChatBookmarkFeature, never in a client adapter.
 * A new client is activated only after explicit registry registration/testing.
 */
public interface BookmarkClientAdapter {
    String packageName();
    /** Discovery runs before TeleVip's shared message mapper, as in Nekogram v1. */
    Class<?> findChatClass(ClassLoader loader, Class<?> recycler) throws Exception;
    /** Reflect host fields only after shared message mapping is initialized. */
    BookmarkClientBinding bind(Class<?> chatClass, Class<?> recycler) throws Exception;
    long dialogId(Object chat, BookmarkClientBinding binding);
    long topicId(Object chat, BookmarkClientBinding binding);
    long accountId(Object chat, BookmarkClientBinding binding);
    void jumpToMessage(Object chat, BookmarkClientBinding binding, int messageId) throws Exception;
}
