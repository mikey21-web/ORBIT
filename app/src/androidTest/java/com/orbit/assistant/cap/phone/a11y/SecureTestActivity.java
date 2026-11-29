package com.orbit.assistant.cap.phone.a11y;

import android.app.Activity;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * \u5e26\u9632\u622a\u5c4f\u6807\u5fd7\u7684\u9875\u9762:\u865a\u62df\u5c4f\u4e0a\u753b\u6210\u9ed1\u8272,\u4f46\u65e0\u969c\u788d\u6811\u4ecd\u53ef\u8bfb\u3002
 * \u6d4b\u8bd5 APK \u7684\u9875\u9762\u8fd0\u884c\u5728\u6d4b\u8bd5\u5305\u81ea\u5df1\u7684\u8fdb\u7a0b\u91cc\u3001\u4e0d\u5e26 Kotlin \u6807\u51c6\u5e93,\u6240\u4ee5\u7528 Java \u5199\u3002
 */
public class SecureTestActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        TextView text = new TextView(this);
        text.setText("secure page");
        text.setTextSize(32f);
        setContentView(text);
    }
}
