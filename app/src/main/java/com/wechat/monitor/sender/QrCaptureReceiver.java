package com.wechat.monitor.sender;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

import com.wechat.monitor.core.MonitorContext;
import com.wechat.monitor.model.HookTargets;

import java.lang.reflect.Method;

/**
 * Active QR capture command.
 * Author: HuaLuo. MIT License.
 */
public final class QrCaptureReceiver extends BroadcastReceiver {

    public static final String ACTION_CAPTURE_QR = "com.wechat.monitor.ACTION_QR_CAPTURE";
    public static final String EXTRA_TARGET = "target";
    public static final String TARGET_COLLECT = "collect";
    public static final String TARGET_REWARD = "reward";

    private static final int FLAG_RECEIVER_EXPORTED = 0x2;

    private final MonitorContext monitorContext;

    public QrCaptureReceiver(MonitorContext monitorContext) {
        this.monitorContext = monitorContext;
    }

    public static boolean register(MonitorContext ctx) {
        Context androidContext = ctx.getAndroidContext();
        if (androidContext == null) {
            ctx.log("QrCaptureReceiver register failed: androidContext is null");
            return false;
        }
        IntentFilter filter = new IntentFilter(ACTION_CAPTURE_QR);
        QrCaptureReceiver receiver = new QrCaptureReceiver(ctx);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                Method method = Context.class.getMethod("registerReceiver",
                    BroadcastReceiver.class, IntentFilter.class, int.class);
                method.invoke(androidContext, receiver, filter, FLAG_RECEIVER_EXPORTED);
            } else {
                androidContext.registerReceiver(receiver, filter);
            }
            ctx.log("QrCaptureReceiver registered action=" + ACTION_CAPTURE_QR);
            return true;
        } catch (Throwable t) {
            ctx.log("QrCaptureReceiver register failed: " + t.getClass().getSimpleName() + " " + t.getMessage());
            return false;
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_CAPTURE_QR.equals(intent.getAction())) {
            return;
        }
        String target = intent.getStringExtra(EXTRA_TARGET);
        if (target == null || target.isEmpty()) {
            target = TARGET_COLLECT;
        }
        monitorContext.logMessage("二维码捕获",
            "received action=" + ACTION_CAPTURE_QR + " | target=" + target);
        if (TARGET_COLLECT.equals(target)) {
            openQrPage(context, HookTargets.WALLET_COLLECT_QR_CODE_UI, "collect");
            return;
        }
        if (TARGET_REWARD.equals(target)) {
            openQrPage(context, HookTargets.QR_REWARD_MAIN_UI, "reward");
            return;
        }
        monitorContext.logMessage("二维码捕获", "unsupported target=" + target);
    }

    private void openQrPage(Context receiverContext, String activityClassName, String target) {
        Context context = monitorContext.getAndroidContext() != null
            ? monitorContext.getAndroidContext()
            : receiverContext;
        try {
            Intent pageIntent = new Intent();
            pageIntent.setClassName(HookTargets.WECHAT_PACKAGE, activityClassName);
            pageIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(pageIntent);
            monitorContext.logMessage("二维码捕获",
                "open qr page | target=" + target + " | activity=" + activityClassName);
        } catch (Throwable t) {
            monitorContext.logMessage("二维码捕获",
                "open qr page failed | target=" + target
                    + " | error=" + t.getClass().getSimpleName() + " " + t.getMessage());
        }
    }
}
