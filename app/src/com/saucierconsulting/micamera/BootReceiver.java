package com.saucierconsulting.micamera;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/**
 * Brings Micamera to the front right after boot, on top of any boot-time system prompt. Some carrier builds
 * (seen on a Verizon phone) show an "Allow access to your data?" USB dialog at boot that sits above the kiosk
 * for a few seconds. Does nothing when kid mode is already up. Turn off with BOOT_REFRONT=false in config.sh.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(final Context c, Intent intent) {
        if (!Config.BOOT_REFRONT) return;
        final Context app = c.getApplicationContext();
        final PendingResult pr = goAsync();
        final Handler h = new Handler(Looper.getMainLooper());
        final Runnable launch = new Runnable() { public void run() {
            // Only step in if kid mode isn't already up; never yank the kid out of what they're doing.
            android.app.ActivityManager am = (android.app.ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
            if (am.getLockTaskModeState() != android.app.ActivityManager.LOCK_TASK_MODE_NONE || HomeActivity.paused) return;
            Intent i = new Intent(app, HomeActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            try { app.startActivity(i); } catch (Exception ignored) { }
        } };
        launch.run();
        h.postDelayed(launch, 2500);   // again, in case a prompt pops up a moment later
        h.postDelayed(new Runnable() { public void run() { launch.run(); pr.finish(); } }, 6000);
    }
}
