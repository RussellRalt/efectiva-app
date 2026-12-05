package com.russellralt.efectiva;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import androidx.core.app.RemoteInput;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Receiver nativo unificado para controles rápidos desde la notificación persistente
 * y desde la pantalla de bloqueo (sin desbloquear ni abrir la app):
 * - +5 min / +10 min / +Min personalizado (RemoteInput)
 * - Siguiente paso (avanza en segundo plano, reprograma alarma exacta y actualiza la barra)
 * - Silenciar alarma (detiene sonido/vibración manteniendo barra de control)
 * - Detener Modo Play / Silenciar o Desactivar alarma de ociosidad
 */
public class EfectivaNotificationActionReceiver extends BroadcastReceiver {
    public static final String ACTION_EXTEND_5M = "com.russellralt.efectiva.NOTIF_ACTION_EXTEND_5M";
    public static final String ACTION_EXTEND_10M = "com.russellralt.efectiva.NOTIF_ACTION_EXTEND_10M";
    public static final String ACTION_EXTEND_CUSTOM = "com.russellralt.efectiva.NOTIF_ACTION_EXTEND_CUSTOM";
    public static final String ACTION_NEXT_STEP = "com.russellralt.efectiva.NOTIF_ACTION_NEXT_STEP";
    public static final String ACTION_SILENCE = "com.russellralt.efectiva.NOTIF_ACTION_SILENCE";
    public static final String ACTION_STOP_PLAY = "com.russellralt.efectiva.NOTIF_ACTION_STOP_PLAY";
    public static final String ACTION_IDLE_SILENCE = "com.russellralt.efectiva.NOTIF_ACTION_IDLE_SILENCE";
    public static final String ACTION_IDLE_DISABLE = "com.russellralt.efectiva.NOTIF_ACTION_IDLE_DISABLE";

    public static final String KEY_REMOTE_INPUT_MINUTES = "efectiva_custom_minutes";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (action == null) return;

        if (ACTION_IDLE_DISABLE.equals(action)) {
            EfectivaIdleAlarmReceiver.setEnabledAndSync(context, false);
            stopLoudAlarmService(context);
            return;
        }
        if (ACTION_IDLE_SILENCE.equals(action)) {
            stopLoudAlarmService(context);
            return;
        }
        if (ACTION_STOP_PLAY.equals(action)) {
            EfectivaStepAlarmReceiver.cancel(context);
            stopLoudAlarmService(context);
            stopPlayForegroundService(context);
            long now = System.currentTimeMillis();
            enqueuePendingAction(context, "stop", 0, 0L, now);
            notifyWebView(context, "stop", 0, 0L);
            return;
        }
        if (ACTION_SILENCE.equals(action)) {
            stopLoudAlarmService(context);
            SharedPreferences prefs = context.getSharedPreferences(EfectivaStepAlarmReceiver.PREFS_NAME, Context.MODE_PRIVATE);
            String taskName = prefs.getString(EfectivaStepAlarmReceiver.KEY_TASK_NAME, "Tarea en curso");
            int stepIndex = prefs.getInt(EfectivaStepAlarmReceiver.KEY_STEP_INDEX, 1);
            int totalSteps = prefs.getInt(EfectivaStepAlarmReceiver.KEY_TOTAL_STEPS, 1);
            String stepText = prefs.getString(EfectivaStepAlarmReceiver.KEY_STEP_TEXT, "Paso actual");
            boolean hasCountdown = prefs.getBoolean(EfectivaStepAlarmReceiver.KEY_HAS_COUNTDOWN, true);
            long savedEndTs = prefs.getLong(EfectivaStepAlarmReceiver.KEY_END_TIMESTAMP_MS, 0L);
            long now = System.currentTimeMillis();
            boolean stillRunning = hasCountdown && savedEndTs > now;
            int remainingSec = stillRunning ? (int) Math.max(1L, (savedEndTs - now) / 1000L) : 0;

            updateLivePlayNotification(
                    context,
                    taskName,
                    stepIndex,
                    totalSteps,
                    stepText,
                    hasCountdown,
                    remainingSec,
                    stillRunning ? savedEndTs : 0L,
                    hasCountdown && !stillRunning
            );
            enqueuePendingAction(context, "silence", 0, 0L, now);
            notifyWebView(context, "silence", 0, 0L);
            return;
        }
        if (ACTION_EXTEND_5M.equals(action) || ACTION_EXTEND_10M.equals(action) || ACTION_EXTEND_CUSTOM.equals(action)) {
            int extraMin = ACTION_EXTEND_10M.equals(action) ? 10 : 5;
            if (ACTION_EXTEND_CUSTOM.equals(action)) {
                extraMin = extractMinutesFromRemoteInput(intent, 5);
            }
            handleExtendTime(context, extraMin);
            return;
        }
        if (ACTION_NEXT_STEP.equals(action)) {
            handleNextStep(context);
        }
    }

    private static int extractMinutesFromRemoteInput(Intent intent, int fallback) {
        try {
            Bundle results = RemoteInput.getResultsFromIntent(intent);
            if (results != null) {
                CharSequence cs = results.getCharSequence(KEY_REMOTE_INPUT_MINUTES);
                if (cs != null) {
                    Matcher m = Pattern.compile("(\\d+)").matcher(cs.toString());
                    if (m.find()) {
                        int val = Integer.parseInt(m.group(1));
                        if (val >= 1) {
                            return Math.min(240, val);
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return fallback;
    }

    private static void handleExtendTime(Context context, int extraMin) {
        stopLoudAlarmService(context);

        SharedPreferences prefs = context.getSharedPreferences(EfectivaStepAlarmReceiver.PREFS_NAME, Context.MODE_PRIVATE);
        String taskName = prefs.getString(EfectivaStepAlarmReceiver.KEY_TASK_NAME, "Tarea en curso");
        int stepIndex = prefs.getInt(EfectivaStepAlarmReceiver.KEY_STEP_INDEX, 1);
        int totalSteps = prefs.getInt(EfectivaStepAlarmReceiver.KEY_TOTAL_STEPS, 1);
        String stepText = prefs.getString(EfectivaStepAlarmReceiver.KEY_STEP_TEXT, "Paso actual");
        long savedEndTs = prefs.getLong(EfectivaStepAlarmReceiver.KEY_END_TIMESTAMP_MS, 0L);

        long now = System.currentTimeMillis();
        long baseEnd = Math.max(now, savedEndTs);
        long newEndTs = baseEnd + (((long) extraMin) * 60_000L);
        int newRemainingSec = (int) Math.max(1L, (newEndTs - now) / 1000L);

        prefs.edit()
                .putBoolean(EfectivaStepAlarmReceiver.KEY_HAS_COUNTDOWN, true)
                .putLong(EfectivaStepAlarmReceiver.KEY_END_TIMESTAMP_MS, newEndTs)
                .commit();

        EfectivaStepAlarmReceiver.scheduleExact(
                context,
                newEndTs - now,
                taskName,
                stepIndex,
                totalSteps,
                stepText
        );

        updateLivePlayNotification(
                context,
                taskName,
                stepIndex,
                totalSteps,
                stepText,
                true,
                newRemainingSec,
                newEndTs,
                false
        );

        enqueuePendingAction(context, "extend", extraMin, newEndTs, now);
        notifyWebView(context, "extend", extraMin, newEndTs);
    }

    private static void handleNextStep(Context context) {
        stopLoudAlarmService(context);
        EfectivaStepAlarmReceiver.cancel(context);

        SharedPreferences prefs = context.getSharedPreferences(EfectivaStepAlarmReceiver.PREFS_NAME, Context.MODE_PRIVATE);
        String taskName = prefs.getString(EfectivaStepAlarmReceiver.KEY_TASK_NAME, "Tarea en curso");
        int stepIndex = Math.max(1, prefs.getInt(EfectivaStepAlarmReceiver.KEY_STEP_INDEX, 1));
        int totalSteps = Math.max(1, prefs.getInt(EfectivaStepAlarmReceiver.KEY_TOTAL_STEPS, 1));
        boolean hasCountdown = prefs.getBoolean(EfectivaStepAlarmReceiver.KEY_HAS_COUNTDOWN, false);
        long savedEndTs = prefs.getLong(EfectivaStepAlarmReceiver.KEY_END_TIMESTAMP_MS, 0L);
        String stepsJson = prefs.getString(EfectivaStepAlarmReceiver.KEY_STEPS_JSON, "[]");

        long now = System.currentTimeMillis();
        long leftoverSec = (hasCountdown && savedEndTs > now) ? Math.max(0L, (savedEndTs - now) / 1000L) : 0L;

        enqueuePendingAction(context, "next", 0, 0L, now);

        if (stepIndex < totalSteps) {
            int nextStepIndex = stepIndex + 1;
            String nextText = "Paso " + nextStepIndex + " de " + totalSteps;
            long nextBaseSec = 0L;
            try {
                JSONArray arr = new JSONArray(stepsJson);
                if (nextStepIndex - 1 < arr.length()) {
                    JSONObject obj = arr.optJSONObject(nextStepIndex - 1);
                    if (obj != null) {
                        String t = obj.optString("text", "");
                        if (!t.isEmpty()) nextText = t;
                        nextBaseSec = Math.max(0L, obj.optLong("sec", 0L));
                    }
                }
            } catch (Exception ignored) {}

            int nextSec = hasCountdown ? (int) Math.max(0L, nextBaseSec + leftoverSec) : 0;
            long nextEndTs = (hasCountdown && nextSec > 0) ? (now + ((long) nextSec) * 1000L) : 0L;

            prefs.edit()
                    .putInt(EfectivaStepAlarmReceiver.KEY_STEP_INDEX, nextStepIndex)
                    .putString(EfectivaStepAlarmReceiver.KEY_STEP_TEXT, nextText)
                    .putLong(EfectivaStepAlarmReceiver.KEY_END_TIMESTAMP_MS, nextEndTs)
                    .commit();

            if (hasCountdown && nextSec > 0) {
                EfectivaStepAlarmReceiver.scheduleExact(
                        context,
                        ((long) nextSec) * 1000L,
                        taskName,
                        nextStepIndex,
                        totalSteps,
                        nextText
                );
            }

            updateLivePlayNotification(
                    context,
                    taskName,
                    nextStepIndex,
                    totalSteps,
                    nextText,
                    hasCountdown,
                    nextSec,
                    nextEndTs,
                    false
            );
        } else {
            prefs.edit()
                    .putLong(EfectivaStepAlarmReceiver.KEY_END_TIMESTAMP_MS, 0L)
                    .commit();
            updateLivePlayNotification(
                    context,
                    taskName,
                    totalSteps,
                    totalSteps,
                    "✅ Último paso completado · Abrí Efectiva para continuar",
                    false,
                    0,
                    0L,
                    false
            );
        }

        notifyWebView(context, "next", 0, 0L);
    }

    public static void enqueuePendingAction(Context context, String action, int extraMin, long newEndTs, long ts) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(EfectivaStepAlarmReceiver.PREFS_NAME, Context.MODE_PRIVATE);
            String raw = prefs.getString(EfectivaStepAlarmReceiver.KEY_PENDING_ACTIONS_JSON, "[]");
            JSONArray arr;
            try {
                arr = new JSONArray(raw);
            } catch (Exception e) {
                arr = new JSONArray();
            }

            JSONObject item = new JSONObject();
            item.put("id", "act_" + ts + "_" + arr.length());
            item.put("action", action);
            item.put("extraMin", extraMin);
            item.put("newEndTs", newEndTs);
            item.put("ts", ts);
            arr.put(item);

            // Acotar cola a las últimas 20 acciones
            if (arr.length() > 20) {
                JSONArray trimmed = new JSONArray();
                for (int i = arr.length() - 20; i < arr.length(); i++) {
                    trimmed.put(arr.get(i));
                }
                arr = trimmed;
            }

            prefs.edit()
                    .putString(EfectivaStepAlarmReceiver.KEY_PENDING_ACTIONS_JSON, arr.toString())
                    .commit();
        } catch (Exception ignored) {}
    }

    private static void updateLivePlayNotification(
            Context context,
            String taskName,
            int stepIndex,
            int totalSteps,
            String stepText,
            boolean hasCountdown,
            int seconds,
            long endTimestampMs,
            boolean isOverdue
    ) {
        try {
            Intent liveSvc = new Intent(context, EfectivaPlayForegroundService.class);
            liveSvc.setAction(EfectivaPlayForegroundService.ACTION_UPDATE);
            liveSvc.putExtra(EfectivaPlayForegroundService.EXTRA_TASK_NAME, taskName);
            liveSvc.putExtra(EfectivaPlayForegroundService.EXTRA_STEP_INDEX, stepIndex);
            liveSvc.putExtra(EfectivaPlayForegroundService.EXTRA_TOTAL_STEPS, totalSteps);
            liveSvc.putExtra(EfectivaPlayForegroundService.EXTRA_STEP_TEXT, stepText);
            liveSvc.putExtra(EfectivaPlayForegroundService.EXTRA_HAS_COUNTDOWN, hasCountdown);
            liveSvc.putExtra(EfectivaPlayForegroundService.EXTRA_SECONDS, seconds);
            liveSvc.putExtra(EfectivaPlayForegroundService.EXTRA_END_TIMESTAMP_MS, endTimestampMs);
            liveSvc.putExtra(EfectivaPlayForegroundService.EXTRA_IS_OVERDUE, isOverdue);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(liveSvc);
            } else {
                context.startService(liveSvc);
            }
        } catch (Exception e) {
            // Fallback seguro si el SO restringe iniciar FGS desde background: actualizar notificación directamente
            try {
                EfectivaPlayForegroundService.ensureChannelStatic(context);
                NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    nm.notify(
                            EfectivaPlayForegroundService.NOTIF_ID,
                            EfectivaPlayForegroundService.buildPlayNotification(
                                    context,
                                    taskName,
                                    stepIndex,
                                    totalSteps,
                                    stepText,
                                    hasCountdown,
                                    seconds,
                                    endTimestampMs,
                                    isOverdue
                            )
                    );
                }
            } catch (Exception ignored) {}
        }
    }

    private static void stopLoudAlarmService(Context context) {
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(EfectivaLoudAlarmService.NOTIF_ID);
            }
        } catch (Exception ignored) {}
        try {
            Intent stopAlarm = new Intent(context, EfectivaLoudAlarmService.class);
            stopAlarm.setAction(EfectivaLoudAlarmService.ACTION_STOP);
            context.startService(stopAlarm);
        } catch (Exception ignored) {}
    }

    private static void stopPlayForegroundService(Context context) {
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(EfectivaPlayForegroundService.NOTIF_ID);
            }
        } catch (Exception ignored) {}
        try {
            Intent stopPlay = new Intent(context, EfectivaPlayForegroundService.class);
            stopPlay.setAction(EfectivaPlayForegroundService.ACTION_STOP);
            context.startService(stopPlay);
        } catch (Exception ignored) {}
    }

    private static void notifyWebView(Context context, String action, int extraMin, long newEndTs) {
        try {
            Intent bcast = new Intent(EfectivaLoudAlarmService.ACTION_BROADCAST_PLAY_ACTION);
            bcast.setPackage(context.getPackageName());
            bcast.putExtra("action", action);
            bcast.putExtra("extraMin", extraMin);
            bcast.putExtra("newEndTs", newEndTs);
            context.sendBroadcast(bcast);
        } catch (Exception ignored) {}
    }
}
