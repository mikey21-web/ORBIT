package com.orbit.assistant.cap.phone.a11y;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * \u5bf9\u8bdd\u6846\u6837\u5f0f\u7684\u9875\u9762:\u4ece\u540e\u53f0\u670d\u52a1\u6253\u5f00\u65f6\u843d\u5728\u7528\u6237\u4e3b\u5c4f,\u7528\u6765\u91cd\u73b0\u767b\u5f55\u9a8c\u8bc1\u3001\u8d26\u53f7\u786e\u8ba4\u4e00\u7c7b\u9700\u8981\u7528\u6237\u70b9\u786e\u8ba4\u7684\u5f39\u7a97\u3002
 * \u6d4b\u8bd5 APK \u7684\u9875\u9762\u8fd0\u884c\u5728\u6d4b\u8bd5\u5305\u81ea\u5df1\u7684\u8fdb\u7a0b\u91cc\u3001\u4e0d\u5e26 Kotlin \u6807\u51c6\u5e93,\u6240\u4ee5\u7528 Java \u5199\u3002
 */
public class DialogSpillTestActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Verify it's you");
        title.setTextSize(22f);
        root.addView(title);

        TextView body = new TextView(this);
        body.setText("Are you trying to sign in? Tap Confirm on this phone to continue.");
        body.setTextSize(16f);
        body.setPadding(0, pad / 2, 0, pad / 2);
        root.addView(body);

        Button confirm = new Button(this);
        confirm.setText("Confirm");
        confirm.setOnClickListener(v -> finish());
        root.addView(confirm);

        setContentView(root);
    }
}
