package com.russellralt.efectiva;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.webkit.JavascriptInterface;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Puente JavaScript <-> Android para mantener vivo el Modo Play en la barra superior
 * y programar la alarma exacta escandalosa al finalizar cada paso.
 * Expuesto como window.EfectivaPlayBridge en MainActivity.
 */
public class EfectivaPlayBridge {
    private final Context context;

    public EfectivaPlayBridge(Context context) {
        this.context = context.getApplicationContext();
    }

    @JavascriptInterface
    public void startOrUpdate(
            String taskName,
            int stepIndex,
            int totalSteps,
            String stepText,
            boolean hasCountdown,
            int secondsValue
    ) {
        startOrUpdateWithSteps(taskName, stepIndex, totalSteps, stepText, hasCountdown, secondsValue, "");
    }

    @JavascriptInterface
    public void startOrUpdateWithSteps(
            String taskName,
            int stepIndex,
            int totalSteps,
            String stepText,
            boolean hasCountdown,
            int secondsValue,
            String stepsJson
    ) {
        String safeTaskName = taskName != null ? taskName : "Tarea en curso";
        int safeStepIndex = Math.max(1, stepIndex);
        int safeTotalSteps = Math.max(1, totalSteps);
        String safeStepText = stepText != null ? stepText : "Paso actual";
        boolean isOverdue = hasCountdown && secondsValue <= 0;

        long now = System.currentTimeMillis();
        long endTs = (hasCountdown && secondsValue > 0) ? (now + ((long) secondsValue) * 1000L) : 0L;

        try {
            SharedPreferences prefs = context.getSharedPreferences(EfectivaStepAlarmReceiver.PREFS_NAME, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = prefs.edit()
                    .putString(EfectivaStepAlarmReceiver.KEY_TASK_NAME, safeTaskName)
                    .putInt(EfectivaStepAlarmReceiver.KEY_STEP_INDEX, safeStepIndex)
                    .putInt(EfectivaStepAlarmReceiver.KEY_TOTAL_STEPS, safeTotalSteps)
                    .putString(EfectivaStepAlarmReceiver.KEY_STEP_TEXT, safeStepText)
                    .putBoolean(EfectivaStepAlarmReceiver.KEY_HAS_COUNTDOWN, hasCountdown)
                    .putLong(EfectivaStepAlarmReceiver.KEY_END_TIMESTAMP_MS, endTs);
            if (stepsJson != null && !stepsJson.isEmpty()) {
                ed.putString(EfectivaStepAlarmReceiver.KEY_STEPS_JSON, stepsJson);
            }
            ed.apply();
        } catch (Exception ignored) {}

        try {
            Intent svc = new Intent(context, EfectivaPlayForegroundService.class);
            svc.setAction(EfectivaPlayForegroundService.ACTION_UPDATE);
            svc.putExtra(EfectivaPlayForegroundService.EXTRA_TASK_NAME, safeTaskName);
            svc.putExtra(EfectivaPlayForegroundService.EXTRA_STEP_INDEX, safeStepIndex);
            svc.putExtra(EfectivaPlayForegroundService.EXTRA_TOTAL_STEPS, safeTotalSteps);
            svc.putExtra(EfectivaPlayForegroundService.EXTRA_STEP_TEXT, safeStepText);
            svc.putExtra(EfectivaPlayForegroundService.EXTRA_HAS_COUNTDOWN, hasCountdown);
            svc.putExtra(EfectivaPlayForegroundService.EXTRA_SECONDS, secondsValue);
            svc.putExtra(EfectivaPlayForegroundService.EXTRA_END_TIMESTAMP_MS, endTs);
            svc.putExtra(EfectivaPlayForegroundService.EXTRA_IS_OVERDUE, isOverdue);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(svc);
            } else {
                context.startService(svc);
            }
        } catch (Exception ignored) {}

        if (hasCountdown && secondsValue > 0) {
            EfectivaStepAlarmReceiver.scheduleExact(
                    context,
                    ((long) secondsValue) * 1000L,
                    safeTaskName,
                    safeStepIndex,
                    safeTotalSteps,
                    safeStepText
            );
        } else {
            EfectivaStepAlarmReceiver.cancel(context);
        }
    }

    @JavascriptInterface
    public void stop() {
        EfectivaStepAlarmReceiver.cancel(context);
        try {
            SharedPreferences prefs = context.getSharedPreferences(EfectivaStepAlarmReceiver.PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().putLong(EfectivaStepAlarmReceiver.KEY_END_TIMESTAMP_MS, 0L).apply();
        } catch (Exception ignored) {}
        try {
            Intent stopPlay = new Intent(context, EfectivaPlayForegroundService.class);
            stopPlay.setAction(EfectivaPlayForegroundService.ACTION_STOP);
            context.startService(stopPlay);
        } catch (Exception ignored) {}
        stopStepAlarmSound();
    }

    @JavascriptInterface
    public void stopStepAlarmSound() {
        try {
            Intent stopAlarm = new Intent(context, EfectivaLoudAlarmService.class);
            stopAlarm.setAction(EfectivaLoudAlarmService.ACTION_STOP);
            context.startService(stopAlarm);
        } catch (Exception ignored) {}
    }

    @JavascriptInterface
    public String consumePendingActions() {
        try {
            SharedPreferences prefs = context.getSharedPreferences(EfectivaStepAlarmReceiver.PREFS_NAME, Context.MODE_PRIVATE);
            String raw = prefs.getString(EfectivaStepAlarmReceiver.KEY_PENDING_ACTIONS_JSON, "[]");
            if (raw != null && !raw.isEmpty() && !"[]".equals(raw)) {
                prefs.edit()
                        .remove(EfectivaStepAlarmReceiver.KEY_PENDING_ACTIONS_JSON)
                        .remove(EfectivaStepAlarmReceiver.KEY_PENDING_ACTION)
                        .remove(EfectivaStepAlarmReceiver.KEY_PENDING_EXTRA_MIN)
                        .remove(EfectivaStepAlarmReceiver.KEY_PENDING_ACTION_TS)
                        .commit();
                return raw;
            }
            // Retrocompatibilidad con clave única antigua
            String singleAction = prefs.getString(EfectivaStepAlarmReceiver.KEY_PENDING_ACTION, "");
            if (singleAction != null && !singleAction.isEmpty()) {
                int extraMin = prefs.getInt(EfectivaStepAlarmReceiver.KEY_PENDING_EXTRA_MIN, 0);
                long ts = prefs.getLong(EfectivaStepAlarmReceiver.KEY_PENDING_ACTION_TS, 0L);
                prefs.edit()
                        .remove(EfectivaStepAlarmReceiver.KEY_PENDING_ACTION)
                        .remove(EfectivaStepAlarmReceiver.KEY_PENDING_EXTRA_MIN)
                        .remove(EfectivaStepAlarmReceiver.KEY_PENDING_ACTION_TS)
                        .commit();
                JSONArray arr = new JSONArray();
                JSONObject obj = new JSONObject();
                obj.put("action", singleAction);
                obj.put("extraMin", extraMin);
                obj.put("newEndTs", 0L);
                obj.put("ts", ts);
                arr.put(obj);
                return arr.toString();
            }
            return "[]";
        } catch (Exception ignored) {
            return "[]";
        }
    }

    @JavascriptInterface
    public String consumePendingAction() {
        try {
            String rawArr = consumePendingActions();
            JSONArray arr = new JSONArray(rawArr);
            if (arr.length() > 0) {
                return arr.getJSONObject(0).toString();
            }
            return "";
        } catch (Exception ignored) {
            return "";
        }
    }
}
