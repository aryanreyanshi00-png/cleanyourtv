package com.aryan.tvalerts;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView status;
    private Button power;
    private final Button[] cats = new Button[Prefs.KEYS.length];
    private Overlay overlay;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private Button button(LinearLayout col, String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        col.addView(b, lp);
        return b;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        overlay = new Overlay(this);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(64), dp(32), dp(64), dp(32));

        TextView title = new TextView(this);
        title.setText("TV Alerts");
        title.setTextSize(32);
        title.setTextColor(0xFFFFFFFF);
        col.addView(title);

        status = new TextView(this);
        status.setTextSize(16);
        status.setTextColor(0xFFB8BECC);
        status.setPadding(0, dp(8), 0, dp(8));
        col.addView(status);

        power = button(col, "", new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean on = !Prefs.enabled(MainActivity.this);
                Prefs.setEnabled(MainActivity.this, on);
                applyService();
                refresh();
            }
        });

        for (int i = 0; i < Prefs.KEYS.length; i++) {
            final String key = Prefs.KEYS[i];
            cats[i] = button(col, "", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Prefs.set(MainActivity.this, key, !Prefs.on(MainActivity.this, key));
                    if (Prefs.enabled(MainActivity.this)) {
                        stopService(new Intent(MainActivity.this, AlertService.class));
                        applyService();
                    }
                    refresh();
                }
            });
        }

        button(col, "Allow pop-ups over other apps", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (ActivityNotFoundException e) {
                    status.setText("This TV has no screen for that setting. Run on a computer or the phone app:\n"
                            + "adb shell appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow");
                }
            }
        });

        button(col, "Allow Bluetooth device names", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 31) {
                    requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 1);
                }
            }
        });

        button(col, "Send a test alert", new View.OnClickListener() {
            @Override public void onClick(View v) {
                overlay.show("Test alert", "If you can read this over other apps, it works");
            }
        });

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF0D0F14);
        sv.addView(col);
        setContentView(sv);
    }

    private void applyService() {
        Intent i = new Intent(this, AlertService.class);
        if (Prefs.enabled(this)) {
            startForegroundService(i);
        } else {
            stopService(i);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        refresh();
    }

    private void refresh() {
        boolean ov = Settings.canDrawOverlays(this);
        boolean bt = Build.VERSION.SDK_INT < 31
                || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        status.setText("Pop-ups over apps: " + (ov ? "allowed" : "NOT allowed yet")
                + "\nBluetooth names: " + (bt ? "allowed" : "not allowed")
                + "\nListener: " + (Prefs.enabled(this) ? "running" : "stopped"));
        power.setText(Prefs.enabled(this) ? "Alerts are ON (press to turn off)" : "Alerts are OFF (press to turn on)");
        for (int i = 0; i < Prefs.KEYS.length; i++) {
            cats[i].setText(Prefs.LABELS[i] + ": " + (Prefs.on(this, Prefs.KEYS[i]) ? "ON" : "OFF"));
        }
    }
}
