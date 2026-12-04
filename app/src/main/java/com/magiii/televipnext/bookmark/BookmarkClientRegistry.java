package com.magiii.televipnext.bookmark;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Explicit allowlist. Adding another adapter never silently enables untested
 * clients: register it here only after all picker, album and jump tests pass.
 */
public final class BookmarkClientRegistry {
    private static final Map<String, BookmarkClientAdapter> ADAPTERS;
    static {
        Map<String, BookmarkClientAdapter> clients=new LinkedHashMap<>();
        register(clients,new NekogramBookmarkAdapter());
        ADAPTERS=Collections.unmodifiableMap(clients);
    }
    private BookmarkClientRegistry() {}
    private static void register(Map<String, BookmarkClientAdapter> clients,
                                 BookmarkClientAdapter adapter) {
        if(adapter==null || adapter.packageName()==null || adapter.packageName().isEmpty()
                || clients.putIfAbsent(adapter.packageName(),adapter)!=null)
            throw new IllegalArgumentException("Duplicate or invalid bookmark adapter");
    }
    public static BookmarkClientAdapter find(String packageName) {
        return packageName==null ? null : ADAPTERS.get(packageName);
    }
    public static boolean supportsPackage(String packageName) {
        return find(packageName)!=null;
    }
    public static Set<String> registeredPackages() {
        return ADAPTERS.keySet();
    }
}
