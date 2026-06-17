package com.wechat.monitor;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MonitorCenterActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Color.parseColor("#F5F5F5"));

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(0, dp(10), 0, dp(10));

        addMenuItem(container, "监控设置", "管理监听开关、日志配置", SettingsActivity.class);
        addMenuItem(container, "主动发送", "发送文本消息到指定联系人", SendMessageActivity.class);
        addMenuItem(container, "通讯录", "查看微信通讯录列表", ContactListActivity.class);
        addMenuItem(container, "日志查看", "查看消息、支付、小程序日志", LogViewerActivity.class);
        addMenuItem(container, "二维码管理", "保存收款码、赞赏码", QrCodeActivity.class);
        addMenuItem(container, "关于", "模块版本信息", AboutActivity.class);

        scrollView.addView(container);
        setContentView(scrollView);
    }

    private void addMenuItem(LinearLayout parent, String title, String desc, Class<?> targetClass) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setBackgroundColor(Color.WHITE);
        item.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(1));
        item.setLayoutParams(lp);

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(16);
        titleView.setTextColor(Color.parseColor("#333333"));
        item.addView(titleView);

        TextView descView = new TextView(this);
        descView.setText(desc);
        descView.setTextSize(13);
        descView.setTextColor(Color.parseColor("#999999"));
        descView.setPadding(0, dp(4), 0, 0);
        item.addView(descView);

        item.setOnClickListener(v -> {
            Intent intent = new Intent(this, targetClass);
            startActivity(intent);
        });

        parent.addView(item);
    }

    private int dp(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }
}
