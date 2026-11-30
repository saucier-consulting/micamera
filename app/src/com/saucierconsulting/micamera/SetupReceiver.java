package com.saucierconsulting.micamera;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Lets the setup script set or reset the parent PIN over adb:
 *   adb -s SERIAL shell am broadcast -f 0x20 -n PKG/.SetupReceiver --es pin 1234
 * Without the pin extra it only reports "pin_set=true|false" (used by scripts/verify.sh).
 * The manifest guards this receiver with WRITE_SECURE_SETTINGS, which the adb shell holds and ordinary apps can't get,
 * so only someone with adb access to the phone (who could undo the whole lock anyway) can use it.
 */
public class SetupReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        String pin = intent.getStringExtra("pin");
        if (pin == null) {
            setResultCode(3);
            setResultData("pin_set=" + ParentPin.isSet(c));
            return;
        }
        if (PinHash.isValid(pin)) {
            ParentPin.set(c, pin);
            setResultCode(1);
            setResultData("pin set");
        } else {
            setResultCode(2);
            setResultData("invalid pin: use " + PinHash.MIN_LENGTH + "-" + PinHash.MAX_LENGTH + " digits");
        }
    }
}
