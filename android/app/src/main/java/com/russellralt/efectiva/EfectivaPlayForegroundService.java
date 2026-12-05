package com.russellralt.efectiva;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import androidx.core.app.NotificationCompat;
import androidx.core.app.RemoteInput;

/**
 * Foreground Service persistente durante Modo Play.
 * Canal IMPORTANCE_HIGH silencioso para mostrarse siempre en barra superior y pantalla
 * de bloqueo con cuenta regresiva en vivo y botones rápidos (+5m / Siguiente / +Min o Silenciar).
 */
public class EfectivaPlayForegroundService extends Service {
    public static final String CHANNEL_ID = "efectiva_play_live_v49";
    public static final int NOTIF_ID = 4101;
    public static final String ACTION_UPDATE = "com.russellralt.efectiva.PLAY_LIVE_UPDATE";
    public static final String ACTION_STOP = "com.russellralt.efectiva.PLAY_LIVE_STOP";

    public static final String EXTRA_TASK_NAME = "taskName";
    public static final String EXTRA_STEP_INDEX = "stepIndex";
    public static final String EXTRA_TOTAL_STEPS = "totalSteps";
    public static final String EXTRA_STEP_TEXT = "stepText";
    public static final String EXTRA_HAS_COUNTDOWN = "hasCountdown";
    public static final String EXTRA_SECONDS = "seconds";
    public static final String EXTRA_END_TIMESTAMP_MS = "endTimestampMs";
    public static final String EXTRA_IS_OVERDUE = "isOverdue";

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_UPDATE;
        if (ACTION_STOP.equals(action)) {
            EfectivaStepAlarmReceiver.cancel(this);
            try {
                Intent stopAlarm = new Intent(this, EfectivaLoudAlarmService.class);
                stopAlarm.setAction(EfectivaLoudAlarmService.ACTION_STOP);
                startService(stopAlarm);
            } catch (Exception ignored) {}
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        String taskName = intent != null && intent.getStringExtra(EXTRA_TASK_NAME) != null
                ? intent.getStringExtra(EXTRA_TASK_NAME) : "Tarea en curso";
        int stepIndex = intent != null ? Math.max(1, intent.getIntExtra(EXTRA_STEP_INDEX, 1)) : 1;
        int totalSteps = intent != null ? Math.max(1, intent.getIntExtra(EXTRA_TOTAL_STEPS, 1)) : 1;
        String stepText = intent != null && intent.getStringExtra(EXTRA_STEP_TEXT) != null
                ? intent.getStringExtra(EXTRA_STEP_TEXT) : "Ejecutando paso actual...";
        boolean hasCountdown = intent != null && intent.getBooleanExtra(EXTRA_HAS_COUNTDOWN, false);
        int seconds = intent != null ? intent.getIntExtra(EXTRA_SECONDS, 0) : 0;
        long endTimestampMs = intent != null ? intent.getLongExtra(EXTRA_END_TIMESTAMP_MS, 0L) : 0L;
        boolean isOverdue = intent != null && intent.getBooleanExtra(EXTRA_IS_OVERDUE, false);

        ensureChannelStatic(this);
        Notification notification = buildPlayNotification(
                this,
                taskName,
                stepIndex,
                totalSteps,
                stepText,
                hasCountdown,
                seconds,
                endTimestampMs,
                isOverdue
        );

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_ID, notification);
        }

        return START_STICKY;
    }

    public static void ensureChannelStatic(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Presentación en vivo (Modo Play)",
                    NotificationManager.IMPORTANCE_HIGH
            );
            ch.setDescription("Muestra la tarea, paso actual, cuenta regresiva y controles rápidos en barra y pantalla de bloqueo.");
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    public static Notification buildPlayNotification(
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
        int immutableFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        int mutableFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0);

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(context, 4110, openIntent, immutableFlags);

        Intent add5Intent = new Intent(context, EfectivaNotificationActionReceiver.class);
        add5Intent.setAction(EfectivaNotificationActionReceiver.ACTION_EXTEND_5M);
        PendingIntent add5Pi = PendingIntent.getBroadcast(context, 4113, add5Intent, immutableFlags);

        Intent nextIntent = new Intent(context, EfectivaNotificationActionReceiver.class);
        nextIntent.setAction(EfectivaNotificationActionReceiver.ACTION_NEXT_STEP);
        PendingIntent nextPi = PendingIntent.getBroadcast(context, 4112, nextIntent, immutableFlags);

        Intent silenceIntent = new Intent(context, EfectivaNotificationActionReceiver.class);
        silenceIntent.setAction(EfectivaNotificationActionReceiver.ACTION_SILENCE);
        PendingIntent silencePi = PendingIntent.getBroadcast(context, 4114, silenceIntent, immutableFlags);

        Intent customIntent = new Intent(context, EfectivaNotificationActionReceiver.class);
        customIntent.setAction(EfectivaNotificationActionReceiver.ACTION_EXTEND_CUSTOM);
        PendingIntent customPi = PendingIntent.getBroadcast(context, 4115, customIntent, mutableFlags);

        String shortBody = stepText.length() > 120 ? stepText.substring(0, 117) + "..." : stepText;
        String title;
        long now = System.currentTimeMillis();
        long chronometerWhen = now;
        boolean countDown = false;
        boolean useChronometer = true;

        if (isOverdue) {
            title = "⏰ 00:00 · " + taskName + " (Paso " + stepIndex + "/" + totalSteps + ")";
            useChronometer = false;
        } else if (hasCountdown && (endTimestampMs > now || seconds > 0)) {
            title = "▶ " + taskName + " · Paso " + stepIndex + "/" + totalSteps;
            chronometerWhen = (endTimestampMs > now) ? endTimestampMs : (now + ((long) seconds * 1000L));
            countDown = true;
        } else if (hasCountdown) {
            title = "⏰ 00:00 · " + taskName + " (Paso " + stepIndex + "/" + totalSteps + ")";
            useChronometer = false;
        } else {
            title = "▶ " + taskName + " · Paso " + stepIndex + "/" + totalSteps;
            chronometerWhen = now - (Math.max(0L, (long) seconds) * 1000L);
            countDown = false;
        }

        NotificationCompat.Action add5Action = new NotificationCompat.Action.Builder(0, "⏱ +5 min", add5Pi)
                .setAuthenticationRequired(false)
                .build();

        NotificationCompat.Action nextAction = new NotificationCompat.Action.Builder(0, "⏭ Siguiente", nextPi)
                .setAuthenticationRequired(false)
                .build();

        NotificationCompat.Action thirdAction;
        if (isOverdue) {
            thirdAction = new NotificationCompat.Action.Builder(0, "🔇 Silenciar", silencePi)
                    .setAuthenticationRequired(false)
                    .build();
        } else {
            RemoteInput remoteInput = new RemoteInput.Builder(EfectivaNotificationActionReceiver.KEY_REMOTE_INPUT_MINUTES)
                    .setLabel("Minutos extra (ej. 10)")
                    .build();
            thirdAction = new NotificationCompat.Action.Builder(0, "✏️ +Min", customPi)
                    .addRemoteInput(remoteInput)
                    .setAuthenticationRequired(false)
                    .build();
        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(shortBody)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(stepText))
                .setSmallIcon(R.mipmap.ic_launcher)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(isOverdue ? NotificationCompat.CATEGORY_ALARM : NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(useChronometer)
                .setWhen(chronometerWhen)
                .setUsesChronometer(useChronometer)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(openPi)
                .addAction(add5Action)
                .addAction(nextAction)
                .addAction(thirdAction);

        if (useChronometer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            builder.setChronometerCountDown(countDown);
        }

        return builder.build();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
