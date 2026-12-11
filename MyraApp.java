package com.myra.ai;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.Build;

import androidx.appcompat.app.AppCompatDelegate;

public class MyraApp extends Application {
    public static final String CHANNEL_ID = "myra_listening";

    @Override
    public void onCreate() {
        super.onCreate();
        AppPrefs prefs = new AppPrefs(this);
        AppCompatDelegate.setDefaultNightMode(prefs.isDark()
                ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                    "Assistant listening", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Shows when the assistant is listening");
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }
}
