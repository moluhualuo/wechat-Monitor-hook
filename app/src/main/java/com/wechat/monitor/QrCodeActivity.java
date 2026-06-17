package com.wechat.monitor;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class QrCodeActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackgroundColor(Color.WHITE);
        container.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView title = new TextView(this);
        title.setText("二维码管理");
        title.setTextSize(20);
        title.setTextColor(Color.BLACK);
        container.addView(title);

        addButton(container, "保存收款码", v -> {
            Toast.makeText(this, "功能开发中", Toast.LENGTH_SHORT).show();
        });

        addButton(container, "保存赞赏码", v -> {
            Toast.makeText(this, "功能开发中", Toast.LENGTH_SHORT).show();
        });

        setContentView(container);
    }

    private void addButton(LinearLayout parent, String text, android.view.View.OnClickListener listener) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setBackgroundColor(Color.parseColor("#07C160"));
        btn.setTextColor(Color.WHITE);
        btn.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(12), 0, 0);
        btn.setLayoutParams(lp);
        parent.addView(btn);
    }

    private int dp(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }
}
