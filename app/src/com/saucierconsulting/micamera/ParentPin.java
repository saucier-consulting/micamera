package com.saucierconsulting.micamera;

import android.content.Context;
import android.content.SharedPreferences;

/** Where the parent PIN hash lives, plus a simple wrong-guess backoff. The PIN itself is never stored. */
final class ParentPin {
    private static final String PREFS = "parent_pin";
    private static final String KEY_HASH = "hash";
    private static final String KEY_FAILS = "fails";
    private static final String KEY_LOCKED_UNTIL = "locked_until";
    static final int FREE_TRIES = 5;
    static final long LOCKOUT_MS = 30_000;

    private ParentPin() { }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isSet(Context c) { return prefs(c).getString(KEY_HASH, null) != null; }

    static void set(Context c, String pin) {
        prefs(c).edit().putString(KEY_HASH, PinHash.hash(pin)).putInt(KEY_FAILS, 0).putLong(KEY_LOCKED_UNTIL, 0).commit();
    }

    /** Milliseconds until another guess is allowed (0 = allowed now). */
    static long lockedForMs(Context c) {
        return Math.max(0, prefs(c).getLong(KEY_LOCKED_UNTIL, 0) - System.currentTimeMillis());
    }

    static boolean check(Context c, String pin) {
        if (lockedForMs(c) > 0) return false;
        SharedPreferences p = prefs(c);
        if (PinHash.verify(pin, p.getString(KEY_HASH, null))) {
            p.edit().putInt(KEY_FAILS, 0).apply();
            return true;
        }
        int fails = p.getInt(KEY_FAILS, 0) + 1;
        SharedPreferences.Editor e = p.edit().putInt(KEY_FAILS, fails);
        if (fails >= FREE_TRIES) e.putLong(KEY_LOCKED_UNTIL, System.currentTimeMillis() + LOCKOUT_MS).putInt(KEY_FAILS, 0);
        e.apply();
        return false;
    }
}
