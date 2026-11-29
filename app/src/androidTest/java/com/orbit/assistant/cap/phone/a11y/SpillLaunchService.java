package com.orbit.assistant.cap.phone.a11y;

import android.app.ActivityOptions;
import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.os.IBinder;
import android.view.Display;

/**
 * \u5728\u5355\u72ec\u7684\u8fdb\u7a0b\u91cc\u6253\u5f00 App \u7684\u542f\u52a8\u9875,\u6253\u5f00\u5c31\u505c\u3002
 * \u6d4b\u8bd5 APK \u7684\u7ec4\u4ef6\u8fd0\u884c\u5728\u6d4b\u8bd5\u5305\u81ea\u5df1\u7684\u8fdb\u7a0b\u91cc\u3001\u4e0d\u5e26 Kotlin \u6807\u51c6\u5e93,\u6240\u4ee5\u7528 Java \u5199\u3002
 */
public class SpillLaunchService extends Service {
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String auth = intent != null ? intent.getStringExtra(SpillTestActivity.EXTRA_AUTH) : null;
        String dialog = intent != null ? intent.getStringExtra(SpillTestActivity.EXTRA_DIALOG) : null;
        String component = auth != null ? auth : dialog;
        if (component != null) {
            // \u5bf9\u8bdd\u6846\u6837\u5f0f\u6216\u6574\u5c4f\u7684\u767b\u5f55\u9875:\u843d\u5728\u7528\u6237\u4e3b\u5c4f\u3002\u6d4b\u8bd5\u5305\u81ea\u5df1\u5728 Orbit \u7684\u5c4f\u4e0a\u6709\u9875\u9762,
            // \u4e0d\u6307\u5b9a\u5c4f\u65f6\u7cfb\u7edf\u4e5f\u4f1a\u628a\u5b83\u653e\u5230\u90a3\u8fb9;\u540e\u53f0\u8fdb\u7a0b\u5728\u4e3b\u5c4f\u4e0a\u6ca1\u6709\u9875\u9762\u65f6,\u7cfb\u7edf\u6309\u9ed8\u8ba4\u653e\u5230\u4e3b\u5c4f,\u8fd9\u91cc\u7167\u90a3\u6837\u6307\u5b9a\u4e3b\u5c4f\u3002
            Intent launch = new Intent().setComponent(new ComponentName(getPackageName(), component))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch, ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle());
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        String target = intent != null ? intent.getStringExtra(SpillTestActivity.EXTRA_TARGET) : null;
        Intent launch = target != null ? getPackageManager().getLaunchIntentForPackage(target) : null;
        if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        stopSelf(startId);
        return START_NOT_STICKY;
    }
}
