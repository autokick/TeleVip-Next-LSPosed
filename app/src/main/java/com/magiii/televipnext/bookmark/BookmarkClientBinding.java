package com.magiii.televipnext.bookmark;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** The host symbols required to attach the bookmark UI to a chat. */
public final class BookmarkClientBinding {
    public final Class<?> chatClass;
    public final Field listField;
    public final Method createViewMethod;
    public final Method jumpMethod;

    public BookmarkClientBinding(Class<?> chatClass, Field listField,
                                 Method createViewMethod, Method jumpMethod) {
        if (chatClass == null || listField == null || createViewMethod == null)
            throw new IllegalArgumentException("chat/list/createView unresolved");
        this.chatClass=chatClass;
        this.listField=listField;
        this.createViewMethod=createViewMethod;
        this.jumpMethod=jumpMethod;
    }
}
