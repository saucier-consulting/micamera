package com.saucierconsulting.micamera;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.MediaStore;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Which apps the kiosk allows. Values come from config.sh through the generated Config class. */
final class Kiosk {
    static final String LOCALSEND = "org.localsend.localsend_app";
    static final String MUSIC = "com.google.android.apps.youtube.music";
    private static final String PREFS = "settings", KEY_MUSIC = "youtube_music";

    private Kiosk() { }

    /**
     * The camera app: Config.CAMERA_PACKAGE if set, otherwise whatever handles the standard camera intents.
     * Returns null if nothing usable is installed.
     */
    static String cameraPackage(Context c) {
        PackageManager pm = c.getPackageManager();
        if (!Config.CAMERA_PACKAGE.isEmpty()) {
            return pm.getLaunchIntentForPackage(Config.CAMERA_PACKAGE) != null ? Config.CAMERA_PACKAGE : null;
        }
        String[] actions = {MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, MediaStore.ACTION_IMAGE_CAPTURE};
        for (String action : actions) {
            String pkg = pick(c, pm, new Intent(action));
            if (pkg != null) return pkg;
        }
        return null;
    }

    /** The default handler if there is one, else the first system app that handles the intent. */
    private static String pick(Context c, PackageManager pm, Intent intent) {
        ResolveInfo def = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        if (usable(c, def)) return def.activityInfo.packageName;   // "android" = the chooser, i.e. no default set
        List<ResolveInfo> all = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
        String fallback = null;
        for (ResolveInfo ri : all) {
            if (!usable(c, ri)) continue;
            if ((ri.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0) return ri.activityInfo.packageName;
            if (fallback == null) fallback = ri.activityInfo.packageName;
        }
        return fallback;
    }

    private static boolean usable(Context c, ResolveInfo ri) {
        if (ri == null || ri.activityInfo == null) return false;
        String p = ri.activityInfo.packageName;
        return !"android".equals(p) && !c.getPackageName().equals(p);
    }

    static boolean localSendInstalled(Context c) {
        if (!Config.ENABLE_LOCALSEND) return false;
        try { c.getPackageManager().getPackageInfo(LOCALSEND, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }

    /** The parent's YouTube Music switch. Off until a parent turns it on. */
    static boolean musicOn(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_MUSIC, false);
    }

    static void setMusicOn(Context c, boolean on) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_MUSIC, on).apply();
    }

    /** Null when YouTube Music can be opened, otherwise why not. An app disabled over adb must be enabled over adb. */
    static String musicProblem(Context c) {
        PackageManager pm = c.getPackageManager();
        try {
            if (!pm.getApplicationInfo(MUSIC, PackageManager.MATCH_DISABLED_COMPONENTS).enabled)
                return "YOUTUBE MUSIC IS DISABLED ON THIS PHONE";
        } catch (PackageManager.NameNotFoundException e) { return "YOUTUBE MUSIC IS NOT INSTALLED"; }
        return pm.getLaunchIntentForPackage(MUSIC) == null ? "YOUTUBE MUSIC CAN'T BE OPENED" : null;
    }

    /** Everything lock task mode lets run: Micamera, the camera, LocalSend and YouTube Music (if on), and any extras. */
    static String[] allowedPackages(Context c) {
        LinkedHashSet<String> s = new LinkedHashSet<String>();
        s.add(c.getPackageName());
        String cam = cameraPackage(c);
        if (cam != null) s.add(cam);
        if (Config.ENABLE_LOCALSEND) s.add(LOCALSEND);
        if (musicOn(c)) s.add(MUSIC);
        for (String p : Config.EXTRA_ALLOWED_PACKAGES) if (!p.isEmpty()) s.add(p);
        return new ArrayList<String>(s).toArray(new String[0]);
    }
}
