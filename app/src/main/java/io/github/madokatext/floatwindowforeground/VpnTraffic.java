package io.github.madokatext.floatwindowforeground;

import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.TrafficStats;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Adjusts only the cumulative byte count read by the ColorOS status bar. */
final class VpnTraffic extends ConnectivityManager.NetworkCallback {
    private static final String CONTROLLER =
            "com.oplus.systemui.statusbar.phone.netspeed.OplusNetworkSpeedControllerExImpl";

    final Method getTotalByte;
    private final Field connectivityManager;
    private final Map<Network, String> tunnels = new HashMap<>();
    private Set<String> interfaces = Set.of();
    private boolean registered;
    private boolean reportedError;
    private boolean interfacesChanged;
    private long previousTunnelBytes;

    VpnTraffic(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> controller = Class.forName(CONTROLLER, false, loader);
        getTotalByte = controller.getDeclaredMethod("getTotalByte");
        connectivityManager = controller.getDeclaredField("connectivityManager");
        if (getTotalByte.getReturnType() != long.class
                || connectivityManager.getType() != ConnectivityManager.class) {
            throw new ReflectiveOperationException("Unexpected network speed controller signature");
        }
        getTotalByte.setAccessible(true);
        connectivityManager.setAccessible(true);
    }

    @Override
    public void onLinkPropertiesChanged(Network network, LinkProperties properties) {
        updateTunnel(network, properties.getInterfaceName());
    }

    @Override
    public void onLost(Network network) {
        updateTunnel(network, null);
    }

    private synchronized void updateTunnel(Network network, String name) {
        if (name == null || name.isEmpty() || "lo".equals(name)) {
            tunnels.remove(network);
        } else {
            tunnels.put(network, name);
        }
        // A VPN handover can briefly expose the same interface on two networks.
        Set<String> current = Set.copyOf(tunnels.values());
        if (!interfaces.equals(current)) {
            interfaces = current;
            interfacesChanged = true;
        }
    }

    synchronized long excludeTunnels(Object controller, long total) {
        long tunnelBytes = 0;
        try {
            if (!registered) {
                // Observe all VPNs, including per-app VPNs that exclude SystemUI itself.
                ConnectivityManager manager = (ConnectivityManager) connectivityManager.get(controller);
                NetworkRequest request = new NetworkRequest.Builder()
                        .clearCapabilities()
                        .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                        .setIncludeOtherUidNetworks(true)
                        .build();
                manager.registerNetworkCallback(request, this);
                registered = true;
            }
            for (String name : interfaces) {
                long rx = TrafficStats.getRxBytes(name);
                long tx = TrafficStats.getTxBytes(name);
                if (rx >= 0 && tx >= 0) {
                    tunnelBytes += rx + tx;
                }
            }
        } catch (IllegalAccessException | RuntimeException | LinkageError error) {
            if (!reportedError) {
                Log.w("FloatWindowForeground", "Cannot read VPN traffic", error);
                reportedError = true;
            }
            tunnelBytes = 0;
        }

        // ColorOS already excluded loopback. Keep its timer, speed calculation and UI intact.
        // A zero result makes the stock controller re-read its baseline in the same tick.
        // Without this, losing a tunnel would add its entire history to one speed sample.
        boolean rebase = interfacesChanged || tunnelBytes < previousTunnelBytes;
        interfacesChanged = false;
        previousTunnelBytes = tunnelBytes;
        return rebase ? 0L : Math.max(0L, total - tunnelBytes);
    }
}
