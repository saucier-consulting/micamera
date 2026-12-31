package com.saucierconsulting.micamera;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.UserManager;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Home screen + kiosk controller. Locks the device to itself and the camera. */
public class HomeActivity extends Activity {
    static final long AUTO_CAMERA_MS = Config.AUTO_CAMERA_SECONDS * 1000L;   // idle time before opening the camera; 0 = never

    static boolean paused = false;             // parent pause; cleared on reboot
    static boolean bootLaunched = false;

    private final Handler h = new Handler();
    private DevicePolicyManager dpm;
    private ComponentName admin;
    private TextView status;
    private Button resume, musicToggle, phoneSettings;
    private View music;

    private final Runnable autoCamera = new Runnable() { public void run() { launchCamera(); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        admin = new ComponentName(this, AdminReceiver.class);
        // In parent mode the allowlist is empty on purpose. Re-applying it here (pressing Home makes a new
        // HomeActivity) would let lockTaskMode="if_whitelisted" re-lock the phone before RESUME is tapped.
        if (!paused) applyPolicies();

        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.addView(new Ui.GlowBackground(this), new android.widget.FrameLayout.LayoutParams(-1, -1));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int pad = Ui.dp(this, 26);
        root.setPadding(pad, pad, pad, pad);
        // Scrolls only when the buttons don't fit; otherwise the content stays centered.
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(root, new android.widget.FrameLayout.LayoutParams(-1, -2));
        frame.addView(scroll, new android.widget.FrameLayout.LayoutParams(-1, -1));

        TextView tag = Ui.label(this, "// READY", 13, Ui.LIME, 0.35f);
        Ui.breathe(tag);
        root.addView(tag);

        TextView title = Ui.gradientText(this, "MICAMERA", 50, Ui.CYAN, Ui.MAGENTA);
        title.setShadowLayer(Ui.dp(this, 18), 0, 0, Color.argb(110, 0, 229, 255));
        title.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2));
        // Hidden parent exit: hold the MICAMERA title for 3 seconds, then enter PIN.
        title.setOnTouchListener(new View.OnTouchListener() {
            final Runnable ask = new Runnable() { public void run() { askPin(); } };
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) { v.getParent().requestDisallowInterceptTouchEvent(true); h.postDelayed(ask, 3000); h.removeCallbacks(autoCamera); }
                else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) { h.removeCallbacks(ask); if (!pinOpen && !paused) scheduleCamera(AUTO_CAMERA_MS); }
                return true;
            }
        });
        root.addView(title);
        root.addView(Ui.label(this, "SHOOT  \u00B7  VIEW  \u00B7  REPEAT", 12, Color.argb(140, 255, 255, 255), 0.3f));

        View cam = Ui.actionButton(this, R.drawable.ic_camera, "CAMERA", "OPEN THE LENS", Ui.CYAN, Ui.MAGENTA);
        cam.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { launchCamera(); } });
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(-1, Ui.dp(this, 84));
        lp1.setMargins(0, Ui.dp(this, 32), 0, 0);
        root.addView(cam, lp1);

        View pics = Ui.actionButton(this, R.drawable.ic_gallery, "MY PHOTOS", "YOUR SHOTS", Ui.LIME, Ui.CYAN);
        pics.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { h.removeCallbacks(autoCamera); startActivity(new Intent(HomeActivity.this, GalleryActivity.class)); }
        });
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, Ui.dp(this, 84));
        lp2.setMargins(0, Ui.dp(this, 16), 0, 0);
        root.addView(pics, lp2);

        View send = Ui.actionButton(this, R.drawable.ic_send, "SEND", "VIA LOCALSEND", Ui.MAGENTA, Ui.LIME);
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.removeCallbacks(autoCamera);
                startActivity(new Intent(HomeActivity.this, ViewerActivity.class).putExtra(ViewerActivity.EXTRA_SEND_MODE, true));
            }
        });
        LinearLayout.LayoutParams lp4 = new LinearLayout.LayoutParams(-1, Ui.dp(this, 84));
        lp4.setMargins(0, Ui.dp(this, 16), 0, 0);
        root.addView(send, lp4);
        if (!Kiosk.localSendInstalled(this)) send.setVisibility(View.GONE);   // optional module

        music = Ui.actionButton(this, R.drawable.ic_music, "MUSIC", "YOUTUBE MUSIC", Ui.CYAN, Ui.LIME);
        music.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { launchMusic(); } });
        LinearLayout.LayoutParams lp5 = new LinearLayout.LayoutParams(-1, Ui.dp(this, 84));
        lp5.setMargins(0, Ui.dp(this, 16), 0, 0);
        root.addView(music, lp5);

        status = Ui.label(this, "", 12, Color.argb(160, 255, 255, 255), 0.12f);
        status.setPadding(0, Ui.dp(this, 20), 0, 0);
        root.addView(status);

        // Parent mode only (shown after the PIN).
        musicToggle = parentButton(root, "", Ui.CYAN, Ui.LIME);
        musicToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setMusicOn(!Kiosk.musicOn(HomeActivity.this)); }
        });
        phoneSettings = parentButton(root, "PHONE SETTINGS", Ui.CYAN, Ui.MAGENTA);
        phoneSettings.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openPhoneSettings(); } });
        resume = parentButton(root, "RESUME KID MODE", Ui.MAGENTA, Ui.LIME);
        resume.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { paused = false; applyPolicies(); enterLock(); refresh(); scheduleCamera(800); }
        });
        setContentView(frame);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
    }

    private Button parentButton(LinearLayout root, String text, int a, int b) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTypeface(Ui.HEAVY);
        btn.setLetterSpacing(0.12f);
        btn.setTextColor(Color.WHITE);
        btn.setBackground(Ui.glass(this, a, b, 22));
        Ui.pressFx(btn);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 56));
        lp.setMargins(0, Ui.dp(this, 12), 0, 0);
        root.addView(btn, lp);
        return btn;
    }

    private boolean isOwner() { return dpm.isDeviceOwnerApp(getPackageName()); }

    private void applyPolicies() {
        if (!isOwner()) return;
        try {
            String camera = Kiosk.cameraPackage(this);
            dpm.setLockTaskPackages(admin, Kiosk.allowedPackages(this));
            // Keep the power menu. Without it, holding power never offers "Power off" and can end in a forced
            // hardware restart instead (seen on the ZTE: boot reason "reboot,longkey").
            dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS);
            dpm.setKeyguardDisabled(admin, true);
            dpm.setStatusBarDisabled(admin, true);
            IntentFilter f = new IntentFilter(Intent.ACTION_MAIN);
            f.addCategory(Intent.CATEGORY_HOME);
            f.addCategory(Intent.CATEGORY_DEFAULT);
            dpm.addPersistentPreferredActivity(admin, f, new ComponentName(this, HomeActivity.class));
            dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT);
            dpm.addUserRestriction(admin, UserManager.DISALLOW_ADD_USER);
            dpm.addUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES);
            if (Config.ENABLE_LOCALSEND) {
                grant(Kiosk.LOCALSEND, Manifest.permission.READ_EXTERNAL_STORAGE);
                grant(Kiosk.LOCALSEND, Manifest.permission.WRITE_EXTERNAL_STORAGE);
                grant(Kiosk.LOCALSEND, Manifest.permission.ACCESS_MEDIA_LOCATION);
            }
            grant(getPackageName(), Manifest.permission.READ_EXTERNAL_STORAGE);
            grant(getPackageName(), Manifest.permission.WRITE_EXTERNAL_STORAGE);   // delete from MY PHOTOS
            if (camera != null) {
                // Pre-grant so the kid never sees a permission prompt (which could open Settings).
                grant(camera, Manifest.permission.CAMERA);
                grant(camera, Manifest.permission.RECORD_AUDIO);
                grant(camera, Manifest.permission.READ_EXTERNAL_STORAGE);
                grant(camera, Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
        } catch (Exception ignored) { }
    }

    private void grant(String pkg, String perm) {
        try { dpm.setPermissionGrantState(admin, pkg, perm, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED); }
        catch (Exception ignored) { }
    }

    private boolean inLock() {
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        return am.getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE;
    }

    private void enterLock() {
        if (paused || !isOwner()) return;
        if (!inLock() && dpm.isLockTaskPermitted(getPackageName())) {
            try { startLockTask(); } catch (Exception ignored) { }
        }
    }

    /** Opens the camera after a delay, unless automatic opening is off (AUTO_CAMERA_SECONDS=0). */
    private void scheduleCamera(long delayMs) {
        h.removeCallbacks(autoCamera);
        if (AUTO_CAMERA_MS > 0) h.postDelayed(autoCamera, delayMs);
    }

    private void launchCamera() {
        h.removeCallbacks(autoCamera);
        if (paused || !ParentPin.isSet(this)) return;
        String camera = Kiosk.cameraPackage(this);
        Intent i = camera == null ? null : getPackageManager().getLaunchIntentForPackage(camera);
        if (i == null) { status.setText("CAMERA APP NOT FOUND"); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); } catch (Exception e) { status.setText("COULD NOT OPEN CAMERA"); }
    }

    private void launchMusic() {
        h.removeCallbacks(autoCamera);
        Intent i = getPackageManager().getLaunchIntentForPackage(Kiosk.MUSIC);
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) {
            status.setText("COULD NOT OPEN YOUTUBE MUSIC");
            if (!paused) scheduleCamera(AUTO_CAMERA_MS);
        }
    }

    /** Parent mode only. The allowlist is empty while paused, so the change takes effect on RESUME (applyPolicies). */
    private void setMusicOn(boolean on) {
        if (!paused) return;
        Kiosk.setMusicOn(this, on);
        // Hiding kills the app, so music stops. Unhide straight away: undo.sh couldn't reverse a leftover hide.
        if (!on && isOwner() && Kiosk.musicProblem(this) == null) {
            try { dpm.setApplicationHidden(admin, Kiosk.MUSIC, true); } catch (Exception ignored) { }
            try { dpm.setApplicationHidden(admin, Kiosk.MUSIC, false); } catch (Exception ignored) { }
        }
        refresh();
    }

    private void refresh() {
        boolean on = Kiosk.musicOn(this);
        String problem = on ? Kiosk.musicProblem(this) : null;
        int parent = paused ? View.VISIBLE : View.GONE;
        resume.setVisibility(parent);
        phoneSettings.setVisibility(parent);
        musicToggle.setVisibility(parent);
        musicToggle.setText(on ? "YOUTUBE MUSIC: ON" : "YOUTUBE MUSIC: OFF");
        music.setVisibility(on && problem == null ? View.VISIBLE : View.GONE);
        status.setText(paused ? "PARENT MODE \u2014 LOCK PAUSED UNTIL RESUME OR REBOOT" + (problem == null ? "" : "\n" + problem) :
                (!isOwner() ? "NOT DEVICE OWNER YET" : (Kiosk.cameraPackage(this) == null ? "NO CAMERA APP FOUND" : "")));
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        if (paused) return;
        enterLock();
        if (!ParentPin.isSet(this)) { if (!pinOpen) askNewPin(); return; }   // first run: parent picks the PIN
        if (!bootLaunched) { bootLaunched = true; scheduleCamera(600); }
        else scheduleCamera(AUTO_CAMERA_MS);
    }

    @Override protected void onPause() { super.onPause(); h.removeCallbacks(autoCamera); }

    @Override public void onBackPressed() { /* stay home */ }

    private boolean pinOpen = false;

    private void askPin() {
        pinOpen = true;
        final EditText pin = new EditText(this);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Parent PIN").setView(pin)
            .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (ParentPin.check(HomeActivity.this, pin.getText().toString())) parentExit();
                    else {
                        long wait = ParentPin.lockedForMs(HomeActivity.this);
                        status.setText(wait > 0 ? "TOO MANY TRIES \u2014 WAIT " + (wait + 999) / 1000 + "S" : "WRONG PIN");
                        scheduleCamera(1000);
                    }
                }
            })
            .setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface d) { pinOpen = false; } })
            .setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { scheduleCamera(1000); }
            }).show();
    }

    /** First run: the parent chooses a PIN (typed twice). Kid mode doesn't start the camera until this is done. */
    private void askNewPin() {
        pinOpen = true;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        final EditText first = pinField("New PIN (" + PinHash.MIN_LENGTH + "-" + PinHash.MAX_LENGTH + " digits)");
        final EditText again = pinField("Same PIN again");
        box.addView(first);
        box.addView(again);
        final AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Set a parent PIN")
            .setMessage("You'll need it to unlock the phone: hold the MICAMERA title for 3 seconds, then enter it.")
            .setView(box).setCancelable(false)
            .setPositiveButton("Save", null).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() { public void onShow(DialogInterface di) {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                String a = first.getText().toString(), b = again.getText().toString();
                if (!PinHash.isValid(a)) { first.setError("Use " + PinHash.MIN_LENGTH + "-" + PinHash.MAX_LENGTH + " digits"); return; }
                if (!a.equals(b)) { again.setError("PINs don't match"); return; }
                ParentPin.set(HomeActivity.this, a);
                pinOpen = false;
                d.dismiss();
                refresh();
                scheduleCamera(600);
            } });
        } });
        d.show();
    }

    private EditText pinField(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        return e;
    }

    private void parentExit() {
        paused = true;
        h.removeCallbacks(autoCamera);
        // Release this task first: Android closes any task that is still locked when its package leaves the
        // allowlist, which would close this screen. Then empty the allowlist to end lock task mode for the camera
        // or LocalSend task too. RESUME re-applies it.
        try { stopLockTask(); } catch (Exception ignored) { }
        if (isOwner()) try { dpm.setLockTaskPackages(admin, new String[0]); } catch (Exception ignored) { }
        if (isOwner()) try { dpm.setStatusBarDisabled(admin, false); } catch (Exception ignored) { }
        refresh();
    }

    private void openPhoneSettings() {
        try {
            Intent s = new Intent(android.provider.Settings.ACTION_SETTINGS);
            s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(s);
        } catch (Exception ignored) { }
    }
}
