package com.russellralt.efectiva;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;

/**
 * Pantalla de alarma sobre Lock Screen (funciona con teléfono bloqueado en bolsa
 * sin necesidad de desbloquear PIN/huella). Permite avanzar al siguiente paso o
 * añadir +5 / +10 min en un toque y silenciar la alarma al instante.
 */
public class EfectivaLockScreenAlarmActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                        | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        );

        renderContent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        renderContent(intent);
    }

    private void renderContent(Intent intent) {
        String taskName = intent != null && intent.getStringExtra(EfectivaLoudAlarmService.EXTRA_TASK_NAME) != null
                ? intent.getStringExtra(EfectivaLoudAlarmService.EXTRA_TASK_NAME) : "Tarea en curso";
        int stepIndex = intent != null ? Math.max(1, intent.getIntExtra(EfectivaLoudAlarmService.EXTRA_STEP_INDEX, 1)) : 1;
        int totalSteps = intent != null ? Math.max(1, intent.getIntExtra(EfectivaLoudAlarmService.EXTRA_TOTAL_STEPS, 1)) : 1;
        String stepText = intent != null && intent.getStringExtra(EfectivaLoudAlarmService.EXTRA_STEP_TEXT) != null
                ? intent.getStringExtra(EfectivaLoudAlarmService.EXTRA_STEP_TEXT) : "Tiempo cumplido en este paso.";

        float dp = getResources().getDisplayMetrics().density;
        int pad = (int) (24 * dp);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.parseColor("#0B1120"));
        root.setPadding(pad, pad, pad, pad);

        TextView badge = new TextView(this);
        badge.setText("⏰ TIEMPO CUMPLIDO · 00:00");
        badge.setTextColor(Color.parseColor("#FBBF24"));
        badge.setTextSize(14f);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        root.addView(badge);

        TextView titleTv = new TextView(this);
        titleTv.setText(taskName);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(24f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = (int) (12 * dp);
        titleTv.setLayoutParams(titleLp);
        root.addView(titleTv);

        TextView stepMetaTv = new TextView(this);
        stepMetaTv.setText("Paso " + stepIndex + " de " + totalSteps);
        stepMetaTv.setTextColor(Color.parseColor("#94A3B8"));
        stepMetaTv.setTextSize(15f);
        stepMetaTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = (int) (4 * dp);
        stepMetaTv.setLayoutParams(metaLp);
        root.addView(stepMetaTv);

        TextView bodyTv = new TextView(this);
        bodyTv.setText(stepText);
        bodyTv.setTextColor(Color.parseColor("#E2E8F0"));
        bodyTv.setTextSize(17f);
        bodyTv.setGravity(Gravity.CENTER);
        bodyTv.setPadding((int) (16 * dp), (int) (18 * dp), (int) (16 * dp), (int) (18 * dp));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#162033"));
        cardBg.setCornerRadius(16 * dp);
        cardBg.setStroke((int) (1 * dp), Color.parseColor("#334155"));
        bodyTv.setBackground(cardBg);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = (int) (18 * dp);
        bodyLp.bottomMargin = (int) (24 * dp);
        bodyTv.setLayoutParams(bodyLp);
        root.addView(bodyTv);

        // Botón principal: SIGUIENTE PASO
        Button nextBtn = makeActionButton("⏭  SIGUIENTE PASO", "#10B981", "#FFFFFF", dp);
        nextBtn.setOnClickListener(v -> sendAlarmBroadcast(EfectivaNotificationActionReceiver.ACTION_NEXT_STEP));
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (58 * dp));
        nextLp.bottomMargin = (int) (12 * dp);
        nextBtn.setLayoutParams(nextLp);
        root.addView(nextBtn);

        // Fila de extensión rápida: +5 MIN y +10 MIN
        LinearLayout extRow = new LinearLayout(this);
        extRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (54 * dp));
        rowLp.bottomMargin = (int) (12 * dp);
        extRow.setLayoutParams(rowLp);

        Button add5Btn = makeActionButton("⏱ +5 MIN", "#2563EB", "#FFFFFF", dp);
        add5Btn.setOnClickListener(v -> sendAlarmBroadcast(EfectivaNotificationActionReceiver.ACTION_EXTEND_5M));
        LinearLayout.LayoutParams lp5 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        lp5.rightMargin = (int) (6 * dp);
        add5Btn.setLayoutParams(lp5);

        Button add10Btn = makeActionButton("⏱ +10 MIN", "#1D4ED8", "#FFFFFF", dp);
        add10Btn.setOnClickListener(v -> sendAlarmBroadcast(EfectivaNotificationActionReceiver.ACTION_EXTEND_10M));
        LinearLayout.LayoutParams lp10 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        lp10.leftMargin = (int) (6 * dp);
        add10Btn.setLayoutParams(lp10);

        extRow.addView(add5Btn);
        extRow.addView(add10Btn);
        root.addView(extRow);

        // Botón: Silenciar alarma (calla el timbre dejando la barra activa en lock screen)
        Button silenceBtn = makeActionButton("🔇 Silenciar alarma", "#334155", "#F8FAFC", dp);
        silenceBtn.setOnClickListener(v -> sendAlarmBroadcast(EfectivaNotificationActionReceiver.ACTION_SILENCE));
        LinearLayout.LayoutParams silenceLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (48 * dp));
        silenceLp.bottomMargin = (int) (10 * dp);
        silenceBtn.setLayoutParams(silenceLp);
        root.addView(silenceBtn);

        // Botón secundario: Abrir Efectiva
        Button openBtn = makeActionButton("Abrir Efectiva", "#1E293B", "#CBD5E1", dp);
        openBtn.setOnClickListener(v -> {
            Intent stop = new Intent(this, EfectivaLoudAlarmService.class);
            stop.setAction(EfectivaLoudAlarmService.ACTION_STOP);
            try { startService(stop); } catch (Exception ignored) {}

            Intent open = new Intent(this, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            open.putExtra("fromLoudAlarm", true);
            startActivity(open);

            try {
                KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
                if (km != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && km.isKeyguardLocked()) {
                    km.requestDismissKeyguard(this, null);
                }
            } catch (Exception ignored) {}
            finish();
        });
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (46 * dp));
        openBtn.setLayoutParams(openLp);
        root.addView(openBtn);

        setContentView(root);
    }

    private Button makeActionButton(String text, String bgHex, String textHex, float dp) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.parseColor(textHex));
        b.setTextSize(15f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(14 * dp);
        b.setBackground(bg);
        return b;
    }

    private void sendAlarmBroadcast(String action) {
        Intent bcast = new Intent(this, EfectivaNotificationActionReceiver.class);
        bcast.setAction(action);
        try { sendBroadcast(bcast); } catch (Exception ignored) {}
        finish();
    }
}
