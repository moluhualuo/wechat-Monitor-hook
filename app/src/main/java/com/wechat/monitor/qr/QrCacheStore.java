package com.wechat.monitor.qr;

import android.graphics.Bitmap;
import android.os.Environment;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Cached QR image store.
 * Author: 花落. MIT License.
 */
public final class QrCacheStore {
    private static final String QR_DIR_NAME = "Documents/WeChatMonitor/qrcodes";
    private static final String CACHE_DIR_NAME = "Documents/WeChatMonitor/qrcache";
    private static final SimpleDateFormat FILE_TIME =
        new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.ROOT);

    private QrCacheStore() {
    }

    public static String updateCollectCache(Bitmap bitmap, String qr, String collectType, String renderType) {
        if (bitmap == null || bitmap.isRecycled()) {
            return "";
        }
        File dir = ensureCacheDir();
        if (dir == null) {
            return "";
        }
        File pngFile = new File(dir, "collect_latest.png");
        File metaFile = new File(dir, "collect_latest.txt");
        try (FileOutputStream out = new FileOutputStream(pngFile)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Throwable ignored) {
            return "";
        }
        String timestamp = FILE_TIME.format(new Date());
        String meta = "type=collect\n"
            + "cachedAt=" + timestamp + "\n"
            + "qr=" + safe(qr) + "\n"
            + "collectType=" + safe(collectType) + "\n"
            + "renderType=" + safe(renderType) + "\n"
            + "bitmapWidth=" + bitmap.getWidth() + "\n"
            + "bitmapHeight=" + bitmap.getHeight() + "\n"
            + "png=" + pngFile.getAbsolutePath() + "\n";
        writeUtf8(metaFile, meta);
        return pngFile.getAbsolutePath();
    }

    public static String updateRewardCache(Bitmap bitmap, String url, String requestedWidth, String requestedHeight) {
        if (bitmap == null || bitmap.isRecycled()) {
            return "";
        }
        File dir = ensureCacheDir();
        if (dir == null) {
            return "";
        }
        File pngFile = new File(dir, "reward_latest.png");
        File metaFile = new File(dir, "reward_latest.txt");
        try (FileOutputStream out = new FileOutputStream(pngFile)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Throwable ignored) {
            return "";
        }
        String timestamp = FILE_TIME.format(new Date());
        String meta = "type=reward\n"
            + "cachedAt=" + timestamp + "\n"
            + "url=" + safe(url) + "\n"
            + "requestedWidth=" + safe(requestedWidth) + "\n"
            + "requestedHeight=" + safe(requestedHeight) + "\n"
            + "bitmapWidth=" + bitmap.getWidth() + "\n"
            + "bitmapHeight=" + bitmap.getHeight() + "\n"
            + "png=" + pngFile.getAbsolutePath() + "\n";
        writeUtf8(metaFile, meta);
        return pngFile.getAbsolutePath();
    }

    public static SaveResult saveCachedCollect() {
        File cacheDir = getCacheDir();
        File sourcePng = new File(cacheDir, "collect_latest.png");
        File sourceMeta = new File(cacheDir, "collect_latest.txt");
        if (!sourcePng.isFile()) {
            return SaveResult.missing("collect cache missing");
        }
        Map<String, String> meta = readMeta(sourceMeta);
        File qrDir = ensureQrDir();
        if (qrDir == null) {
            return SaveResult.failed("qrcode directory unavailable");
        }
        String timestamp = FILE_TIME.format(new Date());
        String collectType = sanitizeFilePart(meta.get("collectType"));
        File pngFile = new File(qrDir, "collect_cached_" + timestamp + "_type" + collectType + ".png");
        File metaFile = new File(qrDir, "collect_cached_" + timestamp + "_type" + collectType + ".txt");
        try {
            copyFile(sourcePng, pngFile);
            String outputMeta = "type=collect_cached\n"
                + "createdAt=" + timestamp + "\n"
                + "source=cache\n"
                + "cachedAt=" + safe(meta.get("cachedAt")) + "\n"
                + "collectType=" + safe(meta.get("collectType")) + "\n"
                + "renderType=" + safe(meta.get("renderType")) + "\n"
                + "qr=" + safe(meta.get("qr")) + "\n"
                + "sourcePng=" + sourcePng.getAbsolutePath() + "\n"
                + "png=" + pngFile.getAbsolutePath() + "\n";
            writeUtf8(metaFile, outputMeta);
            return SaveResult.saved(pngFile.getAbsolutePath());
        } catch (Throwable t) {
            return SaveResult.failed(t.getClass().getSimpleName() + " " + t.getMessage());
        }
    }

    public static SaveResult saveCachedReward() {
        File cacheDir = getCacheDir();
        File sourcePng = new File(cacheDir, "reward_latest.png");
        File sourceMeta = new File(cacheDir, "reward_latest.txt");
        Map<String, String> meta = readMeta(sourceMeta);
        String url = safe(meta.get("url"));
        if (!sourcePng.isFile() && url.isEmpty()) {
            return SaveResult.missing("reward cache missing");
        }
        File qrDir = ensureQrDir();
        if (qrDir == null) {
            return SaveResult.failed("qrcode directory unavailable");
        }
        String timestamp = FILE_TIME.format(new Date());
        File pngFile = new File(qrDir, "reward_cached_" + timestamp + ".png");
        File metaFile = new File(qrDir, "reward_cached_" + timestamp + ".txt");
        String source = "cache";
        try {
            if (url.startsWith("http://") || url.startsWith("https://")) {
                try {
                    downloadToFile(url, pngFile);
                    source = "url";
                } catch (Throwable ignored) {
                    if (!sourcePng.isFile()) {
                        throw new IllegalStateException(ignored);
                    }
                    copyFile(sourcePng, pngFile);
                    source = "cache";
                }
            } else {
                copyFile(sourcePng, pngFile);
            }
            String outputMeta = "type=reward_cached\n"
                + "createdAt=" + timestamp + "\n"
                + "source=" + source + "\n"
                + "cachedAt=" + safe(meta.get("cachedAt")) + "\n"
                + "url=" + url + "\n"
                + "sourcePng=" + sourcePng.getAbsolutePath() + "\n"
                + "png=" + pngFile.getAbsolutePath() + "\n";
            writeUtf8(metaFile, outputMeta);
            return SaveResult.saved(pngFile.getAbsolutePath());
        } catch (Throwable t) {
            return SaveResult.failed(t.getClass().getSimpleName() + " " + t.getMessage());
        }
    }

    private static File ensureQrDir() {
        File root = Environment.getExternalStorageDirectory();
        if (root == null) {
            return null;
        }
        File dir = new File(root, QR_DIR_NAME);
        return dir.exists() || dir.mkdirs() ? dir : null;
    }

    private static File ensureCacheDir() {
        File dir = getCacheDir();
        return dir.exists() || dir.mkdirs() ? dir : null;
    }

    private static File getCacheDir() {
        File root = Environment.getExternalStorageDirectory();
        return root == null ? new File("/sdcard/" + CACHE_DIR_NAME) : new File(root, CACHE_DIR_NAME);
    }

    private static void downloadToFile(String url, File target) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(12000);
        connection.setRequestProperty("User-Agent", "WeChatMonitor/1.0");
        int code = connection.getResponseCode();
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("http " + code);
        }
        try (InputStream input = new BufferedInputStream(connection.getInputStream());
             FileOutputStream fileOut = new FileOutputStream(target);
             BufferedOutputStream output = new BufferedOutputStream(fileOut)) {
            copy(input, output);
        } finally {
            connection.disconnect();
        }
    }

    private static void copyFile(File source, File target) throws Exception {
        try (FileInputStream fileIn = new FileInputStream(source);
             BufferedInputStream input = new BufferedInputStream(fileIn);
             FileOutputStream fileOut = new FileOutputStream(target);
             BufferedOutputStream output = new BufferedOutputStream(fileOut)) {
            copy(input, output);
        }
    }

    private static void copy(InputStream input, BufferedOutputStream output) throws Exception {
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) >= 0) {
            output.write(buffer, 0, read);
        }
        output.flush();
    }

    private static Map<String, String> readMeta(File file) {
        Map<String, String> result = new LinkedHashMap<>();
        if (file == null || !file.isFile()) {
            return result;
        }
        try (FileInputStream input = new FileInputStream(file);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                output.write(buffer, 0, read);
            }
            String text = new String(output.toByteArray(), StandardCharsets.UTF_8);
            String[] lines = text.split("\\r?\\n");
            for (String line : lines) {
                int index = line.indexOf('=');
                if (index > 0) {
                    result.put(line.substring(0, index), line.substring(index + 1));
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private static void writeUtf8(File file, String content) {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }

    private static String sanitizeFilePart(String value) {
        String text = safe(value);
        if (text.isEmpty()) {
            return "unknown";
        }
        return text.replaceAll("[^0-9A-Za-z_-]", "_");
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    public static final class SaveResult {
        public final boolean saved;
        public final boolean hasCache;
        public final String path;
        public final String message;

        private SaveResult(boolean saved, boolean hasCache, String path, String message) {
            this.saved = saved;
            this.hasCache = hasCache;
            this.path = path;
            this.message = message;
        }

        private static SaveResult saved(String path) {
            return new SaveResult(true, true, path, "");
        }

        private static SaveResult missing(String message) {
            return new SaveResult(false, false, "", message);
        }

        private static SaveResult failed(String message) {
            return new SaveResult(false, true, "", message);
        }
    }
}
