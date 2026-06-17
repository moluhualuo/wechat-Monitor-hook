package com.wechat.monitor.model;

import android.content.Context;
import android.content.pm.ApplicationInfo;

import com.wechat.monitor.core.MonitorContext;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import dalvik.system.DexFile;

public final class DynamicHookResolver {
    private static final int MAX_HELPER_SCAN = 16000;
    private static final int MAX_STORAGE_SCAN = 4000;

    private DynamicHookResolver() {
    }

    public static DynamicHookTargets resolve(MonitorContext monitorContext) {
        long start = System.currentTimeMillis();
        DynamicHookTargets.Builder builder = new DynamicHookTargets.Builder();
        try {
            ClassLoader classLoader = monitorContext.getClassLoader();
            if (classLoader == null || monitorContext.getAndroidContext() == null) {
                monitorContext.log("Dynamic resolver skipped: classLoader/context not ready");
                return DynamicHookTargets.EMPTY;
            }

            List<String> classNames = collectClassNames(monitorContext.getAndroidContext());
            Class<?> q1Class = findQ1Class(classNames, classLoader);
            if (q1Class != null) {
                builder.q1ClassName(q1Class.getName());
            }

            Class<?> r1Class = findR1Class(classNames, classLoader, q1Class);
            if (r1Class != null) {
                builder.r1ClassName(r1Class.getName());
            }

            Class<?> r0Class = findNetSceneSendClass(classNames, classLoader);
            if (r0Class != null) {
                builder.netSceneSendClassName(r0Class.getName());
            }

            HelperMatch helperMatch = findStorageHelper(classNames, classLoader);
            if (helperMatch != null) {
                builder.messageStorageInsertHelperClassName(helperMatch.helperClass.getName());
                builder.messageInfoClassName(helperMatch.messageClass.getName());

                Class<?> storageClass = findMessageStorageClass(classNames, classLoader, helperMatch.messageClass);
                if (storageClass != null) {
                    builder.messageStorageClassName(storageClass.getName());
                }
            }
        } catch (Throwable t) {
            monitorContext.log("Dynamic resolver failed: " + t.getClass().getSimpleName() + " " + t.getMessage());
        }

        DynamicHookTargets targets = builder.build();
        monitorContext.log("Dynamic resolver result " + targets.summary()
            + " cost=" + (System.currentTimeMillis() - start) + "ms");
        return targets;
    }

    private static List<String> collectClassNames(Context context) {
        Set<String> names = new LinkedHashSet<>();
        ApplicationInfo appInfo = context.getApplicationInfo();
        addDexClassNames(names, appInfo.sourceDir);
        if (appInfo.splitSourceDirs != null) {
            for (String sourceDir : appInfo.splitSourceDirs) {
                addDexClassNames(names, sourceDir);
            }
        }
        return new ArrayList<>(names);
    }

    private static void addDexClassNames(Set<String> names, String sourcePath) {
        if (sourcePath == null || sourcePath.isEmpty()) {
            return;
        }
        DexFile dexFile = null;
        try {
            dexFile = new DexFile(sourcePath);
            Enumeration<String> entries = dexFile.entries();
            while (entries.hasMoreElements()) {
                names.add(entries.nextElement());
            }
        } catch (Throwable ignored) {
        } finally {
            if (dexFile != null) {
                try {
                    dexFile.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static Class<?> findQ1Class(List<String> classNames, ClassLoader classLoader) {
        for (String className : classNames) {
            if (!"q1".equals(simpleName(className))) {
                continue;
            }
            Class<?> clazz = loadClass(classLoader, className);
            if (clazz != null && isQ1Class(clazz)) {
                return clazz;
            }
        }
        return null;
    }

    private static boolean isQ1Class(Class<?> clazz) {
        int modifiers = clazz.getModifiers();
        if (clazz.isInterface() || Modifier.isAbstract(modifiers)) {
            return false;
        }
        return hasFluentMethod(clazz, "g", String.class)
            && hasFluentMethod(clazz, "e", String.class)
            && hasFluentMethod(clazz, "h", int.class)
            && hasNoArgMethod(clazz, "b");
    }

    private static Class<?> findR1Class(List<String> classNames, ClassLoader classLoader, Class<?> q1Class) {
        if (q1Class == null) {
            return null;
        }
        for (String className : classNames) {
            if (!"r1".equals(simpleName(className))) {
                continue;
            }
            Class<?> clazz = loadClass(classLoader, className);
            if (clazz == null) {
                continue;
            }
            try {
                Method method = clazz.getDeclaredMethod("a", String.class);
                if (Modifier.isStatic(method.getModifiers()) && isCompatible(method.getReturnType(), q1Class)) {
                    return clazz;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Class<?> findNetSceneSendClass(List<String> classNames, ClassLoader classLoader) {
        for (String className : classNames) {
            if (!"r0".equals(simpleName(className))) {
                continue;
            }
            Class<?> clazz = loadClass(classLoader, className);
            if (clazz == null) {
                continue;
            }
            if (hasIntNoArgMethod(clazz, "getType") && hasMethodNamed(clazz, "doScene")
                && hasMethodNamed(clazz, "onGYNetEnd")) {
                return clazz;
            }
        }
        return null;
    }

    private static HelperMatch findStorageHelper(List<String> classNames, ClassLoader classLoader) {
        Class<?> addMsgClass = loadClass(classLoader, HookTargets.ADD_MSG);
        if (addMsgClass == null) {
            return null;
        }

        int scanned = 0;
        for (String className : classNames) {
            if (!shouldScanHelperClass(className)) {
                continue;
            }
            if (++scanned > MAX_HELPER_SCAN) {
                return null;
            }
            Class<?> clazz = loadClass(classLoader, className);
            if (clazz == null) {
                continue;
            }
            for (Method method : clazz.getDeclaredMethods()) {
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (!"n".equals(method.getName()) || parameterTypes.length != 2
                    || !Modifier.isStatic(method.getModifiers())) {
                    continue;
                }
                if (!isCompatible(parameterTypes[1], addMsgClass)) {
                    continue;
                }
                Class<?> messageClass = parameterTypes[0];
                if (isMessageEntityClass(messageClass)) {
                    return new HelperMatch(clazz, messageClass);
                }
            }
        }
        return null;
    }

    private static Class<?> findMessageStorageClass(List<String> classNames, ClassLoader classLoader, Class<?> messageClass) {
        int scanned = 0;
        for (String className : classNames) {
            if (!className.startsWith("com.tencent.mm.storage.") || !isShortObfuscatedName(simpleName(className))) {
                continue;
            }
            if (++scanned > MAX_STORAGE_SCAN) {
                return null;
            }
            Class<?> clazz = loadClass(classLoader, className);
            if (clazz == null || clazz.isInterface()) {
                continue;
            }
            for (Method method : clazz.getDeclaredMethods()) {
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length == 0 || !isCompatible(parameterTypes[0], messageClass)) {
                    continue;
                }
                Class<?> returnType = method.getReturnType();
                if (returnType == long.class || returnType == int.class || returnType == void.class) {
                    return clazz;
                }
            }
        }
        return null;
    }

    private static boolean isMessageEntityClass(Class<?> clazz) {
        if (clazz == null || clazz.isInterface()) {
            return false;
        }
        boolean hasType = hasIntNoArgMethod(clazz, "getType");
        boolean hasContent = hasStringNoArgMethod(clazz, "j")
            || hasStringNoArgMethod(clazz, "S1")
            || hasStringNoArgMethod(clazz, "getContent");
        boolean hasTalker = hasStringNoArgMethod(clazz, "E0")
            || hasStringNoArgMethod(clazz, "L0")
            || hasStringNoArgMethod(clazz, "getTalker");
        boolean hasConvertTo = hasMethodNamed(clazz, "convertTo");
        return hasType && hasContent && (hasTalker || hasConvertTo);
    }

    private static boolean shouldScanHelperClass(String className) {
        if (className == null || className.indexOf('$') >= 0) {
            return false;
        }
        String name = simpleName(className);
        return isShortObfuscatedName(name) && Character.isDigit(name.charAt(name.length() - 1));
    }

    private static boolean isShortObfuscatedName(String name) {
        if (name == null || name.length() < 2 || name.length() > 3) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (!((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9'))) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasFluentMethod(Class<?> clazz, String name, Class<?> parameterType) {
        try {
            Method method = clazz.getDeclaredMethod(name, parameterType);
            return isCompatible(method.getReturnType(), clazz);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean hasNoArgMethod(Class<?> clazz, String name) {
        try {
            clazz.getDeclaredMethod(name);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean hasIntNoArgMethod(Class<?> clazz, String name) {
        try {
            Method method = clazz.getMethod(name);
            return method.getReturnType() == int.class || method.getReturnType() == Integer.class;
        } catch (Throwable ignored) {
            try {
                Method method = clazz.getDeclaredMethod(name);
                return method.getReturnType() == int.class || method.getReturnType() == Integer.class;
            } catch (Throwable ignoredAgain) {
                return false;
            }
        }
    }

    private static boolean hasStringNoArgMethod(Class<?> clazz, String name) {
        try {
            Method method = clazz.getMethod(name);
            return method.getReturnType() == String.class;
        } catch (Throwable ignored) {
            try {
                Method method = clazz.getDeclaredMethod(name);
                return method.getReturnType() == String.class;
            } catch (Throwable ignoredAgain) {
                return false;
            }
        }
    }

    private static boolean hasMethodNamed(Class<?> clazz, String name) {
        for (Method method : clazz.getDeclaredMethods()) {
            if (name.equals(method.getName())) {
                return true;
            }
        }
        for (Method method : clazz.getMethods()) {
            if (name.equals(method.getName())) {
                return true;
            }
        }
        return false;
    }

    private static Class<?> loadClass(ClassLoader classLoader, String className) {
        try {
            return classLoader.loadClass(className);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isCompatible(Class<?> actualType, Class<?> expectedType) {
        return actualType.isAssignableFrom(expectedType) || expectedType.isAssignableFrom(actualType);
    }

    private static String simpleName(String className) {
        int index = className.lastIndexOf('.');
        return index >= 0 ? className.substring(index + 1) : className;
    }

    private static final class HelperMatch {
        private final Class<?> helperClass;
        private final Class<?> messageClass;

        private HelperMatch(Class<?> helperClass, Class<?> messageClass) {
            this.helperClass = helperClass;
            this.messageClass = messageClass;
        }
    }
}
