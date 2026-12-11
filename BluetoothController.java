package com.myra.ai;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;

/**
 * Bluetooth on/off. Android 13+ (targetSdk 33+) me normal apps adapter.enable()/disable()
 * nahi chala sakte, isliye system dialog / settings screen khulti hai (graceful fallback).
 */
public class BluetoothController {
    public enum Outcome { DONE, ALREADY, NEEDS_USER, NO_PERMISSION, UNSUPPORTED }

    private final Context ctx;
    private final BluetoothAdapter adapter;

    public BluetoothController(Context c) {
        ctx = c.getApplicationContext();
        BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = bm != null ? bm.getAdapter() : null;
    }

    public boolean isSupported() { return adapter != null; }

    @SuppressLint("MissingPermission")
    public boolean isEnabled() { return adapter != null && adapter.isEnabled(); }

    @SuppressWarnings("deprecation")
    @SuppressLint("MissingPermission")
    public Outcome setEnabled(boolean enable) {
        if (adapter == null) return Outcome.UNSUPPORTED;
        if (adapter.isEnabled() == enable) return Outcome.ALREADY;
        if (Build.VERSION.SDK_INT >= 31
                && !PermissionManager.hasPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT)) {
            return Outcome.NO_PERMISSION;
        }
        try {
            boolean ok = enable ? adapter.enable() : adapter.disable();
            if (ok) return Outcome.DONE;
        } catch (SecurityException ignored) {
            // niche system UI fallback
        }
        Intent i = enable
                ? new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                : new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
        return Outcome.NEEDS_USER;
    }
}
