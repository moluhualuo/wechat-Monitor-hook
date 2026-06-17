package com.wechat.monitor;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

public class AboutActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackgroundColor(Color.WHITE);
        container.setPadding(dp(16), dp(16), dp(16), dp(16));

        addTextView(container, "关于 WeChatMonitor", 20, "#000000");
        addTextView(container, "版本: 1.0.0", 14, "#666666");
        addTextView(container, "基于 LSPosed 框架", 14, "#666666");
        addTextView(container, "目标微信版本: 8.0.72", 14, "#666666");
        addTextView(container, "\n作者: 花落", 14, "#999999");
        addTextView(container, "License: MIT", 14, "#999999");

        setContentView(container);
    }

    private void addTextView(LinearLayout parent, String text, int size, String color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(size);
        tv.setTextColor(Color.parseColor(color));
        tv.setPadding(0, dp(4), 0, dp(4));
        parent.addView(tv);
    }

    private int dp(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }
}
