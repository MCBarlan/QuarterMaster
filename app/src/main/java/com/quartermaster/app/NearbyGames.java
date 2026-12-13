package com.quartermaster.app;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

final class NearbyGames {
    private static final String TYPE = "_quartermaster._tcp";
    private final NsdManager manager;
    private final WifiManager.MulticastLock multicast;
    private final Handler main;
    private NsdManager.RegistrationListener advertisement;
    private NsdManager.DiscoveryListener scan;

    NearbyGames(Context context, Handler main) {
        this.main = main;
        manager = context.getSystemService(NsdManager.class);
        WifiManager wifi = context.getApplicationContext().getSystemService(WifiManager.class);
        multicast = wifi == null ? null : wifi.createMulticastLock("QuarterMaster discovery");
    }

    void advertise(String game) {
        stopAdvertising();
        if (manager == null) return;
        NsdServiceInfo info = new NsdServiceInfo();
        String title = game;
        while (title.getBytes(StandardCharsets.UTF_8).length > 52) {
            title = title.substring(0, title.offsetByCodePoints(title.length(), -1));
        }
        info.setServiceName(title);
        info.setServiceType(TYPE);
        info.setPort(LocalLink.PORT);
        advertisement = new NsdManager.RegistrationListener() {
            @Override public void onServiceRegistered(NsdServiceInfo service) {}
            @Override public void onServiceUnregistered(NsdServiceInfo service) {}
            @Override public void onUnregistrationFailed(NsdServiceInfo service, int error) {}
            @Override public void onRegistrationFailed(NsdServiceInfo service, int error) {
                main.post(() -> {
                    if (advertisement == this) {
                        advertisement = null;
                        updateLock();
                    }
                });
            }
        };
        try {
            updateLock();
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, advertisement);
        } catch (RuntimeException error) {
            advertisement = null;
            updateLock();
        }
    }

    void stopAdvertising() {
        NsdManager.RegistrationListener previous = advertisement;
        advertisement = null;
        if (previous != null) {
            try { manager.unregisterService(previous); }
            catch (IllegalArgumentException ignored) { /* Registration already ended. */ }
        }
        updateLock();
    }

    void scan(Consumer<NsdServiceInfo> found, Consumer<NsdServiceInfo> lost, Runnable failed) {
        stopScan();
        if (manager == null) {
            failed.run();
            return;
        }
        scan = new NsdManager.DiscoveryListener() {
            @Override public void onDiscoveryStarted(String type) {}
            @Override public void onDiscoveryStopped(String type) {}
            @Override public void onStopDiscoveryFailed(String type, int error) {}
            @Override public void onStartDiscoveryFailed(String type, int error) {
                main.post(() -> {
                    if (scan != this) return;
                    stopScan();
                    failed.run();
                });
            }
            @Override public void onServiceFound(NsdServiceInfo service) {
                main.post(() -> { if (scan == this) found.accept(service); });
            }
            @Override public void onServiceLost(NsdServiceInfo service) {
                main.post(() -> { if (scan == this) lost.accept(service); });
            }
        };
        try {
            updateLock();
            manager.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, scan);
        } catch (RuntimeException error) {
            stopScan();
            failed.run();
        }
    }

    void stopScan() {
        NsdManager.DiscoveryListener previous = scan;
        scan = null;
        if (previous != null) {
            try { manager.stopServiceDiscovery(previous); }
            catch (IllegalArgumentException ignored) { /* Discovery already ended. */ }
        }
        updateLock();
    }

    void resolve(NsdServiceInfo service, Consumer<String> result) {
        try {
            manager.resolveService(service, new NsdManager.ResolveListener() {
                @Override public void onResolveFailed(NsdServiceInfo info, int error) {
                    main.post(() -> result.accept(null));
                }
                @Override public void onServiceResolved(NsdServiceInfo info) {
                    List<InetAddress> hosts = Build.VERSION.SDK_INT >= 34
                            ? info.getHostAddresses() : Collections.singletonList(info.getHost());
                    String address = null;
                    if (info.getPort() == LocalLink.PORT) {
                        for (InetAddress host : hosts) {
                            if (host instanceof Inet4Address && host.isSiteLocalAddress()) {
                                address = host.getHostAddress();
                                break;
                            }
                        }
                    }
                    String resolved = address;
                    main.post(() -> result.accept(resolved));
                }
            });
        } catch (RuntimeException error) {
            result.accept(null);
        }
    }

    private void updateLock() {
        if (multicast == null) return;
        boolean active = advertisement != null || scan != null;
        if (active && !multicast.isHeld()) multicast.acquire();
        else if (!active && multicast.isHeld()) multicast.release();
    }
}
