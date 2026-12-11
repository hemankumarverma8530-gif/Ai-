package com.myra.ai;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

/** Foreground service: app background me ho tab bhi mic/wake word chalta rahe + notification controls. */
public class ListeningService extends Service {
    public static final String ACTION_START = "com.myra.ai.START";
    public static final String ACTION_STOP = "com.myra.ai.STOP";
    public static final String ACTION_TOGGLE = "com.myra.ai.TOGGLE";
    private static final int NOTIF_ID = 42;

    public static void start(Context ctx) {
        if (!PermissionManager.hasPermission(ctx, android.Manifest.permission.RECORD_AUDIO)) return;
        try {
            Intent i = new Intent(ctx, ListeningService.class).setAction(ACTION_START);
            ContextCompat.startForegroundService(ctx, i);
        } catch (RuntimeException ignored) {
            // Android 12+: background se FGS start allowed nahi ho sakta
        }
    }

    public static void stop(Context ctx) {
        ctx.stopService(new Intent(ctx, ListeningService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            AIChatManager.get(this).stopEverything();
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_TOGGLE.equals(action)) {
            AIChatManager.get(this).toggleMic();
        }
        try {
            int type = Build.VERSION.SDK_INT >= 29 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE : 0;
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type);
        } catch (RuntimeException e) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private Notification buildNotification() {
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), piFlags);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, ListeningService.class).setAction(ACTION_STOP), piFlags);
        PendingIntent toggle = PendingIntent.getService(this, 2,
                new Intent(this, ListeningService.class).setAction(ACTION_TOGGLE), piFlags);

        return new NotificationCompat.Builder(this, MyraApp.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle(getString(R.string.notif_title))
                .setContentText(new AppPrefs(this).getAssistantName() + " ready")
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .addAction(R.drawable.ic_mic, getString(R.string.notif_mic), toggle)
                .addAction(R.drawable.ic_stop, getString(R.string.notif_stop), stop)
                .build();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
