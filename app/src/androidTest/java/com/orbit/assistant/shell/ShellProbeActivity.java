package com.orbit.assistant.shell;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Process;
import android.view.Display;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/**
 * \u5916\u58f3\u5bf9\u7167\u6d4b\u8bd5\u7528\u7684\u63a2\u9488\u9875:\u628a\u81ea\u5df1\u6240\u5728\u7684\u5c4f\u3001\u4efb\u52a1\u3001\u8fdb\u7a0b\u4ee5\u53ca\u6536\u5230\u7684\u70b9\u51fb\u548c\u6309\u952e\u7528\u5e7f\u64ad\u544a\u8bc9 Orbit \u8fdb\u7a0b\u91cc\u7684\u6d4b\u8bd5\u3002
 * \u53ef\u4ee5\u6309\u542f\u52a8\u5165\u53e3(MAIN + INFO)\u6216\u94fe\u63a5 orbit-parity:// \u6253\u5f00\u3002
 * \u6d4b\u8bd5 APK \u5355\u72ec\u8fd0\u884c\u5728\u81ea\u5df1\u7684\u8fdb\u7a0b\u91cc\u3001\u4e0d\u5e26 Kotlin \u6807\u51c6\u5e93,\u6240\u4ee5\u8fd9\u4e2a\u9875\u9762\u7528 Java \u5199\u3002
 */
public class ShellProbeActivity extends Activity {
    public static final String BROADCAST = "com.orbit.assistant.test.SHELL_PROBE";
    public static final String RESUMED = "resumed";
    public static final String FOCUSED = "focused";
    public static final String TOUCH = "touch";
    public static final String KEY = "key";

    public static final String KIND = "kind";
    public static final String DISPLAY = "display";
    public static final String TASK = "task";
    public static final String PID = "pid";
    public static final String ACTION = "action";
    public static final String X = "x";
    public static final String Y = "y";
    public static final String KEY_CODE = "keyCode";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        View content = new View(this);
        content.setBackgroundColor(Color.rgb(40, 120, 200));
        setContentView(content);
    }

    @Override
    protected void onResume() {
        super.onResume();
        sendBroadcast(report(RESUMED));
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) sendBroadcast(report(FOCUSED));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP) {
            Intent i = report(TOUCH);
            i.putExtra(ACTION, action);
            i.putExtra(X, Math.round(ev.getRawX()));
            i.putExtra(Y, Math.round(ev.getRawY()));
            sendBroadcast(i);
        }
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        Intent i = report(KEY);
        i.putExtra(ACTION, event.getAction());
        i.putExtra(KEY_CODE, event.getKeyCode());
        sendBroadcast(i);
        return true;
    }

    private Intent report(String kind) {
        String target = getPackageName();
        if (target.endsWith(".test")) target = target.substring(0, target.length() - ".test".length());
        Display display = getDisplay();
        Intent i = new Intent(BROADCAST).setPackage(target);
        i.putExtra(KIND, kind);
        i.putExtra(DISPLAY, display == null ? -1 : display.getDisplayId());
        i.putExtra(TASK, getTaskId());
        i.putExtra(PID, Process.myPid());
        return i;
    }
}
