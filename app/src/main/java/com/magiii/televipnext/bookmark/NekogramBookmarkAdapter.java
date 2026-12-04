package com.magiii.televipnext.bookmark;

import android.content.Context;
import com.magiii.televipnext.Class.ClassLoad;
import com.magiii.televipnext.Class.ClassNames;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import com.magiii.televipnext.xposed.XposedCompat;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;

/** Resolves Nekogram's chat view and message navigation APIs. */
public final class NekogramBookmarkAdapter implements BookmarkClientAdapter {
    public static final String PACKAGE = "tw.nekomimi.nekogram";
    private static final String TAG = "TeleVipBookmark";
    private static void trace(int priority,String message) { XposedCompat.log(priority,TAG,message); }

    @Override public String packageName() { return PACKAGE; }
    @Override public BookmarkClientBinding bind(Class<?> chat,Class<?> recycler) throws Exception {
        return new BookmarkClientBinding(chat,
                findChatListField(chat,recycler),findCreateViewMethod(chat),findJumpMethod(chat));
    }
    @Override public long dialogId(Object chat,BookmarkClientBinding binding) {
        return dialogFromArguments(chat);
    }
    @Override public long topicId(Object chat,BookmarkClientBinding binding) {
        return topicFromArguments(chat);
    }
    @Override public long accountId(Object chat,BookmarkClientBinding binding) {
        try {
            Class<?> config=ClassLoad.getClass(ClassNames.USER_CONFIG,Utils.classLoader,false);
            if(config==null)return -1;
            String name=Obfuscate.getFieldName("UserConfig","selectedAccount");
            Field field=findSelectedAccountField(config,name);
            return field==null ? -1 : field.getInt(null);
        }catch(Throwable t){
            trace(Log.WARN,"ACCOUNT_MAPPING_UNAVAILABLE "+t.getClass().getSimpleName());
            return -1;
        }
    }
    /** Accept only the mapped, static account selector. */
    static Field findSelectedAccountField(Class<?> config,String name){
        if(config==null || name==null || name.isEmpty())return null;
        try {
            Field f=config.getDeclaredField(name);
            if(f.getType()!=int.class || !java.lang.reflect.Modifier.isStatic(f.getModifiers()))return null;
            f.setAccessible(true);
            return f;
        }catch(Throwable ignored){return null;}
    }
    @Override public void jumpToMessage(Object chat,BookmarkClientBinding binding,int messageId) throws Exception {
        Method jump=binding.jumpMethod;
        if(jump==null)throw new NoSuchMethodException("scrollToMessage method not resolved");
        Class<?>[] p=jump.getParameterTypes();
        if(p[2]==boolean.class)jump.invoke(chat,messageId,0,false,0,true,0);
        else jump.invoke(chat,messageId,0,0,0,false,true);
    }

    /** A chat-owned list holds a reference to its enclosing chat instance. */
    static boolean isChatOwnedListType(Class<?> listType,Class<?> chatType){
        if(listType==null || chatType==null)return false;
        for(Field f:listType.getDeclaredFields()){
            if(!java.lang.reflect.Modifier.isStatic(f.getModifiers())
                    && chatType.isAssignableFrom(f.getType()))return true;
        }
        return false;
    }
    static Field findChatListField(Class<?> chat,Class<?> recycler){
        Field only=null,owned=null;
        int candidates=0,ownedCount=0;
        for(Field f:chat.getDeclaredFields()){
            if(java.lang.reflect.Modifier.isStatic(f.getModifiers())
                    || !recycler.isAssignableFrom(f.getType()))continue;
            candidates++;
            only=f;
            if(isChatOwnedListType(f.getType(),chat)){
                owned=f;
                ownedCount++;
            }
        }
        Field selected=ownedCount==1 ? owned : candidates==1 ? only : null;
        if(selected!=null)selected.setAccessible(true);
        return selected;
    }
    /** Resolve the chat view factory by signature, rejecting ambiguous matches. */
    static Method findCreateViewMethod(Class<?> chat){
        Method result=null;
        for(Method m:chat.getDeclaredMethods()){
            Class<?>[] args=m.getParameterTypes();
            if(java.lang.reflect.Modifier.isStatic(m.getModifiers())
                    || args.length!=1 || args[0]!=Context.class
                    || !View.class.isAssignableFrom(m.getReturnType()))continue;
            if(result!=null)return null;
            result=m;
        }
        if(result!=null)result.setAccessible(true);
        return result;
    }
    /** Both supported scroll signatures use the message ID as argument zero. */
    static boolean isJumpSignatureSupported(Method method) {
        if(method==null || method.getReturnType()!=void.class)return false;
        Class<?>[] a=method.getParameterTypes();
        if(a.length!=6 || a[0]!=int.class || a[1]!=int.class)return false;
        boolean classic=a[2]==int.class && a[3]==int.class && a[4]==boolean.class && a[5]==boolean.class;
        boolean fork=a[2]==boolean.class && a[3]==int.class && a[4]==boolean.class && a[5]==int.class;
        return classic || fork;
    }
    static Method findJumpMethod(Class<?> chat){
        for(Method m:chat.getDeclaredMethods()){
            if(isJumpSignatureSupported(m)){m.setAccessible(true);return m;}
        }
        Log.w(TAG,"JUMP_METHOD_UNRESOLVED");return null;
    }
    private static boolean isRealChatClass(Class<?> c,Class<?> recycler){
        // Guard against other fragments with a RecyclerView and a view factory.
        if(c==null || findCreateViewMethod(c)==null || findChatListField(c,recycler)==null)return false;
        int longFields=0,lists=0,fullFields=0;
        for(Field f:c.getDeclaredFields()){
            if(f.getType()==long.class)longFields++;
            if(List.class.isAssignableFrom(f.getType()))lists++;
            fullFields++;
        }
        return fullFields>=140 && longFields>=3 && lists>=3;
    }
    @Override public Class<?> findChatClass(ClassLoader cl,Class<?> recycler){
        // Check the public class name before inspecting loaded DEX classes.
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
    /** Fragment arguments may contain either 32-bit or 64-bit identifiers. */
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

    /** Find the fragment's argument Bundle across its class hierarchy. */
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
        // R8 may remove getArguments(); the Bundle field retains its type.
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
}
