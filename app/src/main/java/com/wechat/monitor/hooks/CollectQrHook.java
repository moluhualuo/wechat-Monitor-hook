package com.wechat.monitor.hooks;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import com.wechat.monitor.core.HookInstaller;
import com.wechat.monitor.core.MonitorContext;
import com.wechat.monitor.model.HookTargets;
import com.wechat.monitor.qr.QrCacheStore;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.libxposed.api.XposedInterface;

/**
 * WeChat collect QR page observer.
 * Author: 花落. MIT License.
 */
public final class CollectQrHook implements HookInstaller {
    private static final String TYPE_COLLECT_QR = "收款码";
    private static final String TYPE_REWARD_QR = "赞赏码";
    private static final String TYPE_COLLECT_PAY = "收款到账";
    private static final String QR_DIR_NAME = "Documents/WeChatMonitor/qrcodes";
    private static final SimpleDateFormat QR_FILE_TIME =
        new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.ROOT);

    private String lastSavedCollectQr = "";
    private long lastSavedCollectQrAt = 0L;
    private String lastSavedRewardImage = "";
    private long lastSavedRewardImageAt = 0L;

    @Override
    public void install(XposedInterface xposed, MonitorContext monitorContext) {
        hookWalletCollectQrCodeUi(xposed, monitorContext);
        hookQrRewardMainUi(xposed, monitorContext);
    }

    private void hookWalletCollectQrCodeUi(XposedInterface xposed, MonitorContext monitorContext) {
        try {
            Class<?> uiClass = monitorContext.getClassLoader().loadClass(HookTargets.WALLET_COLLECT_QR_CODE_UI);
            int count = 0;
            count += hookWalletLifecycle(xposed, monitorContext, uiClass);
            count += hookWalletSetMoneyResult(xposed, monitorContext, uiClass);
            count += hookWalletQrBitmap(xposed, monitorContext, uiClass);
            count += hookWalletSaveQr(xposed, monitorContext, uiClass);
            count += hookWalletPayerMessage(xposed, monitorContext, uiClass);
            monitorContext.log("Hooked WalletCollectQrCodeUI methods=" + count);
        } catch (Throwable t) {
            monitorContext.log("Failed to hook WalletCollectQrCodeUI: " + t.getMessage());
        }
    }

    private int hookWalletLifecycle(XposedInterface xposed, MonitorContext monitorContext, Class<?> uiClass) {
        int count = 0;
        count += hookMethod(xposed, uiClass, "onCreate", method -> {
            Class<?>[] types = method.getParameterTypes();
            return types.length == 1 && Bundle.class.isAssignableFrom(types[0]);
        }, chain -> {
            Object result = chain.proceed();
            emitWalletState(monitorContext, "WalletCollectQrCodeUI.onCreate", chain.getThisObject());
            return result;
        });
        count += hookMethod(xposed, uiClass, "onResume", method -> method.getParameterTypes().length == 0, chain -> {
            Object result = chain.proceed();
            emitWalletState(monitorContext, "WalletCollectQrCodeUI.onResume", chain.getThisObject());
            return result;
        });
        return count;
    }

    private int hookWalletSetMoneyResult(XposedInterface xposed, MonitorContext monitorContext, Class<?> uiClass) {
        return hookMethod(xposed, uiClass, "h8", method -> {
            Class<?>[] types = method.getParameterTypes();
            return types.length == 1 && Intent.class.isAssignableFrom(types[0]);
        }, chain -> {
            Object result = chain.proceed();
            Object arg = chain.getArg(0);
            if (arg instanceof Intent) {
                emitSetMoneyIntent(monitorContext, (Intent) arg, chain.getThisObject());
            } else {
                emitWalletState(monitorContext, "WalletCollectQrCodeUI.h8", chain.getThisObject());
            }
            return result;
        });
    }

    private int hookWalletQrBitmap(XposedInterface xposed, MonitorContext monitorContext, Class<?> uiClass) {
        return hookMethod(xposed, uiClass, "E7", method -> {
            Class<?>[] types = method.getParameterTypes();
            return types.length == 4 && types[0] == int.class && types[1] == String.class
                && types[2] == String.class && types[3] == int.class;
        }, chain -> {
            Object result = chain.proceed();
            String qr = monitorContext.trimValue(String.valueOf(chain.getArg(1)));
            String collectType = String.valueOf(chain.getArg(0));
            String renderType = String.valueOf(chain.getArg(3));
            String details = "source=WalletCollectQrCodeUI.E7"
                + " | collectType=" + collectType
                + " | qr=" + qr
                + " | profile=" + monitorContext.trimValue(String.valueOf(chain.getArg(2)))
                + " | renderType=" + renderType
                + " | bitmap=" + (result == null ? "null" : result.getClass().getName());
            emitDeduped(monitorContext, TYPE_COLLECT_QR, details);
            saveCollectQrBitmap(monitorContext, result, qr, collectType, renderType);
            return result;
        });
    }

    private void saveCollectQrBitmap(MonitorContext monitorContext, Object bitmapObject,
                                     String qr, String collectType, String renderType) {
        if (!(bitmapObject instanceof Bitmap)) {
            return;
        }
        String normalizedQr = monitorContext.trimValue(qr);
        if (normalizedQr.isEmpty() || "null".equals(normalizedQr) || !shouldSaveCollectQr(normalizedQr)) {
            return;
        }
        File root = Environment.getExternalStorageDirectory();
        if (root == null) {
            monitorContext.logMessage(TYPE_COLLECT_QR, "save collect qr failed | externalStorage=null");
            return;
        }
        File dir = new File(root, QR_DIR_NAME);
        if (!dir.exists() && !dir.mkdirs()) {
            monitorContext.logMessage(TYPE_COLLECT_QR, "save collect qr failed | mkdir=" + dir.getAbsolutePath());
            return;
        }

        String timestamp = QR_FILE_TIME.format(new Date());
        String filePrefix = "collect_" + timestamp + "_type" + sanitizeFilePart(collectType);
        File pngFile = new File(dir, filePrefix + ".png");
        File metaFile = new File(dir, filePrefix + ".txt");
        try (FileOutputStream out = new FileOutputStream(pngFile)) {
            ((Bitmap) bitmapObject).compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Throwable t) {
            monitorContext.logMessage(TYPE_COLLECT_QR,
                "save collect qr png failed | path=" + pngFile.getAbsolutePath()
                    + " | error=" + t.getClass().getSimpleName() + " " + t.getMessage());
            return;
        }
        String cachePath = QrCacheStore.updateCollectCache(
            (Bitmap) bitmapObject, normalizedQr, collectType, renderType);

        String meta = "type=collect\n"
            + "createdAt=" + timestamp + "\n"
            + "collectType=" + collectType + "\n"
            + "renderType=" + renderType + "\n"
            + "qr=" + normalizedQr + "\n"
            + "png=" + pngFile.getAbsolutePath() + "\n";
        writeUtf8(metaFile, meta);
        monitorContext.logMessage(TYPE_COLLECT_QR,
            "saved collect qr | png=" + pngFile.getAbsolutePath()
                + " | meta=" + metaFile.getAbsolutePath()
                + " | cache=" + cachePath
                + " | collectType=" + collectType
                + " | renderType=" + renderType
                + " | qr=" + normalizedQr);
    }

    private synchronized boolean shouldSaveCollectQr(String qr) {
        long now = System.currentTimeMillis();
        if (qr.equals(lastSavedCollectQr) && now - lastSavedCollectQrAt < 3000L) {
            return false;
        }
        lastSavedCollectQr = qr;
        lastSavedCollectQrAt = now;
        return true;
    }

    private void writeUtf8(File file, String content) {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }

    private String sanitizeFilePart(String value) {
        if (value == null || value.isEmpty()) {
            return "unknown";
        }
        return value.replaceAll("[^0-9A-Za-z_-]", "_");
    }

    private int hookWalletSaveQr(XposedInterface xposed, MonitorContext monitorContext, Class<?> uiClass) {
        return hookMethod(xposed, uiClass, "z7", method -> {
            Class<?>[] types = method.getParameterTypes();
            return types.length == 9 && uiClass.isAssignableFrom(types[0]) && types[1] == String.class;
        }, chain -> {
            Object result = chain.proceed();
            Object ui = chain.getArg(0);
            String details = "source=WalletCollectQrCodeUI.z7"
                + " | collectType=" + String.valueOf(chain.getArg(6))
                + " | qr=" + monitorContext.trimValue(String.valueOf(chain.getArg(1)))
                + " | ext=" + monitorContext.trimValue(String.valueOf(chain.getArg(2)))
                + " | renderType=" + String.valueOf(chain.getArg(3))
                + " | " + buildWalletState(monitorContext, ui);
            emitDeduped(monitorContext, TYPE_COLLECT_QR, details);
            return result;
        });
    }

    private int hookWalletPayerMessage(XposedInterface xposed, MonitorContext monitorContext, Class<?> uiClass) {
        return hookMethod(xposed, uiClass, "W0", method -> method.getParameterTypes().length == 1, chain -> {
            Object result = chain.proceed();
            Object payerMsg = chain.getArg(0);
            String details = "source=WalletCollectQrCodeUI.W0"
                + " | msgType=" + valueOf(payerMsg, "p")
                + " | payerId=" + valueOf(payerMsg, "d")
                + " | orderId=" + valueOf(payerMsg, "e")
                + " | fee=" + valueOf(payerMsg, "f")
                + " | desc=" + monitorContext.trimValue(valueOf(payerMsg, "g"))
                + " | timestamp=" + valueOf(payerMsg, "h")
                + " | status=" + valueOf(payerMsg, "m")
                + " | extra=" + monitorContext.trimValue(joinFields(payerMsg, "n", "o", "q", "r"));
            emitDeduped(monitorContext, TYPE_COLLECT_PAY, details);
            return result;
        });
    }

    private void hookQrRewardMainUi(XposedInterface xposed, MonitorContext monitorContext) {
        try {
            Class<?> uiClass = monitorContext.getClassLoader().loadClass(HookTargets.QR_REWARD_MAIN_UI);
            int count = 0;
            count += hookMethod(xposed, uiClass, "onCreate", method -> {
                Class<?>[] types = method.getParameterTypes();
                return types.length == 1 && Bundle.class.isAssignableFrom(types[0]);
            }, chain -> {
                Object result = chain.proceed();
                emitRewardState(monitorContext, "QrRewardMainUI.onCreate", chain.getThisObject(), null);
                return result;
            });
            count += hookMethod(xposed, uiClass, "onActivityResult",
                method -> method.getParameterTypes().length == 3,
                chain -> {
                    Object result = chain.proceed();
                    emitRewardState(monitorContext, "QrRewardMainUI.onActivityResult", chain.getThisObject(), null);
                    return result;
                });
            count += hookMethod(xposed, uiClass, "onSceneEnd",
                method -> method.getParameterTypes().length == 4,
                chain -> {
                    Object result = chain.proceed();
                    emitRewardState(monitorContext, "QrRewardMainUI.onSceneEnd", chain.getThisObject(), chain.getArg(3));
                    return result;
                });
            count += hookMethod(xposed, uiClass, "y7", method -> method.getParameterTypes().length == 0,
                chain -> {
                    Object result = chain.proceed();
                    emitRewardState(monitorContext, "QrRewardMainUI.y7", chain.getThisObject(), null);
                    return result;
                });
            count += hookRewardCdnImage(xposed, monitorContext);
            monitorContext.log("Hooked QrRewardMainUI methods=" + count);
        } catch (Throwable t) {
            monitorContext.log("Failed to hook QrRewardMainUI: " + t.getMessage());
        }
    }

    private int hookRewardCdnImage(XposedInterface xposed, MonitorContext monitorContext) {
        try {
            Class<?> cdnImageViewClass = monitorContext.getClassLoader()
                .loadClass("com.tencent.mm.pluginsdk.ui.applet.CdnImageView");
            return hookMethod(xposed, cdnImageViewClass, "b", method -> {
                Class<?>[] types = method.getParameterTypes();
                return types.length == 4 && types[0] == String.class
                    && types[1] == int.class && types[2] == int.class && types[3] == int.class;
            }, chain -> {
                Object result = chain.proceed();
                if (chain.getThisObject() instanceof ImageView && isQrRewardMainUiStack()) {
                    String url = monitorContext.trimValue(String.valueOf(chain.getArg(0)));
                    String width = String.valueOf(chain.getArg(1));
                    String height = String.valueOf(chain.getArg(2));
                    scheduleRewardImageSave(monitorContext, (ImageView) chain.getThisObject(),
                        url, width, height, 0);
                }
                return result;
            });
        } catch (Throwable t) {
            monitorContext.log("Failed to hook reward CdnImageView: " + t.getMessage());
            return 0;
        }
    }

    private boolean isQrRewardMainUiStack() {
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        for (StackTraceElement item : stack) {
            if ("com.tencent.mm.plugin.collect.reward.ui.QrRewardMainUI".equals(item.getClassName())) {
                return true;
            }
        }
        return false;
    }

    private void scheduleRewardImageSave(MonitorContext monitorContext, ImageView imageView,
                                         String url, String width, String height, int attempt) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Drawable drawable = imageView.getDrawable();
            Bitmap bitmap = bitmapFromDrawable(drawable);
            if (bitmap == null) {
                if (attempt < 6) {
                    scheduleRewardImageSave(monitorContext, imageView, url, width, height, attempt + 1);
                } else {
                    monitorContext.logMessage(TYPE_REWARD_QR,
                        "save reward qr image failed | drawable=null | url=" + url);
                }
                return;
            }
            saveRewardImageBitmap(monitorContext, bitmap, url, width, height);
        }, attempt == 0 ? 800L : 1000L);
    }

    private Bitmap bitmapFromDrawable(Drawable drawable) {
        if (drawable == null) {
            return null;
        }
        if (drawable instanceof BitmapDrawable) {
            Bitmap bitmap = ((BitmapDrawable) drawable).getBitmap();
            return bitmap == null || bitmap.isRecycled() ? null : bitmap;
        }
        int width = drawable.getIntrinsicWidth();
        int height = drawable.getIntrinsicHeight();
        if (width <= 0 || height <= 0) {
            return null;
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        drawable.draw(canvas);
        return bitmap;
    }

    private void saveRewardImageBitmap(MonitorContext monitorContext, Bitmap bitmap,
                                       String url, String width, String height) {
        if (!shouldSaveRewardImage(url, bitmap.getWidth(), bitmap.getHeight())) {
            return;
        }
        try {
            File root = Environment.getExternalStorageDirectory();
            if (root == null) {
                monitorContext.logMessage(TYPE_REWARD_QR, "save reward qr image failed | externalStorage=null");
                return;
            }
            File dir = new File(root, QR_DIR_NAME);
            if (!dir.exists() && !dir.mkdirs()) {
                monitorContext.logMessage(TYPE_REWARD_QR,
                    "save reward qr image failed | mkdir=" + dir.getAbsolutePath());
                return;
            }
            String timestamp = QR_FILE_TIME.format(new Date());
            File pngFile = new File(dir, "reward_" + timestamp + ".png");
            File metaFile = new File(dir, "reward_" + timestamp + ".txt");
            try (FileOutputStream out = new FileOutputStream(pngFile)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            String cachePath = QrCacheStore.updateRewardCache(bitmap, url, width, height);
            String meta = "type=reward\n"
                + "createdAt=" + timestamp + "\n"
                + "source=CdnImageView.drawable\n"
                + "url=" + url + "\n"
                + "requestedWidth=" + width + "\n"
                + "requestedHeight=" + height + "\n"
                + "bitmapWidth=" + bitmap.getWidth() + "\n"
                + "bitmapHeight=" + bitmap.getHeight() + "\n"
                + "png=" + pngFile.getAbsolutePath() + "\n";
            writeUtf8(metaFile, meta);
            monitorContext.logMessage(TYPE_REWARD_QR,
                "saved reward qr image | png=" + pngFile.getAbsolutePath()
                    + " | meta=" + metaFile.getAbsolutePath()
                    + " | cache=" + cachePath
                    + " | url=" + monitorContext.trimValue(url)
                    + " | bitmap=" + bitmap.getWidth() + "x" + bitmap.getHeight());
        } catch (Throwable t) {
            monitorContext.logMessage(TYPE_REWARD_QR,
                "save reward qr image failed | " + t.getClass().getSimpleName() + " " + t.getMessage());
        }
    }

    private synchronized boolean shouldSaveRewardImage(String url, int width, int height) {
        String key = String.valueOf(url) + "|" + width + "x" + height;
        long now = System.currentTimeMillis();
        if (key.equals(lastSavedRewardImage) && now - lastSavedRewardImageAt < 5000L) {
            return false;
        }
        lastSavedRewardImage = key;
        lastSavedRewardImageAt = now;
        return true;
    }

    private void emitSetMoneyIntent(MonitorContext monitorContext, Intent intent, Object ui) {
        String details = "source=WalletCollectQrCodeUI.h8"
            + " | key_type=" + intent.getIntExtra("key_type", 0)
            + " | ftf_pay_url=" + monitorContext.trimValue(intent.getStringExtra("ftf_pay_url"))
            + " | ftf_fixed_fee=" + intent.getIntExtra("ftf_fixed_fee", 0)
            + " | ftf_fixed_desc=" + monitorContext.trimValue(intent.getStringExtra("ftf_fixed_desc"))
            + " | descRequired=" + intent.getBooleanExtra("ftf_fixed_desc_required", false)
            + " | placeholder=" + monitorContext.trimValue(intent.getStringExtra("ftf_fixed_desc_placeholder"))
            + " | " + buildWalletState(monitorContext, ui);
        emitDeduped(monitorContext, TYPE_COLLECT_QR, details);
    }

    private void emitWalletState(MonitorContext monitorContext, String source, Object ui) {
        String state = buildWalletState(monitorContext, ui);
        if (state.isEmpty()) {
            return;
        }
        emitDeduped(monitorContext, TYPE_COLLECT_QR, "source=" + source + " | " + state);
    }

    private String buildWalletState(MonitorContext monitorContext, Object ui) {
        if (ui == null) {
            return "";
        }
        String collectType = valueOf(ui, "d");
        Object dataModel = "2".equals(collectType) ? objectField(ui, "f") : objectField(ui, "e");
        if (dataModel == null) {
            dataModel = firstObjectField(ui, "e", "f");
        }
        String model = dataModel == objectField(ui, "f") ? "merchant" : "personal";
        return "collectType=" + collectType
            + " | model=" + model
            + " | payUrl=" + monitorContext.trimValue(valueOf(dataModel, "a"))
            + " | fixedPayUrl=" + monitorContext.trimValue(valueOf(dataModel, "i"))
            + " | savedUrl=" + monitorContext.trimValue(valueOf(dataModel, "r"))
            + " | savedFixedUrl=" + monitorContext.trimValue(valueOf(dataModel, "s"))
            + " | fee=" + valueOf(dataModel, "k")
            + " | currency=" + firstNonEmpty(valueOf(dataModel, "l"), valueOf(dataModel, "q"))
            + " | desc=" + monitorContext.trimValue(valueOf(dataModel, "m"))
            + " | descRequired=" + valueOf(dataModel, "o")
            + " | placeholder=" + monitorContext.trimValue(valueOf(dataModel, "n"))
            + " | errorLevel=" + firstNonEmpty(valueOf(dataModel, "d"), valueOf(dataModel, "p"))
            + " | renderType=" + firstNonEmpty(valueOf(dataModel, "v"), valueOf(dataModel, "t"));
    }

    private void emitRewardState(MonitorContext monitorContext, String source, Object ui, Object scene) {
        if (ui == null) {
            return;
        }
        String details = "source=" + source
            + " | photoWord=" + monitorContext.trimValue(valueOf(ui, "A"))
            + " | desc=" + monitorContext.trimValue(valueOf(ui, "B"))
            + " | guideText=" + monitorContext.trimValue(valueOf(ui, "C"))
            + " | guideUrl=" + monitorContext.trimValue(valueOf(ui, "D"))
            + " | photoUrl=" + monitorContext.trimValue(valueOf(ui, "y"))
            + " | photoUrlV2=" + monitorContext.trimValue(valueOf(ui, "z"))
            + " | username=" + monitorContext.trimValue(valueOf(ui, "I"))
            + " | photoWidth=" + valueOf(ui, "E")
            + " | iconWidth=" + valueOf(ui, "F")
            + " | firstReady=" + valueOf(ui, "H")
            + " | localPhoto=" + valueOf(ui, "x");
        if (scene != null) {
            details += " | scene=" + scene.getClass().getName() + " " + buildRewardScene(monitorContext, scene);
        }
        emitDeduped(monitorContext, TYPE_REWARD_QR, details);
    }

    private String buildRewardScene(MonitorContext monitorContext, Object scene) {
        Object response = objectField(scene, "n");
        if (response == null) {
            return joinFields(scene, "p");
        }
        return "response=" + joinFields(response, "d", "e", "f", "g", "h", "i", "m", "n", "o", "q", "r", "s", "t", "w");
    }

    private int hookMethod(XposedInterface xposed, Class<?> targetClass, String name,
                           MethodMatcher matcher, XposedInterface.Hooker hooker) {
        int count = 0;
        for (Method method : targetClass.getDeclaredMethods()) {
            if (!name.equals(method.getName()) || !matcher.matches(method)) {
                continue;
            }
            intercept(xposed, method, hooker);
            count++;
        }
        return count;
    }

    private void emitDeduped(MonitorContext monitorContext, String type, String details) {
        if (!monitorContext.isMonitorEnabled()) {
            return;
        }
        String normalized = monitorContext.trimValue(details);
        String fingerprint = type + "|" + normalized;
        if (monitorContext.shouldEmit(fingerprint)) {
            monitorContext.logMessage(type, normalized);
        }
    }

    private Object firstObjectField(Object target, String... fields) {
        for (String field : fields) {
            Object value = objectField(target, field);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private Object objectField(Object target, String fieldName) {
        if (target == null) {
            return null;
        }
        Class<?> clazz = target.getClass();
        while (clazz != null) {
            try {
                Field field = clazz.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private String valueOf(Object target, String fieldName) {
        Object value = objectField(target, fieldName);
        return value == null ? "" : String.valueOf(value);
    }

    private String joinFields(Object target, String... fieldNames) {
        List<String> parts = new ArrayList<>();
        for (String fieldName : fieldNames) {
            String value = valueOf(target, fieldName);
            if (!value.isEmpty()) {
                parts.add(fieldName + "=" + value);
            }
        }
        return String.join(", ", parts);
    }

    private String firstNonEmpty(String first, String second) {
        return first == null || first.isEmpty() ? (second == null ? "" : second) : first;
    }

    private interface MethodMatcher {
        boolean matches(Method method);
    }
}
