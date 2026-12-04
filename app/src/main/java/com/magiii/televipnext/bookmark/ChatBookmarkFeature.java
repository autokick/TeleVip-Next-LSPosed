package com.magiii.televipnext.bookmark;

import android.app.Activity;
import android.app.Application;
import android.app.AlertDialog;
import android.os.Bundle;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.magiii.televipnext.Class.ClassLoad;
import com.magiii.televipnext.Class.ClassNames;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.Configs.ConfigPreferences;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.language.Translator;
import java.util.Locale;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Enumeration;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.WeakHashMap;

/** Local-only Nekogram chat reading checkpoints. */
public final class ChatBookmarkFeature {
    private static final String TAG = "TeleVipBookmark";

    /** The framework module log is authoritative for injected API 102 code.
     *  Android's normal app logcat can omit module messages on some hosts.
     *  Never log chat IDs, message text or user account IDs here.
     */
    private static void trace(int priority, String message) {
        XposedCompat.log(priority, TAG, message);
    }
    private static void traceFailure(String message, Throwable error) {
        XposedCompat.log(Log.ERROR, TAG, message, error);
    }
    private static final String NEKOGRAM = "tw.nekomimi.nekogram";
    private static final Map<Object, Screen> SCREENS = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile Screen current;
    private static volatile boolean initialized;
    private static volatile boolean offsetReported, drawnReported;
    private static final Map<View, InsetRecord> INSETS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final class InsetRecord {
        Rect rect;
        int messageId;
        int nativeBottom;
        boolean injected;
        InsetRecord(Rect rect,int id,int nativeBottom) {
            this.rect=rect; this.messageId=id; this.nativeBottom=nativeBottom;
        }
    }
    private static Field decorDirty;
    private static Field cachedDecorInsets;
    private static final int POSITION_BOTTOM = 8;
    private static Set<View> emptyViews(){
        return Collections.newSetFromMap(new IdentityHashMap<View,Boolean>());
    }
    private static final class Boundary {
        final Set<View> row=emptyViews();
        View drawAt;
        int messageId;
        int memberCount;
        boolean grouped;
    }
    private static Class<?> cellA, cellB, messageClass;
    private static final Map<Class<?>,Method> CELL_GETTERS=Collections.synchronizedMap(new HashMap<>());
    private static final Set<Class<?>> NO_CELL_GETTER=Collections.synchronizedSet(new java.util.HashSet<>());
    /** Hook runtime ViewGroup dispatch implementations once per declaring method.
     *  No obfuscated RecyclerView class names, fixed adapter aliases, or replaced listeners.
     */
    private static final Set<Method> TOUCH_DISPATCH_HOOKS=Collections.synchronizedSet(new java.util.HashSet<>());
    private static Class<?> rawWrapperType;
    private static Field rawMessageField, rawIdField, rawRealIdField, rawGroupedField;
    private static volatile boolean mappingReady, mappingWarned, discoveryFailed;
    private static volatile boolean albumMetadataWarned;
    private static Method getterA, getterB, getId, getGroupId, getGroupPosition, jump;
    private static Field listField, dialogField, topicField, accountField, albumField, positionFlagsField, messagesField;
    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int GAP_DP = 39;

    private static final class Screen {
        final Object chat;
        final Activity activity;
        final ViewGroup list;
        final FrameLayout host;
        final Context context;
        final SharedPreferences prefs;
        final String key;
        TextView status;
        LinearLayout toolbar;
        FrameLayout chooser;
        boolean forwardingTouchCancel;
        float pickStartX,pickStartY;
        long pickStartTime,lastPickUpTime;
        boolean pickDragged;
        int mark;
        int visibleAnchor;
        long markedGroup;
        boolean groupResolved;
        final Set<View> bottomRow=emptyViews();
        // Album bottom-row identity must survive decoration-triggered relayouts.
        // Bind both View and message ID so recycled cells cannot inherit a marker.
        // Persist the stable album bottom row by message ID, not by an attached
        // View's current coordinates; RecyclerView recycles views at viewport edges.
        final Set<Integer> pinnedBottomMessageIds=new java.util.HashSet<>();
        int pinnedMark, pinnedWidth;
        long pinnedGroup;
        boolean pinnedRowLogged;
        View drawAt;
        long lastRefresh;
        boolean pendingRelayout;
        Screen(Object chat, Activity activity, ViewGroup list, FrameLayout host, String key) {
            this.chat=chat; this.activity=activity; this.list=list; this.host=host;
            this.context=host.getContext(); this.key=key;
            this.prefs=context.getSharedPreferences("nekobookmark_local_v2",Context.MODE_PRIVATE);
            this.mark=prefs.getInt(key,0);
            this.markedGroup=prefs.getLong(key+".group",0);
            this.groupResolved=this.markedGroup!=0;
        }
    }
    static boolean supportsPackage(String packageName) {
        return NEKOGRAM.equals(packageName);
    }

    private static boolean isEnabled() {
        return ConfigPreferences.getBoolean(Keys.ChatBookmarks);
    }

    /** Invoked by TeleVip Next's existing message-setting switch.
     *  OFF suppresses live UI immediately; full hook removal occurs at app restart.
     */
    public static void onSettingChanged() {
        boolean enabled = isEnabled();
        // Hook registration is handled at package-ready, matching the working standalone
        // module. Retain retry for a registration failure during initial package loading.
        if (enabled && !initialized) install(Utils.pkgName, Utils.classLoader);
        List<Screen> screens;
        synchronized (SCREENS) { screens = new ArrayList<>(SCREENS.values()); }
        for (Screen screen : screens) {
            if (screen == null) continue;
            try {
                if (!enabled && screen.chooser != null) endChoosing(screen);
                if (screen.toolbar != null) screen.toolbar.setVisibility(enabled ? View.VISIBLE : View.GONE);
                if (screen.list.isAttachedToWindow()) {
                    invalidateCachedInsets(screen);
                    screen.list.invalidate();
                }
            } catch (Throwable t) { Log.w(TAG, "SETTINGS_UI_SYNC_FAILED", t); }
        }
        trace(Log.INFO, "BOOKMARK_ENABLED=" + enabled + " initialized=" + initialized
                + " preferencesReady=" + ConfigPreferences.isInitialized());
    }

    /** Register Nekogram's structural chat hooks at package-ready, matching the
     *  working standalone LSPosed module. Preference checks are enforced in callbacks
     *  after TeleVip Next has initialized its per-target SharedPreferences.
     *  Keeping the hook registration separate from the settings initialization avoids
     *  registering inside LaunchActivity.onCreate (too late/recursive on some builds).
     */
    public static void install(String packageName, ClassLoader cl) {
        if(!supportsPackage(packageName) || cl==null)return;
        if(initialized)return;
        if(XposedCompat.getBackend()==null){
            trace(Log.ERROR, "REGISTER_DEFERRED backend unavailable; can retry after settings initialization");
            return;
        }
        trace(Log.INFO,"REGISTER_START stage=package-ready enabled="+isEnabled()
                +" backend=ready preferencesReady="+ConfigPreferences.isInitialized());
        try {
            Class<?> recycler=Class.forName("androidx.recyclerview.widget.RecyclerView",false,cl);
            Class<?> chat=findChatClass(cl,recycler);
            if(chat==null)throw new ClassNotFoundException("Chat fragment not found by stable view methods");
            // No obfuscated class name is allowed to block screen attachment.
            boolean mapped=resolveMessageMapping(cl);
            listField=findChatListField(chat,recycler);
            dialogField=findLongField(chat,"G6","e7");
            topicField=findLongField(chat,"P4","l5");
            accountField=findAccountField(chat);
            jump=findJumpMethod(chat);
            Method create=findCreateViewMethod(chat);
            if(listField==null || create==null)throw new IllegalStateException("chat list/createView unresolved");
            XposedCompat.hookMethod(create, new BaseMethodHook() {
                @Override protected void afterMethod(MethodHookParam param) {
                    if(param.hasThrowable())return;
                    try{attach(param.thisObject,param.getResult());}
                    catch(Throwable t){traceFailure("ATTACH_FAILED",t);}
                }
            });
            trace(Log.INFO,"SCREEN_HOOK="+create.getName()+" list="+listField.getName()+
                " dialog="+(dialogField==null?"?":dialogField.getName())+
                " topic="+(topicField==null?"?":topicField.getName())+
                " mapped="+mapped);
            // The RecyclerView cache getter is obfuscated separately on each update.
            // Discover by Java method signature rather than Z/b0 or its params class.
            Method measureDecor=findDecorMethod(recycler);
            if(measureDecor!=null){
                XposedCompat.hookMethod(measureDecor, new BaseMethodHook() {
                    @Override protected void beforeMethod(MethodHookParam param) {
                        Screen sc=current;
                        if(sc==null || param.thisObject!=sc.list || param.args.length<1 || !(param.args[0] instanceof View))return;
                        View v=(View)param.args[0];
                        Object lp=v.getLayoutParams();
                        boolean haveFields=prepareDecorFields(lp);
                        boolean dirtyBefore=false;
                        try{if(haveFields)dirtyBefore=decorDirty.getBoolean(lp);}
                        catch(Throwable ignored){}
                        param.setObjectExtra("bookmarkScreen",sc);
                        param.setObjectExtra("bookmarkDecorFields",haveFields);
                        param.setObjectExtra("bookmarkDirtyBefore",dirtyBefore);
                    }
                    @Override protected void afterMethod(MethodHookParam param) {
                        if(param.hasThrowable() || !(param.getResult() instanceof Rect))return;
                        Screen sc=(Screen)param.getObjectExtra("bookmarkScreen");
                        if(sc==null)return;
                        try {
                            View v=(View)param.args[0];
                            boolean haveFields=Boolean.TRUE.equals(param.getObjectExtra("bookmarkDecorFields"));
                            boolean dirtyBefore=Boolean.TRUE.equals(param.getObjectExtra("bookmarkDirtyBefore"));
                            boolean dirtyAfter=false;
                            try{if(haveFields)dirtyAfter=decorDirty.getBoolean(v.getLayoutParams());}
                            catch(Throwable ignored){}
                            applyNativeDecoration(sc,v,(Rect)param.getResult(),haveFields && dirtyBefore && !dirtyAfter);
                        }catch(Throwable t){Log.e(TAG,"DECOR_FAILED",t);}
                    }
                });
                Log.i(TAG,"DECOR_HOOK="+measureDecor.getName());
            }else Log.w(TAG,"DECOR_HOOK_UNAVAILABLE; bookmark buttons still active");
            Method draw=recycler.getDeclaredMethod("draw",Canvas.class);
            draw.setAccessible(true);
            XposedCompat.hookMethod(draw, new BaseMethodHook() {
                @Override protected void afterMethod(MethodHookParam param) {
                    if(param.hasThrowable())return;
                    try {
                        Screen sc=current;
                        if(sc!=null && param.thisObject==sc.list && sc.mark>0 && sc.visibleAnchor>0
                                && param.args.length>0 && param.args[0] instanceof Canvas)
                            drawInMargin((Canvas)param.args[0],sc);
                    }catch(Throwable t){Log.e(TAG,"DRAW_FAILED",t);}
                }
            });
            initialized=true;
            trace(Log.INFO,"READY host=TeleVipNext hooks="+(measureDecor==null?2:3));
        }catch(Throwable t){traceFailure("INIT_FAILED",t);}
    }
    private static Field fieldIf(Class<?> c,String name,Class<?> type){
        try{Field f=c.getDeclaredField(name);if(f.getType()!=type)return null;f.setAccessible(true);return f;}
        catch(Throwable ignored){return null;}
    }
    private static Field findLongField(Class<?> c,String... names){
        for(String n:names){Field f=fieldIf(c,n,long.class);if(f!=null)return f;}
        Log.w(TAG,"LONG_FIELD_UNRESOLVED "+java.util.Arrays.toString(names));return null;
    }
    private static Field findAccountField(Class<?> c){
        for(Class<?> x=c;x!=null;x=x.getSuperclass()){
            Field f=fieldIf(x,"currentAccount",int.class);
            if(f!=null)return f;
            f=fieldIf(x,"n",int.class);
            if(f!=null)return f;
        }
        return null;
    }
    private static Field findChatListField(Class<?> chat,Class<?> recycler){
        Field candidate=null;
        for(Field f:chat.getDeclaredFields()){
            if(!recycler.isAssignableFrom(f.getType()))continue;
            f.setAccessible(true);
            if("r1".equals(f.getName()) || "h1".equals(f.getName()))return f;
            if(candidate==null)candidate=f;
        }
        return candidate;
    }
    private static Method findCreateViewMethod(Class<?> chat){
        Method fallback=null;
        for(Method m:chat.getDeclaredMethods()){
            Class<?>[] args=m.getParameterTypes();
            if(args.length==1 && args[0]==Context.class && View.class.isAssignableFrom(m.getReturnType())){
                m.setAccessible(true);
                if("createView".equals(m.getName()))return m;
                if("t0".equals(m.getName()) || "v0".equals(m.getName()))fallback=m;
                else if(fallback==null)fallback=m;
            }
        }
        return fallback;
    }
    private static Method findJumpMethod(Class<?> chat){
        for(Method m:chat.getDeclaredMethods()){
            if(m.getReturnType()!=void.class)continue;
            Class<?>[] a=m.getParameterTypes();
            if(a.length!=6 || a[0]!=int.class || a[1]!=int.class)continue;
            // Support both known Nekogram scroll-to-message signatures.
            boolean classic=a[2]==int.class && a[3]==int.class && a[4]==boolean.class && a[5]==boolean.class;
            boolean fork=a[2]==boolean.class && a[3]==int.class && a[4]==boolean.class && a[5]==int.class;
            if(classic || fork){m.setAccessible(true);return m;}
        }
        Log.w(TAG,"JUMP_METHOD_UNRESOLVED");return null;
    }
    private static boolean isRealChatClass(Class<?> c,Class<?> recycler){
        // A profile fragment also contains RecyclerView + createView. Those two
        // properties alone are NOT enough to identify a ChatActivity.
        if(c==null || findCreateViewMethod(c)==null || findChatListField(c,recycler)==null)return false;
        int longFields=0,lists=0,fullFields=0;
        for(Field f:c.getDeclaredFields()){
            if(f.getType()==long.class)longFields++;
            if(List.class.isAssignableFrom(f.getType()))lists++;
            fullFields++;
        }
        return fullFields>=140 && longFields>=3 && lists>=3;
    }
    private static Class<?> findChatClass(ClassLoader cl,Class<?> recycler){
        // First validate known aliases, then search with a STRICT structural signature.
        for(String name:new String[]{"org.telegram.ui.ChatActivity"}){
            try{
                Class<?> c=Class.forName(name,false,cl);
                if(isRealChatClass(c,recycler)){
                    Log.i(TAG,"CHAT_CLASS="+c.getName()+" via=verified-known fields="+c.getDeclaredFields().length);
                    return c;
                }
            }catch(Throwable ignored){}
        }
        return discoverChatClassFromDex(cl,recycler);
    }
    private static Class<?> discoverChatClassFromDex(ClassLoader cl,Class<?> recycler){
        long began=SystemClock.uptimeMillis();int seen=0,tested=0;
        try{
            Class<?> baseDex=Class.forName("dalvik.system.BaseDexClassLoader");
            Field pathField=baseDex.getDeclaredField("pathList");pathField.setAccessible(true);
            Object pathList=pathField.get(cl);
            Field elementsField=pathList.getClass().getDeclaredField("dexElements");elementsField.setAccessible(true);
            Object[] elements=(Object[])elementsField.get(pathList);
            Set<String> visited=new java.util.HashSet<>();
            for(Object element:elements){
                Field dexField=element.getClass().getDeclaredField("dexFile");dexField.setAccessible(true);
                Object df=dexField.get(element);if(df==null)continue;
                Method entries=df.getClass().getDeclaredMethod("entries");entries.setAccessible(true);
                Enumeration<?> names=(Enumeration<?>)entries.invoke(df);
                while(names.hasMoreElements()){
                    String name=String.valueOf(names.nextElement());seen++;
                    if(!name.startsWith("org.telegram.ui.") || name.indexOf('$')>=0 || !visited.add(name))continue;
                    try{
                        Class<?> c=Class.forName(name,false,cl);
                        if(c.getDeclaredFields().length<140)continue;
                        tested++;
                        if(!isRealChatClass(c,recycler))continue;
                        Log.i(TAG,"CHAT_CLASS="+name+" via=verified-dex scanned="+seen+" candidates="+tested+
                            " ms="+(SystemClock.uptimeMillis()-began));
                        return c;
                    }catch(Throwable ignored){}
                }
            }
        }catch(Throwable t){Log.w(TAG,"CHAT_DEX_DISCOVERY_UNAVAILABLE "+t.getClass().getSimpleName());}
        Log.w(TAG,"CHAT_DEX_DISCOVERY_NO_MATCH scanned="+seen+" candidates="+tested+
            " ms="+(SystemClock.uptimeMillis()-began));
        return null;
    }
    private static Method findDecorMethod(Class<?> recycler){
        for(Method m:recycler.getDeclaredMethods()){
            Class<?>[] a=m.getParameterTypes();
            if(m.getReturnType()==Rect.class && a.length==1 && a[0]==View.class){
                m.setAccessible(true);return m;
            }
        }
        return null;
    }
    private static synchronized boolean prepareDecorFields(Object lp){
        if(lp==null)return false;
        if(decorDirty!=null && cachedDecorInsets!=null &&
           decorDirty.getDeclaringClass().isInstance(lp) && cachedDecorInsets.getDeclaringClass().isInstance(lp))return true;
        decorDirty=null;cachedDecorInsets=null;
        for(Class<?> c=lp.getClass();c!=null && c!=ViewGroup.MarginLayoutParams.class;c=c.getSuperclass()){
            for(Field f:c.getDeclaredFields()){
                if(java.lang.reflect.Modifier.isStatic(f.getModifiers()))continue;
                try{f.setAccessible(true);}catch(Throwable ignored){continue;}
                if(f.getType()==Rect.class && cachedDecorInsets==null)cachedDecorInsets=f;
                if(f.getType()==boolean.class && decorDirty==null)decorDirty=f;
                if(f.getType()==boolean.class && "c".equals(f.getName()))decorDirty=f;
            }
            if(cachedDecorInsets!=null && decorDirty!=null)break;
        }
        if(cachedDecorInsets==null || decorDirty==null){
            Log.w(TAG,"DECOR_LAYOUT_FIELDS_UNAVAILABLE "+lp.getClass().getName());return false;
        }
        Log.i(TAG,"DECOR_PARAMS="+lp.getClass().getName()+" rect="+cachedDecorInsets.getName()+
            " dirty="+decorDirty.getName());
        return true;
    }
    /** Resolve a zero-arg object-returning method, validating the return type.
     *  The method name can be R8-renamed; the signature remains reliable.
     */
    static Method findNoArgObjectMethod(Class<?> type, String name, Class<?> expectedReturn){
        if(type==null || name==null || name.isEmpty())return null;
        for(Class<?> c=type;c!=null;c=c.getSuperclass()){
            try{
                Method m=c.getDeclaredMethod(name);
                if(m.getParameterTypes().length!=0 || m.getReturnType().isPrimitive())continue;
                if(expectedReturn!=null && !expectedReturn.isAssignableFrom(m.getReturnType()))continue;
                m.setAccessible(true);
                return m;
            }catch(Throwable ignored){}
        }
        return null;
    }
    private static Method findStableCellGetter(Class<?> type){
        Method known=CELL_GETTERS.get(type);
        if(known!=null)return known;
        // Keep the standalone module's stable-method fast path.
        Method m=findNoArgObjectMethod(type,"getMessageObject",null);
        if(m!=null){CELL_GETTERS.put(type,m);return m;}
        // TeleVip Next has already resolved the current client's obfuscated DEX
        // symbols by the time the chat opens. Reuse the existing mapping, not
        // obsolete fixed aliases from older Nekogram versions.
        try{
            ClassLoader cl=Utils.classLoader;
            if(cl!=null){
                Class<?> mappedCell=ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL,cl,false);
                Class<?> mappedMessage=ClassLoad.getClass(ClassNames.MESSAGE_OBJECT,cl,false);
                String mappedMethod=Obfuscate.getMethodName("ChatMessageCell","getMessageObject");
                if(mappedCell!=null && mappedMessage!=null && mappedCell.isAssignableFrom(type)){
                    m=findNoArgObjectMethod(type,mappedMethod,mappedMessage);
                    if(m!=null){
                        CELL_GETTERS.put(type,m);
                        trace(Log.INFO,"CELL_GETTER_RESOLVED source=TeleVipMapping validated=true");
                        return m;
                    }
                }
            }
        }catch(Throwable t){trace(Log.WARN,"CELL_GETTER_MAPPING_FAILED " + t.getClass().getSimpleName());}
        // Do not permanently negative-cache here: mapping may become available
        // only after TeleVip startup and a later RecyclerView pre-draw.
        return null;
    }
    private static Field findTypedField(Class<?> c,String name,Class<?> expected){
        for(Class<?> t=c;t!=null;t=t.getSuperclass()){
            Field f=fieldIf(t,name,expected);if(f!=null)return f;
        }
        return null;
    }
    /** Resolve the MessageObject -> TL Message -> ID chain through TeleVip's
     *  version-specific class and field mapping. Grouping is optional: it must
     *  not prevent a valid message ID from being selectable.
     */
    static boolean isExpectedRawMessageField(Field field, Class<?> mappedRaw){
        if(field==null)return false;
        Class<?> t=field.getType();
        return mappedRaw!=null ? mappedRaw.isAssignableFrom(t)
                : "org.telegram.tgnet.TLRPC$Message".equals(t.getName());
    }
    private static synchronized boolean prepareRawMessage(Object wrapper){
        if(wrapper==null)return false;
        if(rawMessageField!=null && rawWrapperType!=null && rawWrapperType.isInstance(wrapper)) {
            // Shared auto-mapping is loaded after the package hook. If the first
            // visible cell arrived before the new grouped_id mapping, rebind it.
            if(rawGroupedField==null) {
                String groupName=Obfuscate.getFieldName("TLRPC$Message","grouped_id");
                Field candidate=findTypedField(rawMessageField.getType(),groupName,long.class);
                if(candidate!=null) {
                    rawGroupedField=candidate;
                    trace(Log.INFO,"RAW_GROUP_FIELD_RESOLVED source=TeleVipMapping late=true");
                }
            }
            return true;
        }
        rawWrapperType=null;rawMessageField=null;rawIdField=null;rawRealIdField=null;rawGroupedField=null;
        Class<?> rawType=null;
        try { if(Utils.classLoader!=null) rawType=ClassLoad.getClass(ClassNames.MESSAGE,Utils.classLoader,false); }
        catch(Throwable ignored){}
        String ownerName=Obfuscate.getFieldName("MessageObject","messageOwner");
        String idName=Obfuscate.getFieldName("TLRPC$Message","id");
        String groupedName=Obfuscate.getFieldName("TLRPC$Message","grouped_id");
        String realIdName=Obfuscate.getFieldName("TLRPC$Message","realId");
        for(Class<?> c=wrapper.getClass();c!=null;c=c.getSuperclass()){
            for(Field f:c.getDeclaredFields()){
                if(java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !isExpectedRawMessageField(f,rawType))continue;
                // Reject ambiguous same-type fields unless their name agrees with
                // the resolved owner-field mapping.
                if(ownerName!=null && !ownerName.equals(f.getName())
                        && findTypedField(wrapper.getClass(),ownerName,f.getType())!=null)continue;
                try{
                    f.setAccessible(true);
                    Field id=findTypedField(f.getType(),idName,int.class);
                    if(id==null)continue;
                    Field group=findTypedField(f.getType(),groupedName,long.class);
                    rawMessageField=f;rawIdField=id;rawGroupedField=group;
                    rawRealIdField=findTypedField(f.getType(),realIdName,int.class);
                    rawWrapperType=c;
                    trace(Log.INFO,"RAW_MESSAGE_FIELDS source=TeleVipMapping id=true grouped="+(group!=null));
                    return true;
                }catch(Throwable ignored){}
            }
        }
        return false;
    }
    private static int idOf(Object message){
        if(message==null)return 0;
        try{
            if(getId!=null && getId.getDeclaringClass().isInstance(message))
                return ((Number)getId.invoke(message)).intValue();
        }catch(Throwable ignored){}
        try{
            if(!prepareRawMessage(message))return 0;
            Object raw=rawMessageField.get(message);if(raw==null)return 0;
            int real=rawRealIdField==null?0:((Number)rawRealIdField.get(raw)).intValue();
            return real!=0?real:((Number)rawIdField.get(raw)).intValue();
        }catch(Throwable ignored){return 0;}
    }
    private static long rawGroupOf(Object message){
        try{
            if(!prepareRawMessage(message))return 0;
            if(rawGroupedField==null)return 0;
            Object raw=rawMessageField.get(message);
            return raw==null?0:((Number)rawGroupedField.get(raw)).longValue();
        }catch(Throwable ignored){return 0;}
    }
    private static boolean resolveMessageMapping(ClassLoader cl){
        // Fast known mappings; each mapping is validated by type, not version alone.
        String[][] choices={
            {"13.2.2","l42","nh1","zw6","s","uw6","rw6"},
            {"13.1.1","k12","je1","nk6","p","ik6","fk6"},
            {"13.0.3","j12","je1","gk6","o","bk6","yj6"}
        };
        for(String[] a:choices){
            try {
                Class<?> primary=Class.forName(a[1],false,cl);
                Class<?> auxiliary=Class.forName(a[2],false,cl);
                Class<?> wrapper=Class.forName(a[3],false,cl);
                Class<?> album=Class.forName(a[5],false,cl);
                Class<?> position=Class.forName(a[6],false,cl);
                if(!View.class.isAssignableFrom(primary) || !View.class.isAssignableFrom(auxiliary))continue;
                Method first=primary.getDeclaredMethod(a[4]);
                Method second=auxiliary.getDeclaredMethod(a[4]);
                Method id=wrapper.getDeclaredMethod("e1");
                Method grouped=wrapper.getDeclaredMethod("c1");
                Method albumPosition=album.getDeclaredMethod("d",wrapper);
                Field cellAlbum=primary.getDeclaredField("U");
                Field flags=position.getDeclaredField("l");
                if(first.getReturnType()!=wrapper || second.getReturnType()!=wrapper ||
                   id.getReturnType()!=int.class || grouped.getReturnType()!=long.class ||
                   albumPosition.getReturnType()!=position || cellAlbum.getType()!=album ||
                   flags.getType()!=int.class)continue;
                for(java.lang.reflect.AccessibleObject o:new java.lang.reflect.AccessibleObject[]{first,second,id,grouped,albumPosition,cellAlbum,flags})o.setAccessible(true);
                cellA=primary;cellB=auxiliary;messageClass=wrapper;
                getterA=first;getterB=second;getId=id;getGroupId=grouped;
                albumField=cellAlbum;getGroupPosition=albumPosition;positionFlagsField=flags;
                mappingReady=true;
                Log.i(TAG,"TARGET_MAPPING="+a[0]+" cell="+primary.getName()+" msg="+wrapper.getName());
                return true;
            }catch(Throwable ignored){}
        }
        Log.w(TAG,"TARGET_MAPPING_UNRESOLVED; will inspect visible cells");
        return false;
    }
    private static void discoverFromVisible(ViewGroup list){
        if(mappingReady || list==null)return;
        for(int i=0;i<list.getChildCount();i++){
            View v=list.getChildAt(i);
            Object obj=messageObject(v);
            if(obj!=null && idOf(obj)>0){
                mappingReady=true;
                trace(Log.INFO,"TARGET_MAPPING=live mapped=true raw="+(rawMessageField!=null));
                return;
            }
            // Legacy R8 names without a stable getMessageObject method.
            for(Class<?> c=v.getClass();c!=null && c!=View.class && c!=ViewGroup.class;c=c.getSuperclass()){
                for(Method m:c.getDeclaredMethods()){
                    if(m.getParameterTypes().length!=0)continue;
                    Class<?> wrapper=m.getReturnType();
                    if(wrapper.isPrimitive() || wrapper==Object.class || wrapper==String.class)continue;
                    try{
                        Method id=wrapper.getDeclaredMethod("e1");
                        Method grouped=wrapper.getDeclaredMethod("c1");
                        if(id.getReturnType()!=int.class || grouped.getReturnType()!=long.class)continue;
                        m.setAccessible(true);id.setAccessible(true);grouped.setAccessible(true);
                        Object found=m.invoke(v);
                        if(found==null || ((Number)id.invoke(found)).intValue()<=0)continue;
                        cellA=c;getterA=m;messageClass=wrapper;getId=id;getGroupId=grouped;
                        mappingReady=true;
                        Log.i(TAG,"TARGET_MAPPING=legacy-live cell="+c.getName());
                        return;
                    }catch(Throwable ignored){}
                }
            }
        }
        if(!mappingWarned){mappingWarned=true;Log.w(TAG,"VISIBLE_CELL_MAPPING_PENDING");}
    }
    private static Object messageObject(View v){
        if(v==null)return null;
        try {
            if(cellA!=null && cellA.isInstance(v))return getterA.invoke(v);
            if(cellB!=null && cellB.isInstance(v))return getterB.invoke(v);
        }catch(Throwable ignored){}
        try{
            Method getter=findStableCellGetter(v.getClass());
            if(getter==null)return null;
            Object obj=getter.invoke(v);
            if(obj!=null && (messageClass==null || messageClass.isInstance(obj))){
                if(messageClass==null && prepareRawMessage(obj))messageClass=obj.getClass();
                return obj;
            }
        }catch(Throwable ignored){}
        return null;
    }
    private static long groupId(Object message){
        try{
            if(message!=null && getGroupId!=null && getGroupId.getDeclaringClass().isInstance(message))
                return ((Number)getGroupId.invoke(message)).longValue();
        }catch(Throwable ignored){}
        return rawGroupOf(message);
    }
    private static long groupId(View v){return groupId(messageObject(v));}
    private static int positionFlags(View v){
        if(cellA==null || albumField==null || getGroupPosition==null || positionFlagsField==null || !cellA.isInstance(v))return -1;
        try {
            Object album=albumField.get(v);
            if(album==null)return -1;
            Object message=messageObject(v);
            if(message==null)return -1;
            Object pos=getGroupPosition.invoke(album,message);
            if(pos==null)return -1;
            return ((Number)positionFlagsField.get(pos)).intValue();
        }catch(Throwable ignored){return -1;}
    }
    private static float actualBottom(View v){return v.getBottom()+v.getTranslationY();}
    private static boolean reliableGroupMapping() {
        // A valid ordinary message ID cannot prove that a tile is not part of
        // an album. Defer rendering until the group getter or TL grouped_id
        // field has been resolved, including during initial mapping startup.
        return getGroupId!=null || (rawMessageField!=null && rawGroupedField!=null);
    }
    static boolean shouldRenderGroupRow(int visibleMemberCount, boolean positionFlagsKnown) {
        // With no native bottom-row flags, one visible tile is not enough proof
        // that the album's true bottom row is on screen.
        return visibleMemberCount>0 && (positionFlagsKnown || visibleMemberCount>1);
    }
    private static void recoverGroup(Screen s){
        if(s.mark<=0||s.groupResolved || !reliableGroupMapping())return;
        for(int i=0;i<s.list.getChildCount();i++){
            View v=s.list.getChildAt(i);
            if(messageId(v)==s.mark){
                s.markedGroup=groupId(v);
                s.groupResolved=true;
                if(s.markedGroup!=0)s.prefs.edit().putLong(s.key+".group",s.markedGroup).apply();
                return;
            }
        }
        try {
            Object messages=resolveMessagesList(s.chat);
            if(messages instanceof List){
                for(Object m:(List<?>)messages){
                    if(m!=null && idOf(m)==s.mark){
                        s.markedGroup=groupId(m);
                        s.groupResolved=true;
                        if(s.markedGroup!=0)s.prefs.edit().putLong(s.key+".group",s.markedGroup).apply();
                        return;
                    }
                }
            }
        }catch(Throwable ignored){}
    }
    private static Object resolveMessagesList(Object chat){
        if(messageClass==null)return null;
        try{
            if(messagesField!=null){Object v=messagesField.get(chat);if(v instanceof List)return v;}
            for(Field f:chat.getClass().getDeclaredFields()){
                if(!List.class.isAssignableFrom(f.getType()))continue;
                f.setAccessible(true);Object obj=f.get(chat);
                if(!(obj instanceof List))continue;
                for(Object item:(List<?>)obj){
                    if(item!=null && messageClass.isInstance(item)){
                        messagesField=f;
                        Log.i(TAG,"MESSAGES_LIST="+f.getName());return obj;
                    }
                }
            }
        }catch(Throwable ignored){}
        return null;
    }
    private static Boundary findBoundary(Screen s){
        Boundary b=new Boundary();
        if(s.mark<=0)return b;
        // A selected message's ID is not sufficient to place a divider after
        // an album. Wait for grouped_id mapping rather than drawing above media.
        if(!reliableGroupMapping()) {
            if(!albumMetadataWarned) {
                albumMetadataWarned=true;
                trace(Log.WARN,"ALBUM_BOUNDARY_DEFERRED grouped_id unresolved");
            }
            return b;
        }
        recoverGroup(s);
        long group=s.markedGroup;
        if(group!=0){
            List<View> seen=new ArrayList<>();
            List<View> bottomFlagged=new ArrayList<>();
            boolean anyFlags=false;
            for(int i=0;i<s.list.getChildCount();i++){
                View ch=s.list.getChildAt(i);
                if(messageId(ch)>0 && groupId(ch)==group){
                    seen.add(ch);
                    int flags=positionFlags(ch);
                    if(flags>=0)anyFlags=true;
                    if((flags&POSITION_BOTTOM)!=0 && flags>=0)bottomFlagged.add(ch);
                }
            }
            if(!seen.isEmpty()){
                b.grouped=true;
                b.memberCount=seen.size();
                if(anyFlags && bottomFlagged.isEmpty())return b; // Bottom of album has not loaded.
                if(!shouldRenderGroupRow(seen.size(),anyFlags))return b;
                List<View> candidates=bottomFlagged.isEmpty()?seen:bottomFlagged;
                float max=Float.NEGATIVE_INFINITY;
                for(View v:candidates)max=Math.max(max,actualBottom(v));
                int tolerance=dp(s.context,8);
                for(View v:candidates){
                    if(actualBottom(v)>=max-tolerance){
                        b.row.add(v);
                        if(b.drawAt==null||actualBottom(v)>actualBottom(b.drawAt))b.drawAt=v;
                    }
                }
                if(b.drawAt!=null)b.messageId=messageId(b.drawAt);
                return b;
            }
            // A known album must not fall back to a single selected cell
            // when its members are not currently present in the viewport.
            return b;
        }
        int id=anchorOf(s);
        if(id>0){
            for(int i=0;i<s.list.getChildCount();i++){
                View v=s.list.getChildAt(i);
                if(messageId(v)==id){b.row.add(v);b.drawAt=v;b.messageId=id;break;}
            }
        }
        return b;
    }
    /** Allocate 39dp in RecyclerView's own cached item-decor rectangle.
     *  No View.setLayoutParams(), no direct message-cell height changes.
     *  Detect when the app has recomputed the native rectangle to avoid double-addition.
     */
    private static void applyNativeDecoration(Screen sc,View v,Rect rect,boolean recomputed){
        int gap=dp(sc.context,GAP_DP);
        if(!isEnabled()) {
            InsetRecord rec=INSETS.get(v);
            if(rec!=null) {
                if(rec.injected && rect.bottom==rec.nativeBottom+gap)rect.bottom=rec.nativeBottom;
                rec.injected=false;
            }
            return;
        }
        int id=messageId(v);
        InsetRecord rec=INSETS.get(v);
        if(recomputed){
            rec=new InsetRecord(rect,id,rect.bottom);
            INSETS.put(v,rec);
        }else if(rec==null || rec.rect!=rect || rec.messageId!=id){
            if(rec!=null && rec.rect==rect && rec.injected && rect.bottom==rec.nativeBottom+gap)
                rect.bottom=rec.nativeBottom;
            rec=new InsetRecord(rect,id,rect.bottom);
            INSETS.put(v,rec);
        }else{
            int expected=rec.nativeBottom+(rec.injected?gap:0);
            if(rect.bottom!=expected){
                rec.nativeBottom=rect.bottom;
                rec.injected=false;
            }
        }
        boolean target=false;
        if(sc.mark>0 && reliableGroupMapping()){
            if(hasPinnedAlbumRow(sc)){
                // Decoration is tied to immutable message IDs even while the
                // album crosses the viewport edge. No pre-draw layout update.
                target=sc.pinnedBottomMessageIds.contains(id) && groupId(v)==sc.markedGroup;
            }else{
                target=sc.bottomRow.contains(v);
                if(!target && sc.markedGroup!=0 && groupId(v)==sc.markedGroup){
                    int flags=positionFlags(v);
                    if(flags>=0 && (flags&POSITION_BOTTOM)!=0)target=true;
                }
            }
        }
        int value=rec.nativeBottom+(target?gap:0);
        if(rect.bottom!=value)rect.bottom=value;
        rec.injected=target;
        if(target && !offsetReported){offsetReported=true;Log.i(TAG,"DECOR_INSET_APPLIED bottom=39dp");}
    }
    private static void drawInMargin(Canvas canvas,Screen s){
        if(!isEnabled() || !reliableGroupMapping())return;
        View anchor=s.drawAt;
        if(anchor==null || anchor.getParent()!=s.list || !s.bottomRow.contains(anchor))return;
        float low=Float.NEGATIVE_INFINITY;
        int gap=dp(s.context,GAP_DP);
        for(View v:s.bottomRow){
            if(v.getParent()!=s.list)continue;
            InsetRecord rec=INSETS.get(v);
            if(rec==null || !rec.injected)continue;
            ViewGroup.LayoutParams lp=v.getLayoutParams();
            int nativeMargin=lp instanceof ViewGroup.MarginLayoutParams?((ViewGroup.MarginLayoutParams)lp).bottomMargin:0;
            low=Math.max(low,actualBottom(v)+nativeMargin+rec.nativeBottom);
        }
        if(low==Float.NEGATIVE_INFINITY)return;
        float y=low+gap/2f;
        if(y<0 || y>s.list.getHeight())return;
        float width=s.list.getWidth();float midX=width/2f;
        P.setStyle(Paint.Style.FILL);
        P.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        P.setTextSize(dp(s.context,12));
        String markerText=label("Forwarded up to here", "여기까지 포워딩 완료");
        float tw=P.measureText(markerText);float pad=dp(s.context,13);
        P.setColor(0x8863d2ae);
        canvas.drawRect(dp(s.context,12),y-dp(s.context,0.5f),width-dp(s.context,12),y+dp(s.context,0.5f),P);
        P.setColor(0xee213d38);
        canvas.drawRoundRect(new RectF(midX-tw/2-pad,y-dp(s.context,14),midX+tw/2+pad,y+dp(s.context,14)),dp(s.context,8),dp(s.context,8),P);
        P.setColor(0xffbaf5df);
        canvas.drawText(markerText,midX-tw/2,y-(P.ascent()+P.descent())/2,P);
        if(!drawnReported){drawnReported=true;Log.i(TAG,"DECOR_INSET_DRAW_APPLIED");}
    }
    /** Invalidate cached layout offsets only when the selected boundary changes. */
    private static void invalidateCachedInsets(Screen s){
        if(s.pendingRelayout || !s.list.isAttachedToWindow())return;
        s.pendingRelayout=true;
        s.list.post(()->{
            s.pendingRelayout=false;
            if(!s.list.isAttachedToWindow())return;
            for(int i=0;i<s.list.getChildCount();i++){
                View v=s.list.getChildAt(i);
                try{if(prepareDecorFields(v.getLayoutParams()))decorDirty.setBoolean(v.getLayoutParams(),true);}catch(Throwable ignored){}
            }
            s.list.requestLayout();
        });
    }
    private static int dp(Context c,float x){return (int)(x*c.getResources().getDisplayMetrics().density+0.5f);}
    private static long num(Object o,Field f){try{return f==null?0:((Number)f.get(o)).longValue();}catch(Throwable t){return 0;}}
    private static int messageId(View v){
        try {
            return idOf(messageObject(v));
        }catch(Throwable ignored){return 0;}
    }
    private static Activity activity(Context c){
        while(c!=null){
            if(c instanceof Activity)return (Activity)c;
            if(!(c instanceof ContextWrapper))break;
            Context n=((ContextWrapper)c).getBaseContext();if(n==c)break;c=n;
        }
        return null;
    }
    private static FrameLayout host(Object returned,Object chat){
        if(returned instanceof FrameLayout)return (FrameLayout)returned;
        try{
            Object list=listField.get(chat);
            if(list instanceof View){
                FrameLayout selected=null;
                for(ViewParent parent=((View)list).getParent();parent instanceof View;parent=((View)parent).getParent()){
                    if(parent instanceof FrameLayout)selected=(FrameLayout)parent;
                    if(parent==returned)break;
                }
                if(selected!=null)return selected;
            }
            // Fallback based on field type, never an obsolete obfuscated E0 alias.
            for(Field f:chat.getClass().getDeclaredFields()){
                if(!FrameLayout.class.isAssignableFrom(f.getType()))continue;
                f.setAccessible(true);Object v=f.get(chat);
                if(v instanceof FrameLayout && ((FrameLayout)v).getHeight()>0)return (FrameLayout)v;
            }
        }catch(Throwable ignored){}
        return null;
    }
    /** Accept both Bundle.putInt and Bundle.putLong keys. Telegram's obfuscated
     *  ChatActivity arguments are not guaranteed to store every ID as a Long.
     */
    static long numericId(Object raw) {
        return raw instanceof Long || raw instanceof Integer
                ? ((Number) raw).longValue() : 0L;
    }
    private static long bundleId(Bundle args, String key) {
        if (args == null) return 0L;
        try { return numericId(args.get(key)); }
        catch (Throwable ignored) { return 0L; }
    }
    private static boolean hasDialogIdentity(Bundle args) {
        return bundleId(args,"chat_id") != 0
                || bundleId(args,"user_id") != 0
                || bundleId(args,"dialog_id") != 0;
    }

    /** Look up an argument Bundle by type, not by obfuscated field name.
     *  In Nekogram 13.4.1 org.telegram.ui.ChatActivity extends md0,
     *  which owns Bundle field M; getArguments() is not guaranteed to survive R8.
     */
    static Field findArgumentsField(Class<?> chatType) {
        for (Class<?> c=chatType; c!=null; c=c.getSuperclass()) {
            for (Field f:c.getDeclaredFields()) {
                if (f.getType() != Bundle.class
                        || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                try { f.setAccessible(true); return f; }
                catch (Throwable ignored) {}
            }
        }
        return null;
    }
    private static Bundle chatArguments(Object chat) {
        if (chat == null) return null;
        // Prefer the stable public API when present.
        try {
            Method getter=chat.getClass().getMethod("getArguments");
            Object value=getter.invoke(chat);
            if (value instanceof Bundle && hasDialogIdentity((Bundle)value)) return (Bundle)value;
        } catch (Throwable ignored) {}
        // Nekogram R8 changes the method name, but its superclass Bundle field
        // retains its JVM type. Use that field for the chat's actual arguments.
        Field field=findArgumentsField(chat.getClass());
        if (field != null) {
            try {
                Object value=field.get(chat);
                if (value instanceof Bundle && hasDialogIdentity((Bundle)value)) {
                    trace(Log.INFO,"ARGUMENTS_RESOLVED via=typed-superclass-field");
                    return (Bundle)value;
                }
            } catch (Throwable t) { trace(Log.WARN,"ARGUMENTS_FIELD_READ_FAILED " + t.getClass().getSimpleName()); }
        }
        trace(Log.WARN,"ARGUMENTS_UNRESOLVED no identity-bearing Bundle");
        return null;
    }
    private static long dialogFromArguments(Object chat) {
        Bundle args=chatArguments(chat);
        if (args == null) return 0L;
        long chatId=bundleId(args,"chat_id");
        if (chatId != 0) return chatId == Long.MIN_VALUE ? 0 : -Math.abs(chatId);
        long userId=bundleId(args,"user_id");
        if (userId != 0) return userId;
        return bundleId(args,"dialog_id");
    }
    private static long topicFromArguments(Object chat) {
        Bundle args=chatArguments(chat);
        if (args == null) return 0L;
        for (String key:new String[]{"topic_id","forum_topic_id","thread_id","topicId"}) {
            long id=bundleId(args,key);
            if (id != 0) return id;
        }
        return 0L;
    }
    /** Keep English labels usable for contributors; retain natural Korean on Korean UI. */
    static String labelForLanguage(String language, String english, String korean) {
        return language != null && ("ko".equals(language) || language.startsWith("ko-")) ? korean : english;
    }
    /** UI labels follow TeleVip's selected language, not just the Android locale. */
    private static String label(String english, String korean) {
        String key = null;
        switch (english) {
            case "Set bookmark": key = "BookmarkSet"; break;
            case "Jump to bookmark": key = "BookmarkJump"; break;
            case "Forwarded up to here": key = "BookmarkDivider"; break;
            case "Mark forwarded": key = "BookmarkMark"; break;
            case "Tap a message to mark progress · scrolling works": key = "BookmarkPickHint"; break;
            case "Remove bookmark": key = "BookmarkRemove"; break;
            case "No bookmark saved": key = "BookmarkNoSaved"; break;
            case "Choose again": key = "BookmarkChooseAgain"; break;
            case "Mark this message as the last forwarded item?\nA progress divider will appear below it.":
                key = "BookmarkConfirmBody"; break;
            case "Remove the forwarding checkpoint for this topic?": key = "BookmarkRemovePrompt"; break;
            case "Delete": key = "BookmarkDelete"; break;
            case "Jump failed: check logs": key = "BookmarkJumpFailed"; break;
            case "Message picker unavailable: check logs": key = "BookmarkPickerUnavailable"; break;
            case "#none": key = "BookmarkEmptyStatus"; break;
            case "Cancel": key = Keys.Cancel; break;
            default: break;
        }
        try {
            if (key != null) {
                String localized = Translator.getOrDefault(key, null);
                if (localized != null && !localized.isEmpty()) return localized;
            }
        } catch (Throwable t) { Log.w(TAG,"BOOKMARK_TRANSLATION_FALLBACK",t); }
        String language = "en";
        try {
            String selected = Translator.getSelectedLanguage();
            language = "auto".equals(selected) ? Locale.getDefault().getLanguage() : selected;
        } catch (Throwable ignored) { language = Locale.getDefault().getLanguage(); }
        return labelForLanguage(language, english, korean);
    }
    /** Formatted translations keep the message number in its natural position
     *  for each locale, instead of concatenating English-only prefix/suffix.
     */
    static String formatBookmarkNumber(String template,int messageId) {
        try { return String.format(Locale.ROOT,template,messageId); }
        catch (java.util.IllegalFormatException e) {
            return "#" + messageId;
        }
    }
    private static String localizedNumber(String key,String english,String korean,int id) {
        String template;
        try { template=Translator.getOrDefault(key,null); }
        catch(Throwable t) { template=null; }
        if(template==null || template.isEmpty()){
            String selected;
            try { selected=Translator.getSelectedLanguage(); }
            catch(Throwable t) { selected=Locale.getDefault().getLanguage(); }
            template=labelForLanguage(selected,english,korean);
        }
        return formatBookmarkNumber(template,id);
    }
    private static TextView button(Context c,String text){
        TextView v=new TextView(c);v.setText(text);v.setTextColor(Color.WHITE);
        v.setTextSize(11);v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c,8),0,dp(c,8),0);return v;
    }
    private static void attach(Object chat,Object returned)throws Exception{
        if(!isEnabled()){
            trace(Log.INFO,"ATTACH_SKIPPED feature disabled");
            return;
        }
        trace(Log.INFO,"ATTACH_START feature enabled");
        ViewGroup list=(ViewGroup)listField.get(chat);
        if(list!=null)discoverFromVisible(list);
        FrameLayout host=host(returned,chat);
        if(list==null || host==null){trace(Log.WARN,"ATTACH_SKIPPED no list/host");return;}
        Activity activity=activity(host.getContext());
        if(activity==null){trace(Log.WARN,"ATTACH_SKIPPED no activity");return;}
        Screen old=SCREENS.get(chat);
        if(old!=null && old.host==host){current=old;return;}
        long dialogId=num(chat,dialogField);
        if(dialogId==0)dialogId=dialogFromArguments(chat);
        if(dialogId==0){trace(Log.WARN,"ATTACH_SKIPPED unresolved dialog id; refusing cross-chat bookmark collision");return;}
        long topic=num(chat,topicField);
        if(topic==0)topic=topicFromArguments(chat);
        String key=num(chat,accountField)+"/"+dialogId+"/"+topic;
        Screen s=new Screen(chat,activity,list,host,key);
        SCREENS.put(chat,s);current=s;
        LinearLayout bar=new LinearLayout(s.context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(s.context,4),dp(s.context,4),dp(s.context,4),dp(s.context,4));
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xf02a3036);bg.setCornerRadius(dp(s.context,10));bar.setBackground(bg);
        TextView choose=button(s.context,label("Set bookmark", "책갈피 지정"));
        TextView go=button(s.context,label("Jump to bookmark", "책갈피 이동"));
        TextView status=button(s.context,s.mark>0?"#"+s.mark:label("#none", "#없음"));
        status.setTextColor(0xffbaf5df);s.status=status;
        bar.addView(choose);bar.addView(go);bar.addView(status);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,dp(s.context,40),Gravity.TOP|Gravity.END);
        lp.topMargin=dp(s.context,58);lp.rightMargin=dp(s.context,6);
        s.toolbar=bar;
        host.addView(bar,lp);bar.bringToFront();
        choose.setOnClickListener(v->startChoosing(s));
        go.setOnClickListener(v->{
            if(!isEnabled())return;
            if(s.mark<=0){toast(s,label("No bookmark saved", "책갈피가 없음"));return;}
            try {
                if(jump==null)throw new NoSuchMethodException("scrollToMessage method not resolved");
                Class<?>[] p=jump.getParameterTypes();
                if(p[2]==boolean.class)jump.invoke(s.chat,s.mark,0,false,0,true,0);
                else jump.invoke(s.chat,s.mark,0,0,0,false,true);
                Log.i(TAG,"JUMP requested");
            }catch(Throwable t){Log.e(TAG,"JUMP_FAILED",t);toast(s,label("Jump failed: check logs", "이동 실패: 로그 확인"));}
        });
        status.setOnLongClickListener(v->{
            if(!isEnabled())return false;
            new AlertDialog.Builder(s.activity).setTitle(label("Remove bookmark", "책갈피 제거"))
                .setMessage(label("Remove the forwarding checkpoint for this topic?", "이 토픽의 포워딩 완료 지점을 삭제할까요?"))
                .setNegativeButton(label("Cancel", "취소"),null)
                .setPositiveButton(label("Delete", "삭제"),(dialog,which)->save(s,0)).show();
            return true;
        });
        s.list.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
            @Override public boolean onPreDraw(){
                if(!isEnabled())return true;
                if(s.list.isAttachedToWindow() && s.host.isAttachedToWindow()) {
                    current=s;
                    if(!mappingReady)discoverFromVisible(s.list);
                    refreshAnchor(s);
                }
                return true;
            }
        });
        refreshAnchor(s);
        trace(Log.INFO,"ATTACHED list="+list.getClass().getName()+" saved="+(s.mark>0));
    }
    private static int anchorOf(Screen s){
        if(s.mark<=0)return 0;
        int old=0, next=Integer.MAX_VALUE;
        for(int i=0;i<s.list.getChildCount();i++){
            int id=messageId(s.list.getChildAt(i));
            if(id==s.mark)return id;
            if(id>0 && id<s.mark && id>old)old=id;
            if(id>s.mark && id<next)next=id;
        }
        // If the original post disappeared, anchor to the surviving message immediately
        // before the saved message ID boundary, only if both sides are loaded.
        return old>0 && next!=Integer.MAX_VALUE?old:0;
    }
    /** A grouped album is one semantic checkpoint even if a different tile is
     *  momentarily the lowest cell while the RecyclerView scrolls.
     */
    static int stableAnchorId(int savedId,int rowMessageId,boolean grouped){
        return grouped && rowMessageId>0 ? savedId : rowMessageId;
    }
    static boolean shouldKeepPinnedAlbumRow(int savedId,int pinnedSavedId,
                                            long groupId,long pinnedGroupId,
                                            int listWidth,int pinnedListWidth,
                                            int pinnedMessageCount){
        return savedId>0 && savedId==pinnedSavedId && groupId!=0
                && groupId==pinnedGroupId && listWidth>0 && listWidth==pinnedListWidth
                && pinnedMessageCount>0;
    }
    static boolean allPinnedRowCellsAttached(int attachedCount,int pinnedMessageCount){
        return pinnedMessageCount>0 && attachedCount==pinnedMessageCount;
    }
    /** A partial viewport crossing is a draw-only change for an album. */
    static boolean needsInsetRelayout(boolean changed,boolean newlyPinned,boolean groupedBookmark){
        return newlyPinned || (changed && !groupedBookmark);
    }
    private static boolean hasPinnedAlbumRow(Screen s){
        return shouldKeepPinnedAlbumRow(s.mark,s.pinnedMark,s.markedGroup,s.pinnedGroup,
                s.list.getWidth(),s.pinnedWidth,s.pinnedBottomMessageIds.size());
    }
    private static void resetPinnedAlbumRow(Screen s){
        s.pinnedBottomMessageIds.clear();
        s.pinnedMark=0;
        s.pinnedGroup=0;
        s.pinnedWidth=0;
        s.pinnedRowLogged=false;
    }
    private static boolean pinAlbumRow(Screen s,Boundary row){
        if(!row.grouped || row.row.isEmpty() || s.markedGroup==0 || s.list.getWidth()<=0)
            return false;
        java.util.Set<Integer> ids=new java.util.HashSet<>();
        for(View cell:row.row){
            if(groupId(cell)!=s.markedGroup)return false;
            int id=messageId(cell);
            if(id<=0)return false;
            ids.add(id);
        }
        if(ids.size()!=row.row.size())return false;
        s.pinnedBottomMessageIds.clear();
        s.pinnedBottomMessageIds.addAll(ids);
        s.pinnedMark=s.mark;
        s.pinnedGroup=s.markedGroup;
        s.pinnedWidth=s.list.getWidth();
        trace(Log.INFO,"ALBUM_ROW_PINNED source=semantic-message-ids cells="+ids.size());
        return true;
    }
    /** Reconstruct the same physical bottom row after view recycling. A partial
     *  row stays pinned for inset calculation but its label is not drawn until
     *  all pinned tiles are attached. This avoids a line inside a partial album.
     */
    private static Boundary pinnedAlbumBoundary(Screen s){
        Boundary b=new Boundary();
        b.grouped=true;
        if(!hasPinnedAlbumRow(s))return b;
        float low=Float.NEGATIVE_INFINITY;
        for(int i=0;i<s.list.getChildCount();i++){
            View v=s.list.getChildAt(i);
            if(!s.pinnedBottomMessageIds.contains(messageId(v))
                    || groupId(v)!=s.markedGroup)continue;
            b.row.add(v);
            if(b.drawAt==null || actualBottom(v)>low){
                low=actualBottom(v);
                b.drawAt=v;
            }
        }
        if(!allPinnedRowCellsAttached(b.row.size(),s.pinnedBottomMessageIds.size())){
            b.row.clear();
            b.drawAt=null;
            return b;
        }
        b.messageId=messageId(b.drawAt);
        return b;
    }
    private static void refreshAnchor(Screen s){
        // Only checkpoint/group/width changes may invalidate the semantic row.
        // Passing a pixel viewport threshold must not release the 39dp inset.
        if(!shouldKeepPinnedAlbumRow(s.mark,s.pinnedMark,s.markedGroup,s.pinnedGroup,
                s.list.getWidth(),s.pinnedWidth,s.pinnedBottomMessageIds.size())
                && !s.pinnedBottomMessageIds.isEmpty())resetPinnedAlbumRow(s);

        boolean pinned=hasPinnedAlbumRow(s);
        Boundary b=pinned ? pinnedAlbumBoundary(s) : findBoundary(s);
        boolean initialAlbumPin=false;
        if(!pinned && b.grouped && s.markedGroup!=0 && !b.row.isEmpty()){
            initialAlbumPin=pinAlbumRow(s,b);
            if(initialAlbumPin)b=pinnedAlbumBoundary(s);
        }
        int anchor=stableAnchorId(s.mark,b.messageId,b.grouped);
        boolean changed=s.visibleAnchor!=anchor || !s.bottomRow.equals(b.row);
        if(s.visibleAnchor!=anchor){
            Log.i(TAG,"ANCHOR present="+(anchor>0)+" grouped="+b.grouped);
        }
        s.visibleAnchor=anchor;
        s.drawAt=b.drawAt;
        if(changed){
            s.bottomRow.clear();
            s.bottomRow.addAll(b.row);
        }
        // Refresh 39dp insets once when the album's bottom row is first pinned.
        // Do not relayout when the viewport merely reveals/hides pinned tiles.
        if(needsInsetRelayout(changed,initialAlbumPin,s.markedGroup!=0)){
            invalidateCachedInsets(s);
        }else if(pinned && changed && !s.pinnedRowLogged){
            s.pinnedRowLogged=true;
            trace(Log.INFO,"ALBUM_ROW_STABLE no scroll-driven requestLayout");
        }
    }
    private static void save(Screen s,int id){
        if(!isEnabled())return;
        // Changing the saved checkpoint invalidates the old album row identity.
        resetPinnedAlbumRow(s);
        s.mark=id;
        s.markedGroup=0;
        s.groupResolved=false;
        if(id>0){
            recoverGroup(s);
            s.prefs.edit().putInt(s.key,id).putLong(s.key+".group",s.markedGroup).apply();
        }else s.prefs.edit().remove(s.key).remove(s.key+".group").apply();
        if(s.status!=null)s.status.setText(id>0?"#"+id:label("#none", "#없음"));
        refreshAnchor(s);
        s.list.requestLayout();s.list.invalidate();
        Log.i(TAG,"SAVED removed="+(id==0)+" grouped="+(s.markedGroup!=0));
    }
    private static void toast(Screen s,String t){Toast.makeText(s.context,t,Toast.LENGTH_SHORT).show();}
    private static void startChoosing(Screen s){
        if(!isEnabled() || s.chooser!=null)return;
        trace(Log.INFO,"CHOOSER_REQUESTED enabled=true");
        // Only a 48dp toolbar; do not intercept or disable the chat beneath it.
        FrameLayout layer=new FrameLayout(s.context);
        layer.setClickable(true);
        LinearLayout banner=new LinearLayout(s.context);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setPadding(dp(s.context,9),0,dp(s.context,9),0);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(0xff214840);bg.setCornerRadius(dp(s.context,8));
        layer.setBackground(bg);
        TextView hint=button(s.context,label("Tap a message to mark progress · scrolling works", "메시지를 눌러 완료 지점 지정 · 스크롤 가능"));
        hint.setTextSize(12);
        TextView cancel=button(s.context,label("Cancel", "취소"));
        banner.addView(hint,new LinearLayout.LayoutParams(0,-1,1f));
        banner.addView(cancel,new LinearLayout.LayoutParams(-2,-1));
        layer.addView(banner,new FrameLayout.LayoutParams(-1,-1));
        FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(-1,dp(s.context,48),Gravity.TOP);
        bp.topMargin=dp(s.context,56);
        s.chooser=layer;
        if(!installTouchDispatchHook(s)){
            s.chooser=null;
            toast(s,label("Message picker unavailable: check logs", "메시지 선택 터치 연결 실패 - 로그 확인"));
            trace(Log.ERROR,"CHOOSER_SETUP_ABORTED; nonblocking UI kept");
            return;
        }
        cancel.setOnClickListener(v->endChoosing(s));
        s.host.addView(layer,bp);
        layer.bringToFront();
        trace(Log.INFO,"CHOOSER_OPEN mode=passive-scroll");
    }
    /** The listener API can be shrunk by R8 even when RecyclerView itself remains.
     *  Android's dispatchTouchEvent(MotionEvent):boolean override retains its platform
     *  signature. Walk the *actual list object* upward to find its nearest app-owned
     *  implementation, rather than pinning any Nekogram alias or RecyclerView method.
     */
    static Method findTouchDispatchMethod(Class<?> concreteListClass){
        for(Class<?> c=concreteListClass;
                c!=null && ViewGroup.class.isAssignableFrom(c) && c!=ViewGroup.class;
                c=c.getSuperclass()){
            try{
                Method m=c.getDeclaredMethod("dispatchTouchEvent",MotionEvent.class);
                if(m.getReturnType()!=boolean.class
                        || java.lang.reflect.Modifier.isAbstract(m.getModifiers())
                        || java.lang.reflect.Modifier.isStatic(m.getModifiers()))continue;
                m.setAccessible(true);
                return m;
            }catch(Throwable ignored){}
        }
        return null; // Never hook framework-wide ViewGroup.dispatchTouchEvent.
    }
    private static boolean installTouchDispatchHook(Screen screen){
        try{
            Method target=findTouchDispatchMethod(screen.list.getClass());
            if(target==null)throw new NoSuchMethodException("app-owned ViewGroup dispatchTouchEvent(MotionEvent)");
            synchronized(TOUCH_DISPATCH_HOOKS){
                if(!TOUCH_DISPATCH_HOOKS.contains(target)){
                    XposedCompat.hookMethod(target,new BaseMethodHook(){
                        @Override protected void beforeMethod(MethodHookParam param){
                            Screen s=current;
                            if(s==null || param.thisObject!=s.list || s.chooser==null
                                    || s.forwardingTouchCancel || !isEnabled()
                                    || param.args.length!=1 || !(param.args[0] instanceof MotionEvent))return;
                            MotionEvent event=(MotionEvent)param.args[0];
                            if(!pickerTouchEvent(s,event))return;
                            // A valid tap becomes a bookmark selection rather than a
                            // link/media click. Send CANCEL through the normal app dispatch
                            // so a child that saw DOWN does not remain pressed. Other
                            // gestures follow the original chat logic without interference.
                            s.forwardingTouchCancel=true;
                            try{
                                MotionEvent cancel=MotionEvent.obtain(event);
                                try{
                                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                                    s.list.dispatchTouchEvent(cancel);
                                }finally{cancel.recycle();}
                            }catch(Throwable t){
                                trace(Log.WARN,"CHOOSER_CANCEL_DISPATCH_FAILED " +t.getClass().getSimpleName());
                            }finally{s.forwardingTouchCancel=false;}
                            param.setResult(Boolean.TRUE);
                        }
                        @Override protected void onError(Throwable t){
                            traceFailure("CHOOSER_DISPATCH_HOOK_FAILED",t);
                        }
                    });
                    TOUCH_DISPATCH_HOOKS.add(target);
                    trace(Log.INFO,"CHOOSER_TOUCH_HOOK_REGISTERED source=runtime-view-hierarchy");
                }
            }
            screen.pickStartTime=0;screen.lastPickUpTime=-1;screen.pickDragged=false;
            trace(Log.INFO,"CHOOSER_TOUCH_READY source=dispatchTouchEvent");
            return true;
        }catch(Throwable t){traceFailure("CHOOSER_TOUCH_SETUP_FAILED",t);return false;}
    }
    private static boolean pickerTouchEvent(Screen s,MotionEvent event){
        if(!isEnabled() || s.chooser==null || event==null)return false;
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            trace(Log.INFO,"CHOOSER_TOUCH_DOWN received=true");
            s.pickStartX=event.getRawX();s.pickStartY=event.getRawY();
            s.pickStartTime=event.getEventTime();s.pickDragged=false;
            return false;
        }
        if(action==MotionEvent.ACTION_POINTER_DOWN || action==MotionEvent.ACTION_CANCEL){
            s.pickDragged=true;return false;
        }
        if(action==MotionEvent.ACTION_MOVE){
            float dx=event.getRawX()-s.pickStartX,dy=event.getRawY()-s.pickStartY;
            int slop=android.view.ViewConfiguration.get(s.context).getScaledTouchSlop();
            if(dx*dx+dy*dy>slop*slop || event.getPointerCount()!=1)s.pickDragged=true;
            return false;
        }
        if(action!=MotionEvent.ACTION_UP)return false;
        trace(Log.INFO,"CHOOSER_TOUCH_UP received=true dragged="+s.pickDragged+" downKnown="+(s.pickStartTime!=0));
        if(s.pickStartTime==0 || s.pickDragged)return false;
        if(event.getEventTime()-s.pickStartTime>650 || event.getEventTime()==s.lastPickUpTime)return false;
        float dx=event.getRawX()-s.pickStartX,dy=event.getRawY()-s.pickStartY;
        int slop=android.view.ViewConfiguration.get(s.context).getScaledTouchSlop();
        if(dx*dx+dy*dy>slop*slop)return false;
        int id=touchedId(s,event.getRawX(),event.getRawY());
        if(id<=0 && !mappingReady){
            discoverFromVisible(s.list);
            id=touchedId(s,event.getRawX(),event.getRawY());
        }
        s.pickStartTime=0;
        if(id<=0){trace(Log.WARN,"CHOOSER_TOUCH_NO_MESSAGE mappingReady="+mappingReady);return false;}
        s.lastPickUpTime=event.getEventTime();
        trace(Log.INFO,"CHOOSER_TAP_SELECTED valid=true");
        final int selectedId=id;
        s.list.post(()->{if(s.chooser!=null)confirm(s,selectedId);});
        return true;
    }
    private static int touchedId(Screen s,float rawX,float rawY){
        int[] listLoc=new int[2];s.list.getLocationOnScreen(listLoc);
        if(rawX<listLoc[0] || rawX>=listLoc[0]+s.list.getWidth() ||
           rawY<listLoc[1] || rawY>=listLoc[1]+s.list.getHeight())return 0;
        int[] childLoc=new int[2];
        for(int i=s.list.getChildCount()-1;i>=0;i--){
            View v=s.list.getChildAt(i);if(!v.isShown())continue;
            v.getLocationOnScreen(childLoc);
            if(rawX>=childLoc[0] && rawX<childLoc[0]+v.getWidth() &&
               rawY>=childLoc[1] && rawY<childLoc[1]+v.getHeight())return messageId(v);
        }
        return 0;
    }
    private static void confirm(Screen s,int id){
        new AlertDialog.Builder(s.activity)
            .setTitle(localizedNumber("BookmarkConfirmTitle", "Message #%d selected", "메시지 #%d 선택됨",id))
            .setMessage(label("Mark this message as the last forwarded item?\nA progress divider will appear below it.", "이 메시지를 마지막 전달 항목으로 표시할까요?\n이 메시지 아래에 진행 구분선이 표시됩니다."))
            .setNegativeButton(label("Choose again", "다시 선택"),null)
            .setPositiveButton(label("Mark forwarded", "여기까지 완료"),(dialog,which)->{
                save(s,id);endChoosing(s);
                toast(s,localizedNumber("BookmarkForwardedToast", "Forwarded through message #%d", "메시지 #%d까지 전달 완료",id));
            }).show();
    }
    private static void endChoosing(Screen s){
        FrameLayout layer=s.chooser;s.chooser=null;
        // The app-owned dispatch hook is shared and kept registered until process exit.
        // It is inert outside selection mode because s.chooser becomes null above.
        s.forwardingTouchCancel=false;
        if(layer!=null && layer.getParent() instanceof ViewGroup)
            ((ViewGroup)layer.getParent()).removeView(layer);
        Log.i(TAG,"CHOOSER_CLOSED");
    }

}
