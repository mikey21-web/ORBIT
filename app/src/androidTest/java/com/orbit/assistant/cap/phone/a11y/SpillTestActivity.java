package com.orbit.assistant.cap.phone.a11y;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;

/**
 * \u70b9\u4e00\u4e0b\u6309\u94ae,\u4ea4\u7ed9\u53e6\u4e00\u4e2a\u8fdb\u7a0b\u91cc\u7684\u670d\u52a1({@link SpillLaunchService})\u5e26 NEW_TASK \u6253\u5f00 {@link #EXTRA_TARGET} \u90a3\u4e2a App \u7684\u542f\u52a8\u9875:
 * \u548c App \u7ecf\u540e\u53f0\u7684\u8fdb\u7a0b(\u670d\u52a1\u3001SDK\u3001\u8df3\u8f6c)\u6253\u5f00\u53e6\u4e00\u4e2a App \u4e00\u6837,\u53d1\u8d77\u7684\u8fdb\u7a0b\u5728 Orbit \u7684\u5c4f\u4e0a\u6ca1\u6709\u9875\u9762,\u7cfb\u7edf\u6309\u9ed8\u8ba4\u653e\u5230\u4e3b\u5c4f\u3002
 * \u7528\u6765\u91cd\u73b0\u300c\u5f00\u5230\u7528\u6237\u4e3b\u5c4f\u4e0a\u300d\u3002(\u540c\u4e00\u8fdb\u7a0b\u91cc\u4ece\u5e94\u7528\u4e0a\u4e0b\u6587\u6253\u5f00\u65f6,\u5b89\u5353\u6309\u8fd9\u4e2a\u8fdb\u7a0b\u6700\u4e0a\u9762\u9875\u9762\u6240\u5728\u7684\u5c4f\u653e,\u4e0d\u4f1a\u5916\u6ea2\u3002)
 * \u6d4b\u8bd5 APK \u7684\u9875\u9762\u8fd0\u884c\u5728\u6d4b\u8bd5\u5305\u81ea\u5df1\u7684\u8fdb\u7a0b\u91cc\u3001\u4e0d\u5e26 Kotlin \u6807\u51c6\u5e93,\u6240\u4ee5\u7528 Java \u5199\u3002
 */
public class SpillTestActivity extends Activity {
    public static final String EXTRA_TARGET = "target";
    /** \u7ed9\u4e86\u65f6\u53e6\u52a0\u4e00\u4e2a\u6309\u94ae:\u540c\u6837\u7ecf\u540e\u53f0\u670d\u52a1\u6253\u5f00\u8fd9\u4e2a\u5bf9\u8bdd\u6846\u6837\u5f0f\u7684\u9875\u9762\u3002 */
    public static final String EXTRA_DIALOG = "dialog";
    /** \u7ed9\u4e86\u65f6\u53e6\u52a0\u4e00\u4e2a\u6309\u94ae:\u7ecf\u540e\u53f0\u670d\u52a1\u6253\u5f00\u8fd9\u4e2a\u6574\u5c4f\u7684\u8d26\u53f7\u767b\u5f55\u9875(\u6d4b\u8bd5\u5305\u662f\u8d26\u53f7\u8ba4\u8bc1\u5668)\u3002 */
    public static final String EXTRA_AUTH = "auth";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String extra = getIntent().getStringExtra(EXTRA_TARGET);
        String target = extra != null ? extra : "com.android.settings";
        String dialog = getIntent().getStringExtra(EXTRA_DIALOG);
        String auth = getIntent().getStringExtra(EXTRA_AUTH);
        Button button = new Button(this);
        button.setText("open elsewhere");
        button.setTextSize(32f);
        button.setOnClickListener(v ->
            startService(new Intent(this, SpillLaunchService.class).putExtra(EXTRA_TARGET, target)));
        if (dialog == null && auth == null) {
            setContentView(button);
            return;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(button);
        if (dialog != null) {
            Button dialogButton = new Button(this);
            dialogButton.setText("open dialog");
            dialogButton.setTextSize(32f);
            dialogButton.setOnClickListener(v ->
                startService(new Intent(this, SpillLaunchService.class).putExtra(EXTRA_DIALOG, dialog)));
            root.addView(dialogButton);
        }
        if (auth != null) {
            Button authButton = new Button(this);
            authButton.setText("open auth");
            authButton.setTextSize(32f);
            authButton.setOnClickListener(v ->
                startService(new Intent(this, SpillLaunchService.class).putExtra(EXTRA_AUTH, auth)));
            root.addView(authButton);
        }
        setContentView(root);
    }
}
