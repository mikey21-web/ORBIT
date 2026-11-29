package com.orbit.assistant.cap.phone.a11y;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * \u8bfb\u5c4f\u4e0e\u8f93\u5165\u6838\u5b9e\u7684\u6d4b\u8bd5\u9875:
 * - \u300c\u7ed3\u679c\u300d\u6587\u5b57\u88ab\u6807\u6210\u5bf9\u65e0\u969c\u788d\u4e0d\u91cd\u8981(\u50cf\u8ba1\u7b97\u5668\u7684\u663e\u793a\u533a),\u6309\u300c7\u300d\u53ea\u6539\u5b83;
 * - \u300c\u7a7a\u8f93\u5165\u6846\u300d\u70b9\u4e00\u4e0b\u53ea\u6362\u8f93\u5165\u7126\u70b9;
 * - \u300c\u70ed\u8bcd\u793a\u4f8b\u300d\u662f\u53ea\u663e\u793a\u63d0\u793a\u8bed\u7684\u641c\u7d22\u6846;
 * - \u300c\u4f1a\u6362\u7684\u6846\u300d\u8f93\u5165\u540e\u88ab\u6362\u6210\u4e00\u4e2a\u65b0\u7684\u8f93\u5165\u63a7\u4ef6(\u6709\u4e9b App \u5185\u5bb9\u4e00\u53d8\u5c31\u91cd\u5efa\u8f93\u5165\u89c6\u56fe);
 * - \u300c\u5047\u641c\u7d22\u6846\u300d\u53ea\u662f\u4e00\u6bb5\u53ef\u70b9\u7684\u6587\u5b57,\u70b9\u4e86\u624d\u51fa\u73b0\u771f\u6b63\u7684\u8f93\u5165\u6846\u5e76\u62ff\u5230\u7126\u70b9(\u5f88\u591a\u9996\u9875\u7684\u641c\u7d22\u6761\u5c31\u662f\u8fd9\u6837)\u3002
 * \u6d4b\u8bd5 APK \u7684\u9875\u9762\u8fd0\u884c\u5728\u6d4b\u8bd5\u5305\u81ea\u5df1\u7684\u8fdb\u7a0b\u91cc\u3001\u4e0d\u5e26 Kotlin \u6807\u51c6\u5e93,\u6240\u4ee5\u7528 Java \u5199\u3002
 */
public class FieldsTestActivity extends Activity {
    private LinearLayout holder;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        TextView result = new TextView(this);
        result.setText("0");
        result.setTextSize(32f);
        result.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(result);
        Button seven = new Button(this);
        seven.setText("7");
        useResourceId(seven, "send_code");
        seven.setOnClickListener(v -> result.append("7"));
        root.addView(seven);
        EditText empty = new EditText(this);
        empty.setHint("\u7a7a\u8f93\u5165\u6846");
        useResourceId(empty, "verification_code");
        empty.setContentDescription(null);
        root.addView(empty);
        EditText hinted = new EditText(this);
        hinted.setHint("\u70ed\u8bcd\u793a\u4f8b");
        root.addView(hinted);
        holder = new LinearLayout(this);
        root.addView(holder);
        holder.addView(swapping(""), fullWidth());
        EditText real = new EditText(this);
        real.setHint("\u771f\u6b63\u7684\u8f93\u5165\u6846");
        real.setVisibility(View.GONE);
        TextView fake = new TextView(this);
        fake.setText("\u5047\u641c\u7d22\u6846");
        fake.setTextSize(24f);
        fake.setOnClickListener(v -> {
            real.setVisibility(View.VISIBLE);
            real.requestFocus();
        });
        root.addView(fake);
        root.addView(real);
        setContentView(root);
    }

    private void useResourceId(View view, String id) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setViewIdResourceName(getPackageName() + ":id/" + id);
            }
        });
    }

    private static LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private EditText swapping(CharSequence initial) {
        EditText field = new EditText(this);
        field.setHint("\u4f1a\u6362\u7684\u6846");
        field.setText(initial);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                String text = s == null ? "" : s.toString();
                if (text.isEmpty()) return;
                field.post(() -> {
                    holder.removeAllViews();
                    EditText next = swapping(text);
                    holder.addView(next, fullWidth());
                    next.requestFocus();
                });
            }
        });
        return field;
    }
}
