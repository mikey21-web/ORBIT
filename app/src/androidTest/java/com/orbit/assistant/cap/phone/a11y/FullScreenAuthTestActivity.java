package com.orbit.assistant.cap.phone.a11y;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * \u6574\u5c4f\u7684\u767b\u5f55/\u9a8c\u8bc1\u9875:\u6ca1\u6709\u5bf9\u8bdd\u6846\u4e3b\u9898\u3001\u6ca1\u6709\u5bc6\u7801\u6846\u3001\u4e5f\u6ca1\u5e26 excludeFromRecents,
 * \u5f62\u72b6\u4e0a\u548c\u666e\u901a App \u9875\u9762\u4e00\u6837\u3002\u53ea\u6709\u300c\u5b83\u6240\u5728\u7684\u5305\u662f\u6ca1\u6709\u684c\u9762\u56fe\u6807\u7684\u8d26\u53f7\u8ba4\u8bc1\u5668\u300d\u8fd9\u4e00\u6761\u80fd\u8ba4\u51fa\u5b83\u8981\u7528\u6237\u4eb2\u624b\u5904\u7406\u3002
 */
public class FullScreenAuthTestActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Sign in to continue");
        title.setTextSize(22f);
        root.addView(title);

        TextView body = new TextView(this);
        body.setText("This account page needs you to confirm on this phone.");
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
