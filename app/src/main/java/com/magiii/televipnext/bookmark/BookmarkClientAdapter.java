package com.magiii.televipnext.bookmark;

/** Host-specific chat discovery and navigation for shared bookmarks. */
public interface BookmarkClientAdapter {
    String packageName();
    /** Discover the host chat class before resolving shared message symbols. */
    Class<?> findChatClass(ClassLoader loader, Class<?> recycler) throws Exception;
    /** Bind the chat list, view factory, and message-navigation method. */
    BookmarkClientBinding bind(Class<?> chatClass, Class<?> recycler) throws Exception;
    long dialogId(Object chat, BookmarkClientBinding binding);
    long topicId(Object chat, BookmarkClientBinding binding);
    long accountId(Object chat, BookmarkClientBinding binding);
    void jumpToMessage(Object chat, BookmarkClientBinding binding, int messageId) throws Exception;
}
