package com.orbit.assistant.cap.phone.a11y;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;
import java.util.Locale;

/**
 * \u6eda\u8f6e\u6d4b\u8bd5\u9875:\u4e24\u4e2a\u539f\u7248\u6570\u5b57\u6eda\u8f6e(0–59,\u4e24\u4f4d\u6570\u663e\u793a,\u5faa\u73af),\u90fd\u4ece 0 \u5f00\u59cb\u3002
 * \u300c\u5206\u300d\u53ef\u4ee5\u76f4\u63a5\u8f93\u5165;\u300c\u9501\u4f4f\u300d\u6321\u4f4f\u4e86\u91cc\u9762\u7684\u8f93\u5165\u6846(\u62ff\u4e0d\u5230\u7126\u70b9,\u5199\u8fdb\u53bb\u7684\u5b57\u4e0d\u4f1a\u88ab\u91c7\u7528),\u53ea\u80fd\u4e00\u683c\u4e00\u683c\u6eda\u3002
 * \u6d4b\u8bd5 APK \u7684\u9875\u9762\u8fd0\u884c\u5728\u6d4b\u8bd5\u5305\u81ea\u5df1\u7684\u8fdb\u7a0b\u91cc\u3001\u4e0d\u5e26 Kotlin \u6807\u51c6\u5e93,\u6240\u4ee5\u7528 Java \u5199\u3002
 */
public class WheelPickerTestActivity extends Activity {
    public static final String MINUTES = "\u5206";
    public static final String LOCKED = "\u9501\u4f4f";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        addPicker(row, MINUTES, false);
        addPicker(row, LOCKED, true);
        setContentView(row);
    }

    private void addPicker(LinearLayout row, String label, boolean block) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText(label);
        title.setTextSize(20f);
        col.addView(title);
        NumberPicker picker = new NumberPicker(this);
        picker.setMinValue(0);
        picker.setMaxValue(59);
        picker.setValue(0);
        picker.setFormatter(v -> String.format(Locale.ROOT, "%02d", v));
        picker.setContentDescription(label);
        if (block) picker.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        col.addView(picker);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }
}
