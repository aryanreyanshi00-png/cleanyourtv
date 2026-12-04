package com.aryan.tvalerts;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcelable;
import android.os.SystemClock;
import android.provider.Settings;

/** Listens for device events and shows each one as a pop-up over the current app. */
public class AlertService extends Service {
    private static final String CHANNEL = "alerts";

    private Overlay overlay;
    private Handler handler;
    private ConnectivityManager cm;
    private BroadcastReceiver receiver;
    private ConnectivityManager.NetworkCallback netCallback;
    private ContentObserver dbgObserver;
    private LanScanner lan;

    private long started;
    private String curNet;
    private boolean curValid;
    private int lastUsb = -1;
    private int lastWifi = -1;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        overlay = new Overlay(this);
        started = SystemClock.elapsedRealtime();

        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(
                new NotificationChannel(CHANNEL, "TV Alerts", NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("TV Alerts is watching for events")
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
        registerEvents();
    }

    private boolean warm() {
        // Skip the burst of "connected" callbacks that fire when listening starts.
        return SystemClock.elapsedRealtime() - started > 3000;
    }

    private void alert(String key, String title, String detail) {
        if (Prefs.on(this, key)) overlay.show(title, detail);
    }

    private void registerEvents() {
        IntentFilter f = new IntentFilter();
        f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                onEvent(i);
            }
        };
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(receiver, f);
        }

        cm = getSystemService(ConnectivityManager.class);
        netCallback = new ConnectivityManager.NetworkCallback() {
            @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities c) {
                String t = c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "WiFi"
                        : c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "Ethernet"
                        : c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "Mobile data"
                        : "Network";
                boolean valid = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                synchronized (AlertService.this) {
                    if (!t.equals(curNet)) {
                        String old = curNet;
                        curNet = t;
                        if (warm()) {
                            alert("net", old == null ? "Network connected" : "Network changed",
                                    old == null ? t : old + " to " + t);
                        }
                    }
                    if (valid != curValid) {
                        curValid = valid;
                        if (warm()) alert("net", valid ? "Internet is back" : "No internet", t);
                    }
                }
            }

            @Override public void onLost(Network network) {
                synchronized (AlertService.this) {
                    if (curNet != null) {
                        String old = curNet;
                        curNet = null;
                        curValid = false;
                        alert("net", "Network disconnected", old);
                    }
                }
            }
        };
        try {
            cm.registerDefaultNetworkCallback(netCallback);
        } catch (RuntimeException ignored) {
        }

        lastUsb = readGlobal("adb_enabled");
        lastWifi = readGlobal("adb_wifi_enabled");
        dbgObserver = new ContentObserver(handler) {
            @Override public void onChange(boolean selfChange) {
                checkDebugging();
            }
        };
        getContentResolver().registerContentObserver(Settings.Global.getUriFor("adb_enabled"), false, dbgObserver);
        getContentResolver().registerContentObserver(Settings.Global.getUriFor("adb_wifi_enabled"), false, dbgObserver);

        if (Prefs.on(this, "lan")) {
            lan = new LanScanner(this, new LanScanner.Sink() {
                @Override public void alert(String title, String detail) {
                    overlay.show(title, detail);
                }
            });
            lan.start();
        }
    }

    private int readGlobal(String key) {
        try {
            return Settings.Global.getInt(getContentResolver(), key, 0);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private void checkDebugging() {
        int u = readGlobal("adb_enabled");
        int w = readGlobal("adb_wifi_enabled");
        if (u != lastUsb) {
            lastUsb = u;
            alert("dbg", u == 1 ? "USB debugging is ON" : "USB debugging is OFF",
                    u == 1 ? "Anyone with a cable can use adb" : "");
        }
        if (w != lastWifi) {
            lastWifi = w;
            alert("dbg", w == 1 ? "Wireless debugging is ON" : "Wireless debugging is OFF",
                    w == 1 ? "Devices on your WiFi can pair and connect" : "");
        }
    }

    @SuppressWarnings({"deprecation", "unchecked"})
    private static <T extends Parcelable> T extra(Intent i, String key, Class<T> cls) {
        if (Build.VERSION.SDK_INT >= 33) return i.getParcelableExtra(key, cls);
        return (T) i.getParcelableExtra(key);
    }

    private void onEvent(Intent i) {
        String a = i.getAction();
        if (a == null) return;
        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(a)
                || BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(a)) {
            boolean up = BluetoothDevice.ACTION_ACL_CONNECTED.equals(a);
            BluetoothDevice d = extra(i, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
            String name = null;
            if (d != null) {
                try {
                    name = d.getName();
                } catch (SecurityException ignored) {
                }
            }
            if (name == null) name = d != null ? d.getAddress() : "A Bluetooth device";
            alert("bt", up ? "Bluetooth connected" : "Bluetooth disconnected", name);
        } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(a)
                || UsbManager.ACTION_USB_DEVICE_DETACHED.equals(a)) {
            boolean up = UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(a);
            UsbDevice d = extra(i, UsbManager.EXTRA_DEVICE, UsbDevice.class);
            String name = null;
            if (d != null) {
                name = d.getProductName();
                if (name == null) name = d.getDeviceName();
            }
            if (name == null) name = "A USB device";
            alert("usb", up ? "USB device plugged in" : "USB device removed", name);
        }
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(receiver);
        } catch (RuntimeException ignored) {
        }
        try {
            cm.unregisterNetworkCallback(netCallback);
        } catch (RuntimeException ignored) {
        }
        try {
            getContentResolver().unregisterContentObserver(dbgObserver);
        } catch (RuntimeException ignored) {
        }
        if (lan != null) lan.end();
        super.onDestroy();
    }
}
