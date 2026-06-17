package com.wechat.monitor.hooks;

import com.wechat.monitor.core.HookInstaller;
import com.wechat.monitor.core.MonitorContext;
import com.wechat.monitor.model.HookTargets;

import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedInterface;

public final class ContactListHook implements HookInstaller {
    @Override
    public void install(XposedInterface xposed, MonitorContext monitorContext) {
        try {
            Class<?> storageClass = monitorContext.getClassLoader().loadClass(HookTargets.CONTACT_STORAGE);

            // Hook getContactList / z9 / getAllContacts
            for (Method m : storageClass.getDeclaredMethods()) {
                if (m.getParameterTypes().length == 0 && List.class.isAssignableFrom(m.getReturnType())) {
                    try {
                        intercept(xposed, m, chain -> {
                            Object result = chain.proceed();
                            if (result instanceof List) {
                                List<?> contacts = (List<?>) result;
                                monitorContext.cacheContactList(contacts);
                                monitorContext.log("ContactList cached: " + contacts.size() + " contacts from " + m.getName());
                            }
                            return result;
                        });
                        monitorContext.log("Hooked contact list method: " + m.getName());
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable t) {
            monitorContext.log("ContactListHook failed: " + t.getMessage());
        }
    }
}
