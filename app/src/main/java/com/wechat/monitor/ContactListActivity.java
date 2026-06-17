package com.wechat.monitor;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.wechat.monitor.core.MonitorContext;
import com.wechat.monitor.model.HookTargets;

import java.lang.reflect.Method;
import java.util.Map;

public class ContactListActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Color.parseColor("#F5F5F5"));

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(0, dp(10), 0, dp(10));

        // 标题栏
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(Color.WHITE);
        header.setPadding(dp(16), dp(16), dp(16), dp(12));

        TextView title = new TextView(this);
        title.setText("通讯录");
        title.setTextSize(20);
        title.setTextColor(Color.BLACK);
        header.addView(title);

        Button fetchBtn = new Button(this);
        fetchBtn.setText("主动获取");
        fetchBtn.setBackgroundColor(Color.parseColor("#07C160"));
        fetchBtn.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        btnLp.setMargins(0, dp(12), 0, 0);
        fetchBtn.setLayoutParams(btnLp);
        header.addView(fetchBtn);

        container.addView(header);

        // 卡片容器
        LinearLayout cardContainer = new LinearLayout(this);
        cardContainer.setOrientation(LinearLayout.VERTICAL);
        cardContainer.setPadding(dp(12), dp(10), dp(12), 0);

        fetchBtn.setOnClickListener(v -> {
            fetchBtn.setEnabled(false);
            fetchBtn.setText("获取中...");
            new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    fetchContactsFromWechat();
                    cardContainer.removeAllViews();
                    buildContactCards(cardContainer);
                    Toast.makeText(this, "获取成功", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    Toast.makeText(this, "获取失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                } finally {
                    fetchBtn.setEnabled(true);
                    fetchBtn.setText("主动获取");
                }
            });
        });

        // 初始加载
        buildContactCards(cardContainer);
        container.addView(cardContainer);
        scrollView.addView(container);
        setContentView(scrollView);
    }

    private void buildContactCards(LinearLayout parent) {
        MonitorContext ctx = MonitorContext.getInstance();
        if (ctx == null) {
            addEmptyCard(parent, "MonitorContext 未初始化");
            return;
        }

        Map<String, String> contacts = ctx.getTalkerNames();
        if (contacts.isEmpty()) {
            addEmptyCard(parent, "暂无通讯录数据\n点击上方按钮主动获取");
            return;
        }

        // 统计卡片
        addStatCard(parent, contacts.size());

        // 联系人卡片
        int index = 0;
        for (Map.Entry<String, String> entry : contacts.entrySet()) {
            addContactCard(parent, ++index, entry.getValue(), entry.getKey());
            if (index >= 200) break;
        }
    }

    private void addStatCard(LinearLayout parent, int count) {
        LinearLayout card = createCard();
        TextView tv = new TextView(this);
        tv.setText("通讯录总数: " + count);
        tv.setTextSize(16);
        tv.setTextColor(Color.parseColor("#07C160"));
        tv.setGravity(Gravity.CENTER);
        card.addView(tv);
        parent.addView(card);
    }

    private void addContactCard(LinearLayout parent, int index, String name, String wxid) {
        LinearLayout card = createCard();

        TextView nameView = new TextView(this);
        nameView.setText(index + ". " + name);
        nameView.setTextSize(16);
        nameView.setTextColor(Color.parseColor("#333333"));
        card.addView(nameView);

        TextView wxidView = new TextView(this);
        wxidView.setText(wxid);
        wxidView.setTextSize(13);
        wxidView.setTextColor(Color.parseColor("#999999"));
        wxidView.setPadding(0, dp(4), 0, 0);
        card.addView(wxidView);

        parent.addView(card);
    }

    private void addEmptyCard(LinearLayout parent, String text) {
        LinearLayout card = createCard();
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setTextColor(Color.parseColor("#999999"));
        tv.setGravity(Gravity.CENTER);
        card.addView(tv);
        parent.addView(card);
    }

    private LinearLayout createCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(Color.WHITE);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(8));
        card.setLayoutParams(lp);
        return card;
    }

    private void fetchContactsFromWechat() throws Exception {
        MonitorContext ctx = MonitorContext.getInstance();
        ClassLoader cl = ctx.getClassLoader();
        Class<?> storageClass = cl.loadClass(HookTargets.CONTACT_STORAGE);
        Object storageInstance = getContactStorageInstance(cl);
        if (storageInstance == null) throw new Exception("无法获取实例");

        for (Method m : storageClass.getDeclaredMethods()) {
            if (m.getParameterTypes().length == 0
                && java.util.List.class.isAssignableFrom(m.getReturnType())) {
                try {
                    m.setAccessible(true);
                    Object result = m.invoke(storageInstance);
                    if (result instanceof java.util.List) {
                        java.util.List<?> contacts = (java.util.List<?>) result;
                        ctx.cacheContactList(contacts);
                        return;
                    }
                } catch (Throwable ignored) {}
            }
        }
        throw new Exception("未找到查询方法");
    }

    private Object getContactStorageInstance(ClassLoader cl) {
        try {
            Class<?> accountStorageClass = cl.loadClass("com.tencent.mm.model.r");
            Method getContactStorage = accountStorageClass.getDeclaredMethod("Xp");
            getContactStorage.setAccessible(true);
            return getContactStorage.invoke(null);
        } catch (Throwable t) {
            return null;
        }
    }

    private int dp(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }
}
