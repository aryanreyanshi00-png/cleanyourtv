package com.aryan.tvalerts;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayDeque;

/** Shows one alert at a time in the top right corner, over any app, for a few seconds. */
final class Overlay {
    private final Context ctx;
    private final WindowManager wm;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String[]> queue = new ArrayDeque<>();
    private View current;

    Overlay(Context c) {
        ctx = c.getApplicationContext();
        wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    void show(final String title, final String detail) {
        h.post(new Runnable() {
            @Override public void run() {
                queue.add(new String[]{title, detail});
                if (current == null) next();
            }
        });
    }

    private int dp(int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density);
    }

    private void next() {
        String[] a = queue.poll();
        if (a == null) return;
        boolean hasDetail = a[1] != null && a[1].length() > 0;

        if (!Settings.canDrawOverlays(ctx)) {
            // No permission yet: fall back to a plain toast so the alert is not lost.
            Toast.makeText(ctx, hasDetail ? a[0] + "\n" + a[1] : a[0], Toast.LENGTH_LONG).show();
            h.postDelayed(new Runnable() {
                @Override public void run() { next(); }
            }, 400);
            return;
        }

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(14));
        box.setMinimumWidth(dp(320));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEE1B1F2A);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), 0x33FFFFFF);
        box.setBackground(bg);

        TextView t = new TextView(ctx);
        t.setText(a[0]);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setMaxWidth(dp(520));
        box.addView(t);

        if (hasDetail) {
            TextView d = new TextView(ctx);
            d.setText(a[1]);
            d.setTextColor(0xFFB8BECC);
            d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            d.setMaxWidth(dp(520));
            box.addView(d);
        }

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = dp(32);
        lp.y = dp(28);

        try {
            wm.addView(box, lp);
        } catch (RuntimeException e) {
            h.postDelayed(new Runnable() {
                @Override public void run() { next(); }
            }, 400);
            return;
        }
        current = box;
        final View shown = box;
        h.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    wm.removeView(shown);
                } catch (RuntimeException ignored) {
                }
                current = null;
                next();
            }
        }, 4500);
    }
}
