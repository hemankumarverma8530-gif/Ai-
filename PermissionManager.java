package com.myra.ai;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Runtime permissions ko friendly dialog ke saath handle karta hai. */
public class PermissionManager {
    private final AppCompatActivity activity;
    private final ActivityResultLauncher<String[]> launcher;
    private Runnable onDone;

    /** Activity ke onCreate me banao (STARTED hone se pehle). */
    public PermissionManager(AppCompatActivity activity) {
        this.activity = activity;
        launcher = activity.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                    Runnable r = onDone;
                    onDone = null;
                    if (!hasPermission(activity, Manifest.permission.RECORD_AUDIO)) {
                        showDialog(true, r);
                    } else if (r != null) {
                        r.run();
                    }
                });
    }

    public static boolean hasPermission(Context c, String perm) {
        return ContextCompat.checkSelfPermission(c, perm) == PackageManager.PERMISSION_GRANTED;
    }

    public static List<String> required() {
        List<String> l = new ArrayList<>(Arrays.asList(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.CALL_PHONE,
                Manifest.permission.CAMERA,
                Manifest.permission.READ_CONTACTS));
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS);
        if (Build.VERSION.SDK_INT >= 31) l.add(Manifest.permission.BLUETOOTH_CONNECT);
        return l;
    }

    public List<String> missing() {
        List<String> m = new ArrayList<>();
        for (String p : required()) {
            if (!hasPermission(activity, p)) m.add(p);
        }
        return m;
    }

    /** Permissions complete hon to seedha done chalata hai, warna dialog dikhata hai. */
    public void ensure(Runnable done) {
        if (missing().isEmpty()) {
            if (done != null) done.run();
        } else {
            showDialog(false, done);
        }
    }

    private String describe(String perm) {
        switch (perm) {
            case Manifest.permission.RECORD_AUDIO: return "🎙 Microphone: aapki awaaz sunne ke liye";
            case Manifest.permission.CALL_PHONE: return "📞 Phone: seedha call karne ke liye";
            case Manifest.permission.CAMERA: return "📷 Camera: camera aur flashlight ke liye";
            case Manifest.permission.READ_CONTACTS: return "👤 Contacts: naam se contact dhundne ke liye";
            case Manifest.permission.POST_NOTIFICATIONS: return "🔔 Notifications: listening controls ke liye";
            case Manifest.permission.BLUETOOTH_CONNECT: return "🔵 Bluetooth: Bluetooth control ke liye";
            default: return perm;
        }
    }

    private void showDialog(boolean openSettings, Runnable done) {
        View v = LayoutInflater.from(activity).inflate(R.layout.dialog_permission, null);
        TextView msg = v.findViewById(R.id.tvPermMessage);
        Button grant = v.findViewById(R.id.btnGrant);
        Button later = v.findViewById(R.id.btnLater);

        StringBuilder sb = new StringBuilder(activity.getString(R.string.permissions_msg)).append("\n");
        for (String p : missing()) sb.append("\n").append(describe(p));
        msg.setText(sb.toString());

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(v).setCancelable(false).create();

        if (openSettings) grant.setText(R.string.open_settings);
        grant.setOnClickListener(x -> {
            dialog.dismiss();
            if (openSettings) {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(i);
            } else {
                onDone = done;
                launcher.launch(missing().toArray(new String[0]));
            }
        });
        later.setOnClickListener(x -> {
            dialog.dismiss();
            if (done != null) done.run();
        });
        dialog.show();
    }
}
