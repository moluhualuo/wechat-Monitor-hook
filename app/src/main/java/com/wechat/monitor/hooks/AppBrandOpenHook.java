package com.wechat.monitor.hooks;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import com.wechat.monitor.core.HookInstaller;
import com.wechat.monitor.core.MonitorContext;
import com.wechat.monitor.model.HookTargets;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import io.github.libxposed.api.XposedInterface;

public final class AppBrandOpenHook implements HookInstaller {
    @Override
    public void install(XposedInterface xposed, MonitorContext monitorContext) {
        try {
            Class<?> appBrandUiClass = monitorContext.getClassLoader().loadClass(HookTargets.APP_BRAND_UI);
            hookOnCreate(xposed, monitorContext, appBrandUiClass);
            hookOnNewIntent(xposed, monitorContext, appBrandUiClass);
            hookOnResume(xposed, monitorContext, appBrandUiClass);
            monitorContext.log("Hooked AppBrand open events availableSlots=" + availableSlots(monitorContext));
        } catch (Throwable t) {
            monitorContext.log("Failed to hook AppBrand open events: " + t.getMessage());
        }
    }

    private String availableSlots(MonitorContext monitorContext) {
        StringBuilder slots = new StringBuilder();
        for (String className : HookTargets.APP_BRAND_UI_SLOTS) {
            try {
                monitorContext.getClassLoader().loadClass(className);
                if (slots.length() > 0) {
                    slots.append(",");
                }
                slots.append(className.substring(className.lastIndexOf('.') + 1));
            } catch (Throwable ignored) {
            }
        }
        return slots.length() == 0 ? "none" : slots.toString();
    }

    private void hookOnCreate(XposedInterface xposed, MonitorContext monitorContext, Class<?> appBrandUiClass)
        throws NoSuchMethodException {
        Method method = appBrandUiClass.getDeclaredMethod("onCreate", Bundle.class);
        intercept(xposed, method, chain -> {
            Object result = chain.proceed();
            logAppBrandIntent(monitorContext, "打开", chain.getThisObject(), currentIntent(chain.getThisObject()));
            scheduleUiSnapshot(monitorContext, "打开UI", chain.getThisObject());
            return result;
        });
    }

    private void hookOnNewIntent(XposedInterface xposed, MonitorContext monitorContext, Class<?> appBrandUiClass)
        throws NoSuchMethodException {
        Method method = appBrandUiClass.getDeclaredMethod("onNewIntent", Intent.class);
        intercept(xposed, method, chain -> {
            Object result = chain.proceed();
            Object arg = chain.getArg(0);
            Intent intent = arg instanceof Intent ? (Intent) arg : currentIntent(chain.getThisObject());
            logAppBrandIntent(monitorContext, "重新打开", chain.getThisObject(), intent);
            scheduleUiSnapshot(monitorContext, "重新打开UI", chain.getThisObject());
            return result;
        });
    }

    private void hookOnResume(XposedInterface xposed, MonitorContext monitorContext, Class<?> appBrandUiClass)
        throws NoSuchMethodException {
        Method method = appBrandUiClass.getDeclaredMethod("onResume");
        intercept(xposed, method, chain -> {
            Object result = chain.proceed();
            logAppBrandIntent(monitorContext, "恢复", chain.getThisObject(), currentIntent(chain.getThisObject()));
            scheduleUiSnapshot(monitorContext, "恢复UI", chain.getThisObject());
            return result;
        });
    }

    private Intent currentIntent(Object activityObj) {
        if (activityObj instanceof Activity) {
            return ((Activity) activityObj).getIntent();
        }
        return null;
    }

    private void logAppBrandIntent(MonitorContext monitorContext, String action, Object activityObj, Intent intent) {
        String activityName = activityObj == null ? "" : activityObj.getClass().getName();
        String appId = getStringExtra(intent, "key_app_id");
        String username = getStringExtra(intent, "key_username");
        String path = firstNonEmpty(
            getStringExtra(intent, "key_path"),
            getStringExtra(intent, "key_appbrand_path"),
            getStringExtra(intent, "key_launch_path"));
        String scene = firstNonEmpty(
            getStringExtra(intent, "key_scene"),
            getIntExtra(intent, "key_scene"));
        String versionType = firstNonEmpty(
            getStringExtra(intent, "key_version_type"),
            getIntExtra(intent, "key_version_type"));
        String remoteDebug = getBooleanExtra(intent, "key_remote_debug");
        Object initConfig = readInitConfig(activityObj);
        String fingerprint = "appbrand|" + action + "|" + activityName + "|" + appId + "|" + username + "|"
            + path + "|" + scene + "|" + versionType;
        if (!monitorContext.shouldEmit(fingerprint)) {
            return;
        }

        StringBuilder details = new StringBuilder();
        details.append(action)
            .append(" activity=").append(monitorContext.trimValue(activityName))
            .append(" appId=").append(monitorContext.trimValue(appId))
            .append(" username=").append(monitorContext.trimValue(username))
            .append(" path=").append(monitorContext.trimValue(path))
            .append(" scene=").append(monitorContext.trimValue(scene))
            .append(" versionType=").append(monitorContext.trimValue(versionType))
            .append(" remoteDebug=").append(monitorContext.trimValue(remoteDebug))
            .append(" config={").append(configSummary(monitorContext, initConfig)).append("}")
            .append(" intentExtras={").append(intentExtrasSummary(monitorContext, intent)).append("}");
        monitorContext.logMessage("小程序", details.toString());
    }

    private Object readInitConfig(Object activityObj) {
        if (activityObj == null) {
            return null;
        }
        try {
            Method method = activityObj.getClass().getMethod("y7");
            method.setAccessible(true);
            return method.invoke(activityObj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String configSummary(MonitorContext monitorContext, Object initConfig) {
        if (initConfig == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        appendPart(monitorContext, parts, "appId", readFieldValue(initConfig, "d"));
        appendPart(monitorContext, parts, "brandName", readFieldValue(initConfig, "e"));
        appendPart(monitorContext, parts, "debugType", readFieldValue(initConfig, "g"));
        appendPart(monitorContext, parts, "orientation", readFieldValue(initConfig, "h"));
        appendPart(monitorContext, parts, "enterPath", readFieldValue(initConfig, "i"));
        appendPart(monitorContext, parts, "username", readFieldValue(initConfig, "x"));
        appendPart(monitorContext, parts, "shareName", readFieldValue(initConfig, "B"));
        appendPart(monitorContext, parts, "shareKey", readFieldValue(initConfig, "C"));
        appendPart(monitorContext, parts, "appVersion", readFieldValue(initConfig, "L"));
        appendPart(monitorContext, parts, "extInfo", readFieldValue(initConfig, "F"));
        appendPart(monitorContext, parts, "wsEndpoint", readFieldValue(initConfig, "H"));
        appendPart(monitorContext, parts, "b2", readFieldValue(initConfig, "b2"));
        appendPart(monitorContext, parts, "c2", readFieldValue(initConfig, "c2"));
        appendPart(monitorContext, parts, "x2", readFieldValue(initConfig, "x2"));
        appendPart(monitorContext, parts, "y2", readFieldValue(initConfig, "y2"));
        appendPart(monitorContext, parts, "toString", String.valueOf(initConfig));
        return String.join(" | ", parts);
    }

    private String readFieldValue(Object target, String fieldName) {
        Class<?> clazz = target == null ? null : target.getClass();
        while (clazz != null) {
            try {
                Field field = clazz.getDeclaredField(fieldName);
                field.setAccessible(true);
                Object value = field.get(target);
                return value == null ? "" : String.valueOf(value);
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            } catch (Throwable ignored) {
                return "";
            }
        }
        return "";
    }

    private void appendPart(MonitorContext monitorContext, List<String> parts, String key, String value) {
        String normalized = monitorContext.trimValue(value);
        if (!normalized.isEmpty()) {
            parts.add(key + "=" + normalized);
        }
    }

    private String intentExtrasSummary(MonitorContext monitorContext, Intent intent) {
        if (intent == null) {
            return "";
        }
        try {
            Bundle extras = intent.getExtras();
            if (extras == null || extras.isEmpty()) {
                return "";
            }
            Set<String> keys = extras.keySet();
            List<String> parts = new ArrayList<>();
            for (String key : keys) {
                Object value;
                try {
                    value = extras.get(key);
                } catch (Throwable t) {
                    value = "<unreadable>";
                }
                appendPart(monitorContext, parts, key, value == null ? "" : String.valueOf(value));
                if (parts.size() >= 24) {
                    parts.add("...");
                    break;
                }
            }
            return String.join(", ", parts);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private void scheduleUiSnapshot(MonitorContext monitorContext, String action, Object activityObj) {
        if (!(activityObj instanceof Activity)) {
            return;
        }
        Activity activity = (Activity) activityObj;
        new Handler(Looper.getMainLooper()).postDelayed(() -> logUiSnapshot(monitorContext, action, activity), 300L);
    }

    private void logUiSnapshot(MonitorContext monitorContext, String action, Activity activity) {
        try {
            String activityName = activity.getClass().getName();
            String title = activity.getTitle() == null ? "" : String.valueOf(activity.getTitle());
            View decorView = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            String decor = decorView == null ? "" : decorView.getClass().getName()
                + "#" + decorView.getWidth() + "x" + decorView.getHeight();
            List<String> textViews = decorView == null
                ? new ArrayList<>()
                : monitorContext.snapshotTextViews(decorView, 20);
            Object initConfig = readInitConfig(activity);
            String fingerprint = "appbrand-ui|" + action + "|" + activityName + "|" + title + "|"
                + textViews.toString();
            if (!monitorContext.shouldEmit(fingerprint)) {
                return;
            }
            monitorContext.logMessage("小程序UI", action
                + " activity=" + monitorContext.trimValue(activityName)
                + " title=" + monitorContext.trimValue(title)
                + " decor=" + monitorContext.trimValue(decor)
                + " config={" + configSummary(monitorContext, initConfig) + "}"
                + " textViews=" + textViews);
        } catch (Throwable t) {
            monitorContext.log("AppBrand UI snapshot failed: " + t.getMessage());
        }
    }

    private String getStringExtra(Intent intent, String key) {
        if (intent == null) {
            return "";
        }
        try {
            String value = intent.getStringExtra(key);
            return value == null ? "" : value;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private String getIntExtra(Intent intent, String key) {
        if (intent == null || !intent.hasExtra(key)) {
            return "";
        }
        try {
            return String.valueOf(intent.getIntExtra(key, 0));
        } catch (Throwable ignored) {
            return "";
        }
    }

    private String getBooleanExtra(Intent intent, String key) {
        if (intent == null || !intent.hasExtra(key)) {
            return "";
        }
        try {
            return String.valueOf(intent.getBooleanExtra(key, false));
        } catch (Throwable ignored) {
            return "";
        }
    }

    private String firstNonEmpty(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value;
            }
        }
        return "";
    }
}
