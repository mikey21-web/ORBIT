package com.orbit.assistant.cap.phone.a11y;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** \u628a\u6d4b\u8bd5\u7528\u7684\u8d26\u53f7\u8ba4\u8bc1\u5668\u4ea4\u7ed9\u7cfb\u7edf(\u89c1 {@link TestAuthenticator})\u3002 */
public class TestAuthenticatorService extends Service {
    private TestAuthenticator authenticator;

    @Override
    public void onCreate() {
        super.onCreate();
        authenticator = new TestAuthenticator(this);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return authenticator.getIBinder();
    }
}
