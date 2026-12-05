package com.russellralt.efectiva;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.WebView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    public static final int REQ_POST_NOTIFICATIONS = 4021;

    private EfectivaAndroidTtsBridge nativeTtsBridge = null;
    private EfectivaBgBridge bgBridge = null;
    private EfectivaIdleAlarmBridge idleAlarmBridge = null;
    private EfectivaPlayBridge playBridge = null;
    private android.content.BroadcastReceiver playActionReceiver = null;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(EfectivaTtsPlugin.class);
        super.onCreate(savedInstanceState);
        if (getIntent() != null && getIntent().getBooleanExtra("fromLoudAlarm", false)) {
            stopLoudAlarmOnOpen();
        }
        registerPlayActionReceiver();
        requestPostNotificationsIfNeeded();
    }

    private void requestPostNotificationsIfNeeded() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                SharedPreferences prefs = getSharedPreferences(EfectivaIdleAlarmBridge.PERM_PREFS, MODE_PRIVATE);
                if (!prefs.getBoolean(EfectivaIdleAlarmBridge.KEY_ASKED_NOTIF, false)) {
                    prefs.edit().putBoolean(EfectivaIdleAlarmBridge.KEY_ASKED_NOTIF, true).apply();
                    ActivityCompat.requestPermissions(
                            this,
                            new String[]{Manifest.permission.POST_NOTIFICATIONS},
                            REQ_POST_NOTIFICATIONS
                    );
                }
            }
        } catch (Exception ignored) {}
    }

    private void registerPlayActionReceiver() {
        if (playActionReceiver != null) return;
        playActionReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context ctx, android.content.Intent intent) {
                if (intent == null) return;
                triggerWebConsumePendingActions();
            }
        };
        android.content.IntentFilter filter = new android.content.IntentFilter(EfectivaLoudAlarmService.ACTION_BROADCAST_PLAY_ACTION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(playActionReceiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(playActionReceiver, filter);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            notifyWebPermissionsChanged();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    && !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.POST_NOTIFICATIONS)) {
                try {
                    Intent settingsIntent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                    settingsIntent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                    startActivity(settingsIntent);
                } catch (Exception ignored) {}
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        notifyWebPermissionsChanged();
        triggerWebConsumePendingActions();
    }

    private void notifyWebPermissionsChanged() {
        runOnUiThread(() -> {
            try {
                WebView wv = findViewById(com.getcapacitor.android.R.id.webview);
                if (wv != null) {
                    wv.postDelayed(() -> {
                        try {
                            wv.evaluateJavascript(
                                    "window.dispatchEvent(new CustomEvent('efectiva:permissions-changed'));",
                                    null
                            );
                        } catch (Exception ignored) {}
                    }, 150);
                }
            } catch (Exception ignored) {}
        });
    }

    private void triggerWebConsumePendingActions() {
        runOnUiThread(() -> {
            try {
                WebView wv = findViewById(com.getcapacitor.android.R.id.webview);
                if (wv != null) {
                    wv.postDelayed(() -> {
                        try {
                            wv.evaluateJavascript(
                                    "window.__efectivaConsumeNativePlayActions && window.__efectivaConsumeNativePlayActions();",
                                    null
                            );
                        } catch (Exception ignored) {}
                    }, 150);
                }
            } catch (Exception ignored) {}
        });
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.getBooleanExtra("fromLoudAlarm", false)) {
            stopLoudAlarmOnOpen();
        }
        triggerWebConsumePendingActions();
    }

    private void stopLoudAlarmOnOpen() {
        try {
            android.content.Intent stop = new android.content.Intent(this, EfectivaLoudAlarmService.class);
            stop.setAction(EfectivaLoudAlarmService.ACTION_STOP);
            startService(stop);
        } catch (Exception ignored) {}
    }

    @Override
    protected void load() {
        WebView wv = findViewById(com.getcapacitor.android.R.id.webview);
        if (wv != null && nativeTtsBridge == null) {
            nativeTtsBridge = new EfectivaAndroidTtsBridge(getApplicationContext(), wv);
            wv.addJavascriptInterface(nativeTtsBridge, "EfectivaAndroidBridge");
        }
        if (wv != null && bgBridge == null) {
            bgBridge = new EfectivaBgBridge(getApplicationContext());
            wv.addJavascriptInterface(bgBridge, "EfectivaBgBridge");
        }
        if (wv != null && idleAlarmBridge == null) {
            idleAlarmBridge = new EfectivaIdleAlarmBridge(this);
            wv.addJavascriptInterface(idleAlarmBridge, "EfectivaIdleAlarmBridge");
        }
        if (wv != null && playBridge == null) {
            playBridge = new EfectivaPlayBridge(getApplicationContext());
            wv.addJavascriptInterface(playBridge, "EfectivaPlayBridge");
        }
        super.load();
    }

    @Override
    public void onDestroy() {
        if (playActionReceiver != null) {
            try { unregisterReceiver(playActionReceiver); } catch (Exception ignored) {}
            playActionReceiver = null;
        }
        if (nativeTtsBridge != null) {
            nativeTtsBridge.destroy();
            nativeTtsBridge = null;
        }
        super.onDestroy();
    }
}
