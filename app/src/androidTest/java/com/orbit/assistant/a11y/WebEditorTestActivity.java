package com.orbit.assistant.a11y;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * \u7f51\u9875\u91cc\u7684\u5bcc\u6587\u672c\u7f16\u8f91\u533a(contenteditable),\u5f88\u591a App \u7684\u7b14\u8bb0\u3001\u8bc4\u8bba\u6846\u662f\u8fd9\u6837\u505a\u7684\u3002
 * \u7f16\u8f91\u5668\u53ea\u8ba4\u6d4f\u89c8\u5668\u7684 input \u4e8b\u4ef6:\u4e0a\u65b9\u6587\u5b57\u663e\u793a\u6536\u5230\u7684 input \u4e8b\u4ef6\u6b21\u6570\u548c\u5f53\u524d\u5185\u5bb9,\u6d4b\u8bd5\u636e\u6b64\u5224\u65ad\u7f16\u8f91\u5668\u662f\u5426\u771f\u7684\u6536\u5230\u4e86\u8f93\u5165\u3002
 * \u6d4b\u8bd5 APK \u5355\u72ec\u8fd0\u884c\u5728\u81ea\u5df1\u7684\u8fdb\u7a0b\u91cc\u3001\u4e0d\u5e26 Kotlin \u6807\u51c6\u5e93,\u6240\u4ee5\u8fd9\u4e2a\u9875\u9762\u7528 Java \u5199\u3002
 */
public class WebEditorTestActivity extends Activity {
    private TextView status;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        status = new TextView(this);
        status.setText("inputs=0 text=");
        status.setTextSize(20f);
        WebView web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.addJavascriptInterface(new Bridge(), "bridge");
        web.loadDataWithBaseURL(null,
            "<html><body><div id=\"ed\" contenteditable=\"true\" aria-label=\"\u6b63\u6587\" style=\"min-height:200px;border:1px solid #888\"></div>"
                + "<script>var n=0;document.getElementById('ed').addEventListener('input',function(e){n++;bridge.report(n,e.target.innerText);});</script>"
                + "</body></html>",
            "text/html", "utf-8", null);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(status);
        root.addView(web, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 800));
        setContentView(root);
    }

    private class Bridge {
        @JavascriptInterface
        public void report(int n, String text) {
            runOnUiThread(() -> status.setText("inputs=" + n + " text=" + text.trim()));
        }
    }
}
