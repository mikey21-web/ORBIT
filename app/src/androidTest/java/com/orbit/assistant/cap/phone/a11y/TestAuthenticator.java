package com.orbit.assistant.cap.phone.a11y;

import android.accounts.AbstractAccountAuthenticator;
import android.accounts.Account;
import android.accounts.AccountAuthenticatorResponse;
import android.accounts.AccountManager;
import android.content.Context;
import android.os.Bundle;

/**
 * \u6d4b\u8bd5\u7528\u8d26\u53f7\u8ba4\u8bc1\u5668:\u8ba9\u6d4b\u8bd5\u5305\u51fa\u73b0\u5728\u7cfb\u7edf\u7684\u8d26\u53f7\u8ba4\u8bc1\u5668\u8868\u91cc,\u7528\u6765\u9a8c\u8bc1\u300c\u8d26\u53f7\u8ba4\u8bc1\u5668\u7684\u767b\u5f55\u9875\u7559\u5728\u4e3b\u5c4f\u300d\u8fd9\u6761\u5224\u636e\u3002
 * \u672c\u8eab\u4e0d\u652f\u6301\u4efb\u4f55\u64cd\u4f5c,\u53ea\u767b\u8bb0\u7c7b\u578b\u3002
 */
public class TestAuthenticator extends AbstractAccountAuthenticator {
    TestAuthenticator(Context context) {
        super(context);
    }

    @Override
    public Bundle editProperties(AccountAuthenticatorResponse response, String accountType) {
        return unsupported();
    }

    @Override
    public Bundle addAccount(AccountAuthenticatorResponse response, String accountType, String authTokenType,
                             String[] requiredFeatures, Bundle options) {
        return unsupported();
    }

    @Override
    public Bundle confirmCredentials(AccountAuthenticatorResponse response, Account account, Bundle options) {
        return unsupported();
    }

    @Override
    public Bundle getAuthToken(AccountAuthenticatorResponse response, Account account, String authTokenType,
                               Bundle options) {
        return unsupported();
    }

    @Override
    public String getAuthTokenLabel(String authTokenType) {
        return null;
    }

    @Override
    public Bundle updateCredentials(AccountAuthenticatorResponse response, Account account, String authTokenType,
                                    Bundle options) {
        return unsupported();
    }

    @Override
    public Bundle hasFeatures(AccountAuthenticatorResponse response, Account account, String[] features) {
        return unsupported();
    }

    private Bundle unsupported() {
        Bundle b = new Bundle();
        b.putInt(AccountManager.KEY_ERROR_CODE, AccountManager.ERROR_CODE_UNSUPPORTED_OPERATION);
        b.putString(AccountManager.KEY_ERROR_MESSAGE, "unsupported");
        return b;
    }
}
