package com.myra.ai;

import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;

/**
 * Wi-Fi on/off. Android 10+ me apps Wi-Fi toggle nahi kar sakte, isliye
 * Internet connectivity panel khulta hai jahan ek tap me toggle hota hai.
 */
public class WifiController {
    public enum Outcome { DONE, ALREADY, NEEDS_USER, UNSUPPORTED }

    private final Context ctx;
    private final WifiManager wifi;

    public WifiController(Context c) {
        ctx = c.getApplicationContext();
        wifi = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
    }

    @SuppressWarnings("deprecation")
    public Outcome setEnabled(boolean enable) {
        if (wifi == null) return Outcome.UNSUPPORTED;
        if (wifi.isWifiEnabled() == enable) return Outcome.ALREADY;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            try {
                if (wifi.setWifiEnabled(enable)) return Outcome.DONE;
            } catch (SecurityException ignored) {
                // fallback below
            }
        }
        Intent i = new Intent(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? Settings.Panel.ACTION_INTERNET_CONNECTIVITY : Settings.ACTION_WIFI_SETTINGS);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
        return Outcome.NEEDS_USER;
    }
}
