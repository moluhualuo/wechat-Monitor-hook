package com.wechat.monitor;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;

public class LogViewerActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Color.WHITE);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView title = new TextView(this);
        title.setText("日志查看");
        title.setTextSize(20);
        title.setTextColor(Color.BLACK);
        container.addView(title);

        TextView logContent = new TextView(this);
        logContent.setTextSize(12);
        logContent.setTextColor(Color.parseColor("#333333"));
        logContent.setPadding(0, dp(16), 0, 0);
        logContent.setText(loadRecentLogs());
        container.addView(logContent);

        scrollView.addView(container);
        setContentView(scrollView);
    }

    private String loadRecentLogs() {
        try {
            File logDir = new File("/sdcard/Documents/WeChatMonitor/logs");
            if (!logDir.exists()) {
                return "日志目录不存在";
            }
            File[] files = logDir.listFiles();
            if (files == null || files.length == 0) {
                return "暂无日志文件";
            }
            File latestLog = files[0];
            for (File f : files) {
                if (f.lastModified() > latestLog.lastModified()) {
                    latestLog = f;
                }
            }
            return "最新日志: " + latestLog.getName() + "\n路径: " + latestLog.getAbsolutePath();
        } catch (Exception e) {
            return "读取日志失败: " + e.getMessage();
        }
    }

    private int dp(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }
}
