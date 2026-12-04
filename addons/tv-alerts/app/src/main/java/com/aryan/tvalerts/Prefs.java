package com.aryan.tvalerts;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static final String[] KEYS = {"bt", "usb", "net", "dbg", "lan"};
    static final String[] LABELS = {
            "Bluetooth devices",
            "USB devices",
            "TV network (WiFi / Ethernet)",
            "Debugging switched on or off",
            "Other devices on WiFi (approximate)"};
    static final boolean[] DEFAULTS = {true, true, true, true, false};

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("alerts", Context.MODE_PRIVATE);
    }

    static boolean on(Context c, String key) {
        boolean def = false;
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i].equals(key)) def = DEFAULTS[i];
        }
        return sp(c).getBoolean(key, def);
    }

    static void set(Context c, String key, boolean value) {
        sp(c).edit().putBoolean(key, value).apply();
    }

    static boolean enabled(Context c) {
        return sp(c).getBoolean("service", false);
    }

    static void setEnabled(Context c, boolean value) {
        sp(c).edit().putBoolean("service", value).apply();
    }
}
