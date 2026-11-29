package com.orbit.assistant.cap.phone.a11y;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.TextView;

/** \u6d6e\u5c42\u624b\u52bf\u771f\u673a\u56de\u5f52\u7684\u6574\u5c4f\u70b9\u6309\u63a2\u9488;\u53ea\u5728\u6d4b\u8bd5\u5305\u91cc,\u70b9\u6309\u6b21\u6570\u901a\u8fc7\u65e0\u969c\u788d\u6587\u5b57\u8bfb\u51fa\u3002 */
public class GestureTapTestActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView text = new TextView(this);
        text.setText("taps:0");
        text.setTextSize(32f);
        text.setGravity(Gravity.CENTER);
        text.setClickable(true);
        text.setOnClickListener(v -> {
            int taps = Integer.parseInt(text.getText().toString().substring("taps:".length()));
            text.setText("taps:" + (taps + 1));
        });
        setContentView(text, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }
}
