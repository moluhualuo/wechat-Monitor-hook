package com.wechat.monitor.sender;

import android.os.Handler;
import android.os.Looper;

import com.wechat.monitor.core.MonitorContext;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * 主动发送文本消息的 Java 等价实现。
 * 对应 frida/send/frida_active_send_rpc.js 的 rpc.exports.sendtext(talker, content, type)。
 *
 * 反射调用链：
 *   8.0.72: u01.r1.a(talker) -> u01.q1.g/e/h/b
 *   8.0.70: hz0.r1.a(talker) -> hz0.q1.g/e/h/b
 *   8.0.68: px0.r1.a(talker) -> px0.q1.g/e/h/b
 *
 * 线程模型：实际反射调用切到 WeChat 主线程执行，避免在工作线程中调用 UI 相关组件。
 * 安全护栏：仅允许 type=1（普通文本），与 frida 脚本一致。
 *
 * 反射调用会重新触发 SendMessageHook 的拦截器（按 1500ms 去重），因此主动发送的链路
 * 也会被 chain 监听记录，便于自检发送是否真正落地。
 */
public final class ActiveSender {

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static volatile boolean warmed = false;
    private static volatile String q1ClassName = "";
    private static volatile String r1ClassName = "";
    private static volatile Method r1A;
    private static volatile Constructor<?> q1Constructor;
    private static volatile Method q1G;
    private static volatile Method q1E;
    private static volatile Method q1H;
    private static volatile Method q1B;

    private ActiveSender() {
    }

    public static synchronized boolean warmUp(MonitorContext ctx) {
        if (warmed) {
            return true;
        }
        if (ctx == null) {
            return false;
        }
        ClassLoader classLoader = ctx.getClassLoader();
        if (classLoader == null) {
            ctx.log("ActiveSender warmUp 失败: ClassLoader 未就绪");
            return false;
        }
        try {
            Class<?> q1 = loadFirstClass(classLoader, ctx.getQ1Candidates());
            if (q1 == null) {
                throw new ClassNotFoundException("Q1 candidates not found");
            }
            q1ClassName = q1.getName();

            Class<?> r1 = loadFirstClass(classLoader, ctx.getR1Candidates());
            if (r1 != null) {
                try {
                    r1A = r1.getDeclaredMethod("a", String.class);
                    r1A.setAccessible(true);
                    r1ClassName = r1.getName();
                } catch (Throwable ignored) {
                    r1A = null;
                    r1ClassName = "";
                }
            }

            try {
                q1Constructor = q1.getDeclaredConstructor();
                q1Constructor.setAccessible(true);
            } catch (Throwable ignored) {
                q1Constructor = null;
            }

            q1G = q1.getDeclaredMethod("g", String.class);
            q1G.setAccessible(true);

            q1E = q1.getDeclaredMethod("e", String.class);
            q1E.setAccessible(true);

            q1H = q1.getDeclaredMethod("h", int.class);
            q1H.setAccessible(true);

            q1B = q1.getDeclaredMethod("b");
            q1B.setAccessible(true);

            if (r1A == null && q1Constructor == null) {
                throw new NoSuchMethodException("no R1.a and no Q1.<init>");
            }

            warmed = true;
            ctx.log("ActiveSender 就绪 (R1=" + (r1ClassName.isEmpty() ? "<none>" : r1ClassName)
                + " Q1=" + q1ClassName
                + " Q1.g=" + q1G.getName()
                + " Q1.e=" + q1E.getName()
                + " Q1.h=" + q1H.getName()
                + " Q1.b=" + q1B.getName() + ")");
            return true;
        } catch (Throwable t) {
            warmed = false;
            ctx.log("ActiveSender warmUp 失败: " + t.getClass().getSimpleName() + " " + t.getMessage());
            return false;
        }
    }

    public static boolean isReady() {
        return warmed && (r1A != null || q1Constructor != null)
            && q1G != null && q1E != null && q1H != null && q1B != null;
    }

    /**
     * 主动发送一条文本消息。
     * 入队后立即返回，实际反射调用在 WeChat 主线程异步执行，发送过程通过
     * MonitorContext.logMessage("主动发送", ...) 与 SendMessageHook 拦截器双重记录。
     */
    public static SendResult sendText(final MonitorContext ctx,
                                      final String talker,
                                      final String content,
                                      final int type) {
        if (ctx == null) {
            return SendResult.fail("MonitorContext 为空");
        }
        if (talker == null || talker.isEmpty()) {
            return SendResult.fail("talker 不能为空");
        }
        if (content == null || content.isEmpty()) {
            return SendResult.fail("content 不能为空");
        }
        if (type != 1) {
            return SendResult.fail("仅支持文本消息 type=1, 实际=" + type);
        }
        if (!isReady() && !warmUp(ctx)) {
            return SendResult.fail("ActiveSender 未就绪 (R1/Q1 反射未缓存)");
        }

        ctx.logMessage("主动发送", "ActiveSender.sendText 入队"
            + " | talker=" + ctx.trimValue(talker)
            + " | content=" + ctx.trimValue(content)
            + " | type=" + type);

        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                doSendOnMainThread(ctx, talker, content, type);
            }
        });

        return SendResult.ok("已入队主线程发送 talker=" + talker);
    }

    private static void doSendOnMainThread(MonitorContext ctx, String talker, String content, int type) {
        try {
            Object q1 = createQ1(ctx, talker);
            if (q1 == null) {
                ctx.logMessage("主动发送", "ActiveSender 失败: Q1 创建失败 | talker=" + ctx.trimValue(talker));
                return;
            }
            q1G.invoke(q1, talker);
            ctx.logMessage("主动发送", "ActiveSender Q1.g 完成"
                + " | q1=" + q1.getClass().getName()
                + " | talker=" + ctx.trimValue(talker));

            q1E.invoke(q1, content);
            q1H.invoke(q1, type);
            ctx.logMessage("主动发送", "ActiveSender Q1.e/Q1.h 完成"
                + " | content=" + ctx.trimValue(content)
                + " | type=" + type);

            q1B.invoke(q1);
            ctx.logMessage("主动发送", "ActiveSender Q1.b 已调用"
                + " | talker=" + ctx.trimValue(talker));
        } catch (Throwable t) {
            ctx.logMessage("主动发送", "ActiveSender 反射调用异常: "
                + t.getClass().getSimpleName() + " " + t.getMessage());
            ctx.log("ActiveSender doSend 异常: " + t);
        }
    }

    private static Object createQ1(MonitorContext ctx, String talker) throws Exception {
        if (r1A != null) {
            Object q1 = r1A.invoke(null, talker);
            ctx.logMessage("主动发送", "ActiveSender R1.a 完成"
                + " | r1=" + (r1ClassName.isEmpty() ? "<unknown>" : r1ClassName)
                + " | q1=" + (q1 == null ? "null" : q1.getClass().getName())
                + " | talker=" + ctx.trimValue(talker));
            return q1;
        }
        return q1Constructor == null ? null : q1Constructor.newInstance();
    }

    private static Class<?> loadFirstClass(ClassLoader classLoader, String[] classNames) {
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
}
