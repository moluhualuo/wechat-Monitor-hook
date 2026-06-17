package com.wechat.monitor;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.wechat.monitor.core.MonitorContext;
import com.wechat.monitor.sender.ActiveSender;

public class SendMessageActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackgroundColor(Color.WHITE);
        container.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView title = new TextView(this);
        title.setText("主动发送消息");
        title.setTextSize(20);
        title.setTextColor(Color.BLACK);
        container.addView(title);

        TextView hint = new TextView(this);
        hint.setText("发送文本消息到指定微信号");
        hint.setTextSize(14);
        hint.setTextColor(Color.parseColor("#999999"));
        hint.setPadding(0, dp(8), 0, dp(20));
        container.addView(hint);

        EditText talkerInput = new EditText(this);
        talkerInput.setHint("接收人微信号 (wxid_xxx)");
        talkerInput.setPadding(dp(12), dp(12), dp(12), dp(12));
        talkerInput.setBackgroundColor(Color.parseColor("#F5F5F5"));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.setMargins(0, 0, 0, dp(12));
        talkerInput.setLayoutParams(lp1);
        container.addView(talkerInput);

        EditText contentInput = new EditText(this);
        contentInput.setHint("消息内容");
        contentInput.setPadding(dp(12), dp(12), dp(12), dp(12));
        contentInput.setBackgroundColor(Color.parseColor("#F5F5F5"));
        contentInput.setMinLines(3);
        contentInput.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.setMargins(0, 0, 0, dp(20));
        contentInput.setLayoutParams(lp2);
        container.addView(contentInput);

        Button sendBtn = new Button(this);
        sendBtn.setText("发送");
        sendBtn.setBackgroundColor(Color.parseColor("#07C160"));
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setOnClickListener(v -> {
            String talker = talkerInput.getText().toString().trim();
            String content = contentInput.getText().toString().trim();

            if (talker.isEmpty() || content.isEmpty()) {
                Toast.makeText(this, "请填写完整信息", Toast.LENGTH_SHORT).show();
                return;
            }

            MonitorContext ctx = MonitorContext.getInstance();
            if (ctx != null) {
                ActiveSender.sendText(ctx, talker, content, 1);
                Toast.makeText(this, "发送请求已提交", Toast.LENGTH_SHORT).show();
                finish();
            } else {
                Toast.makeText(this, "MonitorContext 未初始化", Toast.LENGTH_SHORT).show();
            }
        });
        container.addView(sendBtn);

        setContentView(container);
    }

    private int dp(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }
}
