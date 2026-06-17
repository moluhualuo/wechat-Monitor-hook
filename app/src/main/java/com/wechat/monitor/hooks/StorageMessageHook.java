package com.wechat.monitor.hooks;

import com.wechat.monitor.core.HookInstaller;
import com.wechat.monitor.core.MonitorContext;
import com.wechat.monitor.model.HookTargets;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;

public final class StorageMessageHook implements HookInstaller {
    private static final String[] STORAGE_INSERT_METHODS = new String[]{"U8", "W8", "na", "ta"};

    @Override
    public void install(XposedInterface xposed, MonitorContext monitorContext) {
        hookStorageInsert(xposed, monitorContext);
        hookStorageInsertHelper(xposed, monitorContext);
        hookStorageDispatcher(xposed, monitorContext);
        hookMessageDispatcher(xposed, monitorContext);
        hookPlaintextGetters(xposed, monitorContext);
    }

    private void hookStorageInsert(XposedInterface xposed, MonitorContext monitorContext) {
        try {
            Class<?> storageClass = loadFirstClass(monitorContext, monitorContext.getMessageStorageCandidates());
            if (storageClass == null) {
                monitorContext.log("Legacy storage hook skipped: storage class candidates not found");
                return;
            }

            int count = 0;
            for (String methodName : STORAGE_INSERT_METHODS) {
                count += hookLegacyStorageMethod(xposed, monitorContext, storageClass, methodName);
            }
            monitorContext.log("Hooked legacy storage methods count=" + count
                + " storage=" + storageClass.getName());
        } catch (Throwable t) {
            monitorContext.log("Failed to hook storage: " + t.getMessage());
        }
    }

    private int hookLegacyStorageMethod(XposedInterface xposed, MonitorContext monitorContext,
                                        Class<?> storageClass, String methodName) {
        int count = 0;
        for (Method method : storageClass.getDeclaredMethods()) {
            if (!methodName.equals(method.getName()) || method.getParameterTypes().length == 0) {
                continue;
            }
            Class<?> firstParam = method.getParameterTypes()[0];
            if (!isCandidateClass(monitorContext, firstParam, monitorContext.getMessageInfoCandidates())) {
                continue;
            }
            intercept(xposed, method, chain -> {
                Object result = chain.proceed();
                if (result instanceof Long && ((Long) result) >= 0L) {
                    emitStorageMessage(monitorContext, "消息新增", chain.getArg(0));
                }
                return result;
            });
            count++;
        }
        return count;
    }

    private void hookStorageInsertHelper(XposedInterface xposed, MonitorContext monitorContext) {
        try {
            ClassLoader classLoader = monitorContext.getClassLoader();
            Class<?> addMsgClass = classLoader.loadClass(HookTargets.ADD_MSG);
            Class<?> helperClass = loadFirstClass(monitorContext,
                monitorContext.getMessageStorageInsertHelperCandidates());
            if (helperClass == null) {
                monitorContext.log("Storage helper hook skipped: helper class candidates not found");
                return;
            }
            Method method = findTwoArgMethod(monitorContext, helperClass, "n",
                monitorContext.getMessageInfoCandidates(), addMsgClass);
            if (method == null) {
                monitorContext.log("Storage helper hook skipped: no " + helperClass.getName()
                    + ".n(message candidate, " + addMsgClass.getName() + ") compatible method");
                return;
            }
            intercept(xposed, method, chain -> {
                Object result = chain.proceed();
                emitStorageMessage(monitorContext, "消息入库", chain.getArg(0));
                return result;
            });
            monitorContext.log("Hooked " + helperClass.getName() + ".n("
                + method.getParameterTypes()[0].getName() + ", " + addMsgClass.getName() + ")");
        } catch (Throwable t) {
            monitorContext.log("Failed to hook storage helper: " + t.getMessage());
        }
    }

    private void hookStorageDispatcher(XposedInterface xposed, MonitorContext monitorContext) {
        try {
            ClassLoader classLoader = monitorContext.getClassLoader();
            Class<?> msgClass = loadFirstClass(monitorContext, monitorContext.getMessageInfoCandidates());
            if (msgClass == null) {
                monitorContext.log("Storage dispatcher hook skipped: message class candidates not found");
                return;
            }
            Class<?> addMsgClass = classLoader.loadClass(HookTargets.ADD_MSG);
            Class<?> t9Class = classLoader.loadClass(HookTargets.STORAGE_DISPATCHER);

            Method nMethod = findTwoArgMethod(monitorContext, t9Class, "n",
                monitorContext.getMessageInfoCandidates(), addMsgClass);
            if (nMethod == null) {
                monitorContext.log("Storage dispatcher hook skipped: no compatible xv0.t9.n method");
                return;
            }
            intercept(xposed, nMethod, chain -> {
                Object result = chain.proceed();
                emitStorageMessage(monitorContext, "消息入库", chain.getArg(0));
                return result;
            });
            monitorContext.log("Hooked xv0.t9.n");
        } catch (Throwable t) {
            monitorContext.log("Failed to hook xv0.t9.n: " + t.getMessage());
        }
    }

    private void hookMessageDispatcher(XposedInterface xposed, MonitorContext monitorContext) {
        try {
            ClassLoader classLoader = monitorContext.getClassLoader();
            Class<?> addMsgClass = classLoader.loadClass(HookTargets.ADD_MSG);
            Class<?> wcClass = classLoader.loadClass(HookTargets.MESSAGE_DISPATCHER);

            Method jMethod = wcClass.getDeclaredMethod("j", addMsgClass);
            intercept(xposed, jMethod, chain -> {
                Object result = chain.proceed();
                emitStorageMessage(monitorContext, "消息分发", chain.getArg(0));
                return result;
            });
            monitorContext.log("Hooked xv0.wc.j");
        } catch (Throwable t) {
            monitorContext.log("Failed to hook xv0.wc.j: " + t.getMessage());
        }
    }

    private void hookPlaintextGetters(XposedInterface xposed, MonitorContext monitorContext) {
        monitorContext.log("Plaintext getter hooks disabled (field read used instead)");
    }

    private void emitStorageMessage(MonitorContext monitorContext, String source, Object msgInfo) {
        if (!monitorContext.isMonitorEnabled() || msgInfo == null) return;

        String talker = monitorContext.readStringField(msgInfo, "field_talker");
        if (talker.isEmpty()) talker = monitorContext.extractMethodValue(msgInfo, "P0");
        if (talker.isEmpty()) talker = monitorContext.extractMethodValue(msgInfo, "getTalker");
        if (talker.isEmpty()) talker = monitorContext.extractMethodValue(msgInfo, "E0");
        if (talker.isEmpty()) talker = monitorContext.extractMethodValue(msgInfo, "L0");

        String displayName = extractDisplayName(monitorContext, msgInfo);
        if (!displayName.isEmpty()) {
            monitorContext.rememberTalkerName(talker, displayName);
        } else {
            displayName = monitorContext.getTalkerDisplayName(talker);
        }
        monitorContext.log("Message talker=" + monitorContext.trimValue(talker)
            + " displayName=" + monitorContext.trimValue(displayName)
            + " source=" + source);

        String content = monitorContext.readStringField(msgInfo, "field_content");
        if (content.isEmpty()) content = monitorContext.extractMethodValue(msgInfo, "j");
        if (content.isEmpty()) content = monitorContext.extractMethodValue(msgInfo, "getContent");
        if (content.isEmpty()) content = monitorContext.extractMethodValue(msgInfo, "S1");
        if (content.isEmpty()) content = monitorContext.extractMethodValue(msgInfo, "W0");

        String type = monitorContext.extractMethodValue(msgInfo, "getType");
        String msgId = monitorContext.extractMethodValue(msgInfo, "getMsgId");
        if (msgId.isEmpty()) msgId = monitorContext.extractMethodValue(msgInfo, "v0");
        if (msgId.isEmpty()) msgId = monitorContext.extractMethodValue(msgInfo, "T1");
        if (talker.isEmpty() || (content.isEmpty() && "0".equals(type))) return;

        String namePart = displayName.isEmpty()
            ? "talker=" + monitorContext.trimValue(talker)
            : "displayName=" + monitorContext.trimValue(displayName) + " | talker=" + monitorContext.trimValue(talker);
        String details = source + " | " + namePart + " | type=" + type
            + " | msgId=" + msgId + " | content=" + monitorContext.trimValue(content);
        String messageType = monitorContext.classifyMessage(details);
        String fingerprint = messageType + "|" + details;

        if (monitorContext.shouldEmit(fingerprint)) {
            monitorContext.logMessage(messageType, details);
        }
    }

    private String extractDisplayName(MonitorContext monitorContext, Object msgInfo) {
        String[] fieldNames = new String[]{
            "field_displayName", "field_nickname", "field_remark", "field_conRemark", "field_digestUser"
        };
        for (String fieldName : fieldNames) {
            String value = monitorContext.readStringField(msgInfo, fieldName);
            if (!value.isEmpty()) {
                return value;
            }
        }

        String[] methodNames = new String[]{
            "getDisplayName", "getNickname", "getRemark", "getDisplayNickName", "getDigestUser"
        };
        for (String methodName : methodNames) {
            String value = monitorContext.extractMethodValue(msgInfo, methodName);
            if (!value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private Class<?> loadFirstClass(MonitorContext monitorContext, String[] classNames) {
        ClassLoader classLoader = monitorContext.getClassLoader();
        if (classLoader == null || classNames == null) {
            return null;
        }
        for (String className : classNames) {
            try {
                return classLoader.loadClass(className);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private Method findTwoArgMethod(MonitorContext monitorContext, Class<?> targetClass, String methodName,
                                    String[] firstClassNames, Class<?> secondClass) {
        if (targetClass == null || firstClassNames == null || secondClass == null) {
            return null;
        }
        for (Method method : targetClass.getDeclaredMethods()) {
            if (!methodName.equals(method.getName()) || method.getParameterTypes().length != 2) {
                continue;
            }
            Class<?>[] parameterTypes = method.getParameterTypes();
            if (isCandidateClass(monitorContext, parameterTypes[0], firstClassNames)
                && isCompatible(parameterTypes[1], secondClass)) {
                method.setAccessible(true);
                return method;
            }
        }
        return null;
    }

    private boolean isCandidateClass(MonitorContext monitorContext, Class<?> actualType, String[] classNames) {
        if (actualType == null || classNames == null) {
            return false;
        }
        ClassLoader classLoader = monitorContext.getClassLoader();
        for (String className : classNames) {
            if (actualType.getName().equals(className)) {
                return true;
            }
            if (classLoader == null) {
                continue;
            }
            try {
                Class<?> candidateClass = classLoader.loadClass(className);
                if (isCompatible(actualType, candidateClass)) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private boolean isCompatible(Class<?> actualType, Class<?> expectedType) {
        return actualType.isAssignableFrom(expectedType) || expectedType.isAssignableFrom(actualType);
    }

}
