package com.magiii.televipnext.bookmark;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Immutable, resolved host symbols. No R8 aliases or client logic are stored
 * in shared ChatBookmarkFeature code. Optional metadata can be absent.
 */
public final class BookmarkClientBinding {
    public final Class<?> chatClass;
    public final Field listField;
    public final Method createViewMethod;
    public final Field dialogField;
    public final Field topicField;
    public final Field accountField;
    public final Method jumpMethod;

    public BookmarkClientBinding(Class<?> chatClass, Field listField, Method createViewMethod,
                                 Field dialogField, Field topicField, Field accountField,
                                 Method jumpMethod) {
        if (chatClass == null || listField == null || createViewMethod == null)
            throw new IllegalArgumentException("chat/list/createView unresolved");
        this.chatClass=chatClass;
        this.listField=listField;
        this.createViewMethod=createViewMethod;
        this.dialogField=dialogField;
        this.topicField=topicField;
        this.accountField=accountField;
        this.jumpMethod=jumpMethod;
    }
}
