package com.myra.ai;

import android.Manifest;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.KeyEvent;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** CommandProcessor.Command ko phone par asli action me badalta hai. Main thread par chalao. */
public class ActionExecutor {

    public static class Result {
        public final boolean ok;
        public final String message;

        Result(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private final Context ctx;
    private final AppPrefs prefs;
    private final FlashlightController flash;
    private final BluetoothController bluetooth;
    private final WifiController wifi;
    private final ContactHelper contacts;
    private final AudioManager audio;

    public ActionExecutor(Context c, AppPrefs p) {
        ctx = c.getApplicationContext();
        prefs = p;
        flash = new FlashlightController(ctx);
        bluetooth = new BluetoothController(ctx);
        wifi = new WifiController(ctx);
        contacts = new ContactHelper(ctx);
        audio = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
    }

    private String tr(String en, String hi) {
        return AppPrefs.LANG_ENGLISH.equals(prefs.getLanguage()) ? en : hi;
    }

    private Result ok(String m) { return new Result(true, m); }
    private Result fail(String m) { return new Result(false, m); }

    private boolean has(String perm) { return PermissionManager.hasPermission(ctx, perm); }

    private void launch(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }

    public Result execute(CommandProcessor.Command c) {
        try {
            switch (c.type) {
                case OPEN_CAMERA: return openCamera();
                case OPEN_GALLERY: return openGallery();
                case OPEN_APP: return openApp(c.arg);
                case FLASH_ON: return setFlash(true);
                case FLASH_OFF: return setFlash(false);
                case BT_ON: return setBluetooth(true);
                case BT_OFF: return setBluetooth(false);
                case WIFI_ON: return setWifi(true);
                case WIFI_OFF: return setWifi(false);
                case BRIGHT_UP: return changeBrightness(40);
                case BRIGHT_DOWN: return changeBrightness(-40);
                case MUTE: return mute(true);
                case UNMUTE: return mute(false);
                case PLAY_MUSIC: return playMusic();
                case STOP_MUSIC: return stopMusic();
                case CALL: return call(c.arg, true);
                case DIAL: return call(c.arg, false);
                case MESSAGE: return message(c.arg, c.body);
                case OPEN_CONTACTS: return openContacts();
                case TIME: return time();
                case DATE: return date();
                case BATTERY: return battery();
                case HELP: return help();
                case STOP_LISTENING: return ok(tr("Okay, stopping.", "Theek hai, band kar rahi hoon."));
                default: return fail(tr("I didn't understand that.", "Ye mujhe samajh nahi aaya."));
            }
        } catch (SecurityException e) {
            return fail(tr("Permission missing for this action.", "Is kaam ke liye permission nahi mili."));
        } catch (ActivityNotFoundException e) {
            return fail(tr("No app found for this.", "Iske liye koi app nahi mila."));
        } catch (Exception e) {
            return fail(tr("Something went wrong.", "Kuch gadbad ho gayi."));
        }
    }

    // ---------- apps ----------
    private Result openCamera() {
        try {
            launch(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
        } catch (ActivityNotFoundException | SecurityException e) {
            launch(new Intent(MediaStore.ACTION_IMAGE_CAPTURE));
        }
        return ok(tr("Opening camera.", "Camera khol diya."));
    }

    private Result openGallery() {
        try {
            launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY));
        } catch (ActivityNotFoundException e) {
            Intent i = new Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
            i.setType("image/*");
            launch(i);
        }
        return ok(tr("Opening gallery.", "Gallery khol di."));
    }

    private Result openApp(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT).trim();
        if (n.isEmpty()) return fail(tr("Which app?", "Kaunsa app?"));
        String pkg = null;
        switch (n) {
            case "whatsapp": pkg = "com.whatsapp"; break;
            case "youtube": pkg = "com.google.android.youtube"; break;
            case "instagram": pkg = "com.instagram.android"; break;
            default: break;
        }
        PackageManager pm = ctx.getPackageManager();
        if (pkg != null) {
            Intent li = pm.getLaunchIntentForPackage(pkg);
            if (li != null) {
                launch(li);
                return ok(tr("Opening " + name + ".", name + " khol diya."));
            }
        }
        // installed apps me label se dhundo
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        ResolveInfo best = null;
        for (ResolveInfo ri : apps) {
            String label = ri.loadLabel(pm).toString().toLowerCase(Locale.ROOT);
            if (label.equals(n)) { best = ri; break; }
            if (best == null && label.contains(n)) best = ri;
        }
        if (best != null) {
            Intent li = pm.getLaunchIntentForPackage(best.activityInfo.packageName);
            if (li != null) {
                launch(li);
                return ok(tr("Opening " + name + ".", name + " khol diya."));
            }
        }
        return fail(tr("Couldn't find the app: " + name, "App nahi mila: " + name));
    }

    // ---------- toggles ----------
    private Result setFlash(boolean on) throws Exception {
        if (!flash.hasFlash()) return fail(tr("This phone has no flashlight.", "Is phone me flashlight nahi hai."));
        flash.set(on);
        return ok(on ? tr("Flashlight on.", "Flashlight on kar di.")
                : tr("Flashlight off.", "Flashlight off kar di."));
    }

    private Result setBluetooth(boolean on) {
        switch (bluetooth.setEnabled(on)) {
            case DONE: return ok(on ? tr("Bluetooth on.", "Bluetooth on kar diya.") : tr("Bluetooth off.", "Bluetooth off kar diya."));
            case ALREADY: return ok(on ? tr("Bluetooth is already on.", "Bluetooth pehle se on hai.") : tr("Bluetooth is already off.", "Bluetooth pehle se off hai."));
            case NEEDS_USER: return ok(tr("Android needs your confirmation. Please tap on the screen.",
                    "Android ko aapki confirmation chahiye, screen par tap karo."));
            case NO_PERMISSION: return fail(tr("Bluetooth permission needed.", "Bluetooth permission chahiye."));
            default: return fail(tr("No Bluetooth on this phone.", "Is phone me Bluetooth nahi hai."));
        }
    }

    private Result setWifi(boolean on) {
        switch (wifi.setEnabled(on)) {
            case DONE: return ok(on ? tr("Wi-Fi on.", "WiFi on kar diya.") : tr("Wi-Fi off.", "WiFi off kar diya."));
            case ALREADY: return ok(on ? tr("Wi-Fi is already on.", "WiFi pehle se on hai.") : tr("Wi-Fi is already off.", "WiFi pehle se off hai."));
            case NEEDS_USER: return ok(tr("Android doesn't allow apps to switch Wi-Fi. Tap the Wi-Fi toggle in the panel.",
                    "Android apps ko WiFi toggle nahi karne deta. Panel me WiFi toggle dabao."));
            default: return fail(tr("No Wi-Fi on this phone.", "Is phone me WiFi nahi hai."));
        }
    }

    private Result changeBrightness(int delta) {
        if (!Settings.System.canWrite(ctx)) {
            Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.getPackageName()));
            launch(i);
            return fail(tr("Allow 'Modify system settings' for this app, then try again.",
                    "'Modify system settings' allow karo, phir dobara bolo."));
        }
        ContentResolver cr = ctx.getContentResolver();
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        int cur = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 125);
        int next = Math.max(10, Math.min(255, cur + delta));
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, next);
        int pct = Math.round(next * 100f / 255f);
        return ok(tr("Brightness " + pct + "%.", "Brightness ab " + pct + "% hai."));
    }

    private Result mute(boolean mute) {
        if (audio == null) return fail(tr("Audio service unavailable.", "Audio service nahi mili."));
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        boolean dndOk = nm != null && nm.isNotificationPolicyAccessGranted();
        try {
            if (mute) {
                audio.setRingerMode(dndOk ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_VIBRATE);
                return ok(dndOk ? tr("Phone muted.", "Phone mute kar diya.")
                        : tr("Phone set to vibrate. For full silent, give Do Not Disturb access.",
                        "Phone vibrate par hai. Poora silent ke liye Do Not Disturb access do."));
            }
            audio.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
            return ok(tr("Sound on.", "Sound on kar di."));
        } catch (SecurityException e) {
            launch(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
            return fail(tr("Grant Do Not Disturb access, then try again.", "Do Not Disturb access do, phir dobara bolo."));
        }
    }

    // ---------- music ----------
    private void sendMediaKey(int keyCode) {
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
    }

    private Result playMusic() {
        if (audio == null) return fail(tr("Audio service unavailable.", "Audio service nahi mili."));
        if (audio.isMusicActive()) return ok(tr("Music is already playing.", "Music pehle se chal raha hai."));
        sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY);
        try {
            launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC));
        } catch (ActivityNotFoundException ignored) {
            // koi music app default nahi hai, media key hi kaafi
        }
        return ok(tr("Playing music.", "Music chala diya."));
    }

    private Result stopMusic() {
        if (audio == null) return fail(tr("Audio service unavailable.", "Audio service nahi mili."));
        sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
        return ok(tr("Music stopped.", "Music band kar diya."));
    }

    // ---------- calls / contacts ----------
    private Result call(String name, boolean direct) {
        String number = null;
        String label = name;
        if (ContactHelper.looksLikeNumber(name)) {
            number = name.replaceAll("[^0-9+]", "");
        } else {
            if (!has(Manifest.permission.READ_CONTACTS)) {
                return fail(tr("I need contacts permission to find " + name + ".",
                        name + " ko dhundne ke liye contacts permission chahiye."));
            }
            ContactHelper.Contact ct = contacts.find(name);
            if (ct == null) return fail(tr("Couldn't find contact: " + name, "Contact nahi mila: " + name));
            number = ct.number;
            label = ct.name;
        }
        Uri uri = Uri.fromParts("tel", number, null);
        if (direct && has(Manifest.permission.CALL_PHONE)) {
            launch(new Intent(Intent.ACTION_CALL, uri));
            return ok(tr("Calling " + label + ".", label + " ko call lag raha hai."));
        }
        launch(new Intent(Intent.ACTION_DIAL, uri));
        return ok(tr("Opening dialer for " + label + ".", label + " ka number dialer me khol diya."));
    }

    private Result message(String name, String body) {
        String number;
        String label = name;
        if (ContactHelper.looksLikeNumber(name)) {
            number = name.replaceAll("[^0-9+]", "");
        } else {
            if (!has(Manifest.permission.READ_CONTACTS)) {
                return fail(tr("I need contacts permission to find " + name + ".",
                        name + " ko dhundne ke liye contacts permission chahiye."));
            }
            ContactHelper.Contact ct = contacts.find(name);
            if (ct == null) return fail(tr("Couldn't find contact: " + name, "Contact nahi mila: " + name));
            number = ct.number;
            label = ct.name;
        }
        Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)));
        if (body != null && !body.isEmpty()) i.putExtra("sms_body", body);
        launch(i);
        return ok(tr("Message to " + label + " is ready. Please press send.",
                label + " ke liye message ready hai, send dabao."));
    }

    private Result openContacts() {
        launch(new Intent(Intent.ACTION_VIEW, android.provider.ContactsContract.Contacts.CONTENT_URI));
        return ok(tr("Opening contacts.", "Contacts khol diye."));
    }

    // ---------- info ----------
    private Result time() {
        String t = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date());
        return ok(tr("It's " + t + ".", "Abhi " + t + " baje hain."));
    }

    private Result date() {
        String d = DateFormat.getDateInstance(DateFormat.FULL).format(new Date());
        return ok(tr("Today is " + d + ".", "Aaj " + d + " hai."));
    }

    private Result battery() {
        Intent st = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (st == null) return fail(tr("Couldn't read the battery.", "Battery ka status nahi mila."));
        int level = st.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = st.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = st.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        int pct = Math.round(level * 100f / scale);
        return ok(tr("Battery is at " + pct + "%" + (charging ? ", charging." : "."),
                "Battery " + pct + "% hai" + (charging ? ", charging chal rahi hai." : ".")));
    }

    private Result help() {
        return ok(tr("Try: open camera, flashlight on, call Mom, message John, Wi-Fi on, play music, brightness up, battery.",
                "Bolo: open camera, flashlight on, call Mom, message John, wifi on, play music, brightness badhao, battery."));
    }
}
