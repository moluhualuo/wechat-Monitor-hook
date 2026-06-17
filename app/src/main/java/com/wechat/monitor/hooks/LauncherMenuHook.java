package com.wechat.monitor.hooks;

import android.app.Activity;
import android.content.Intent;
import android.view.Menu;
import android.view.MenuItem;

import com.wechat.monitor.core.HookInstaller;
import com.wechat.monitor.core.MonitorContext;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;

public final class LauncherMenuHook implements HookInstaller {
    private static final int CUSTOM_MENU_ID = 0x7f099999;

    @Override
    public void install(XposedInterface xposed, MonitorContext monitorContext) {
        try {
            Class<?> launcherUIClass = monitorContext.getClassLoader().loadClass("com.tencent.mm.ui.LauncherUI");
            hookOnCreateOptionsMenu(xposed, monitorContext, launcherUIClass);
            hookOnOptionsItemSelected(xposed, monitorContext, launcherUIClass);
            monitorContext.log("LauncherMenuHook installed");
        } catch (Throwable t) {
            monitorContext.log("LauncherMenuHook failed: " + t.getMessage());
        }
    }

    private void hookOnCreateOptionsMenu(XposedInterface xposed, MonitorContext monitorContext, Class<?> launcherUIClass)
        throws NoSuchMethodException {
        Method method = launcherUIClass.getDeclaredMethod("onCreateOptionsMenu", Menu.class);
        intercept(xposed, method, chain -> {
            Object result = chain.proceed();
            Menu menu = (Menu) chain.getArg(0);
            if (menu != null) {
                menu.add(0, CUSTOM_MENU_ID, 100, "监控中心");
            }
            return result;
        });
    }

    private void hookOnOptionsItemSelected(XposedInterface xposed, MonitorContext monitorContext, Class<?> launcherUIClass)
        throws NoSuchMethodException {
        Method method = launcherUIClass.getDeclaredMethod("onOptionsItemSelected", MenuItem.class);
        intercept(xposed, method, chain -> {
            MenuItem item = (MenuItem) chain.getArg(0);
            if (item != null && item.getItemId() == CUSTOM_MENU_ID) {
                Activity activity = (Activity) chain.getThisObject();
                openMonitorCenter(monitorContext, activity);
                return true;
            }
            return chain.proceed();
        });
    }

    private void openMonitorCenter(MonitorContext monitorContext, Activity activity) {
        try {
            Intent intent = new Intent();
            intent.setClassName("com.wechat.monitor", "com.wechat.monitor.MonitorCenterActivity");
            intent.putExtra("from", "launcher_menu");
            activity.startActivity(intent);
        } catch (Throwable t) {
            monitorContext.log("Open MonitorCenter failed: " + t.getMessage());
        }
    }
}
