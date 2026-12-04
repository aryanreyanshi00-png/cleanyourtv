package com.aryan.tvalerts;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Approximate: pings the /24 around the TV's own address every 40 seconds and reports addresses
 * that appear or stay away for three scans. A sleeping phone can look like it left. Names are
 * only shown when the network's DNS knows them.
 */
final class LanScanner extends Thread {
    interface Sink {
        void alert(String title, String detail);
    }

    private final Context ctx;
    private final Sink sink;
    private volatile boolean running = true;

    LanScanner(Context c, Sink s) {
        super("lan-scan");
        ctx = c.getApplicationContext();
        sink = s;
        setDaemon(true);
    }

    void end() {
        running = false;
        interrupt();
    }

    private static String hostName(String ip) {
        try {
            String n = InetAddress.getByName(ip).getHostName();
            return n == null ? ip : n;
        } catch (Exception e) {
            return ip;
        }
    }

    @Override
    public void run() {
        ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
        Set<String> known = new HashSet<>();
        Map<String, Integer> miss = new HashMap<>();
        boolean baseline = true;
        String prevBase = null;
        ExecutorService pool = Executors.newFixedThreadPool(24);
        try {
            while (running) {
                String base = null;
                String self = null;
                Network n = cm.getActiveNetwork();
                LinkProperties lp = n == null ? null : cm.getLinkProperties(n);
                if (lp != null) {
                    for (LinkAddress la : lp.getLinkAddresses()) {
                        InetAddress a = la.getAddress();
                        if (a instanceof Inet4Address) {
                            self = a.getHostAddress();
                            base = self.substring(0, self.lastIndexOf('.') + 1);
                            break;
                        }
                    }
                }
                if (base != null) {
                    if (!base.equals(prevBase)) {
                        known.clear();
                        miss.clear();
                        baseline = true;
                        prevBase = base;
                    }
                    final Set<String> up = Collections.synchronizedSet(new HashSet<String>());
                    List<Future<?>> futures = new ArrayList<>();
                    for (int i = 1; i < 255; i++) {
                        final String ip = base + i;
                        if (ip.equals(self)) continue;
                        futures.add(pool.submit(new Runnable() {
                            @Override public void run() {
                                try {
                                    if (InetAddress.getByName(ip).isReachable(400)) up.add(ip);
                                } catch (Exception ignored) {
                                }
                            }
                        }));
                    }
                    for (Future<?> f : futures) {
                        try {
                            f.get();
                        } catch (InterruptedException e) {
                            return;
                        } catch (Exception ignored) {
                        }
                    }

                    for (String ip : new ArrayList<>(up)) {
                        miss.remove(ip);
                        if (known.add(ip) && !baseline) {
                            String name = hostName(ip);
                            sink.alert("New device on WiFi", name.equals(ip) ? ip : name + " (" + ip + ")");
                        }
                    }
                    for (Iterator<String> it = known.iterator(); it.hasNext(); ) {
                        String ip = it.next();
                        if (up.contains(ip)) continue;
                        Integer old = miss.get(ip);
                        int m = old == null ? 1 : old + 1;
                        if (m >= 3) {
                            it.remove();
                            miss.remove(ip);
                            if (!baseline) sink.alert("Device left WiFi", ip);
                        } else {
                            miss.put(ip, m);
                        }
                    }
                    baseline = false;
                }
                try {
                    Thread.sleep(40000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
