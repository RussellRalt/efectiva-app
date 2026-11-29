package com.russellralt.efectiva;

import android.os.Bundle;
import android.webkit.WebView;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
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
    }

    private void registerPlayActionReceiver() {
        if (playActionReceiver != null) return;
        playActionReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context ctx, android.content.Intent intent) {
                if (intent == null) return;
                String act = intent.getStringExtra("action");
                int extraMin = intent.getIntExtra("extraMin", 0);
                if (act == null || act.isEmpty()) return;
                runOnUiThread(() -> {
                    try {
                        WebView wv = findViewById(com.getcapacitor.android.R.id.webview);
                        if (wv != null) {
                            String safeAct = act.replace("'", "");
                            wv.evaluateJavascript(
                                    "window.__efectivaNativePlayAction && window.__efectivaNativePlayAction('" + safeAct + "', " + extraMin + ");",
                                    null
                            );
                        }
                    } catch (Exception ignored) {}
                });
            }
        };
        android.content.IntentFilter filter = new android.content.IntentFilter(EfectivaLoudAlarmService.ACTION_BROADCAST_PLAY_ACTION);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(playActionReceiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(playActionReceiver, filter);
        }
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.getBooleanExtra("fromLoudAlarm", false)) {
            stopLoudAlarmOnOpen();
        }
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
