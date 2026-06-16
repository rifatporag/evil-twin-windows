package core;

import java.net.InetAddress;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pins the default gateway's MAC address as part of a trusted fingerprint.
 * An evil twin NATs victims through its own gateway, so even a perfect
 * SSID clone exposes a different gateway MAC at layer 2. Also catches
 * ARP-spoofing of the gateway on an otherwise legitimate network.
 */
public class GatewayValidator {

    private static final Pattern MAC =
            Pattern.compile("([0-9a-fA-F]{2}[-:]){5}[0-9a-fA-F]{2}");

    /** Default IPv4 gateway from the routing table (locale-independent). */
    public static String getGatewayIp() {
        try {
            String out = WifiService.runCmd("route", "print", "-4", "0.0.0.0");
            for (String line : out.split("\\R")) {
                String[] tok = line.trim().split("\\s+");
                // "0.0.0.0  0.0.0.0  <gateway>  <interface>  <metric>"
                if (tok.length >= 3 && tok[0].equals("0.0.0.0") && tok[1].equals("0.0.0.0")
                        && tok[2].matches("\\d{1,3}(\\.\\d{1,3}){3}"))
                    return tok[2];
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** MAC address of the current default gateway, or null if unavailable. */
    public static String getGatewayMac() {
        String ip = getGatewayIp();
        if (ip == null) return null;
        String mac = arpLookup(ip);
        if (mac == null) {
            // Populate the ARP cache with a single reachability probe, then retry
            try { InetAddress.getByName(ip).isReachable(1500); } catch (Exception ignored) {}
            mac = arpLookup(ip);
        }
        return mac;
    }

    /**
     * Median round-trip time to the default gateway in milliseconds, or -1
     * if unmeasurable. This is the path-attestation primitive: a legitimate
     * one-hop link has a small, stable RTT, whereas a twin relaying victims
     * through a different uplink (a second Wi-Fi card or 4G modem) adds hops
     * and latency. Uses InetAddress.isReachable (ICMP echo where permitted,
     * TCP echo fallback) — no monitor mode, no special hardware.
     */
    public static int measureGatewayRttMs() {
        String ip = getGatewayIp();
        if (ip == null) return -1;
        try {
            InetAddress gw = InetAddress.getByName(ip);
            java.util.List<Long> samples = new java.util.ArrayList<>();
            for (int i = 0; i < Constants.RTT_PROBE_COUNT; i++) {
                long t0 = System.nanoTime();
                boolean ok = gw.isReachable(1000);
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                if (ok) samples.add(ms);
                try { Thread.sleep(120); } catch (InterruptedException e) {
                    Thread.currentThread().interrupt(); break;
                }
            }
            if (samples.isEmpty()) return -1;
            java.util.Collections.sort(samples);
            return samples.get(samples.size() / 2).intValue();
        } catch (Exception e) { return -1; }
    }

    private static String arpLookup(String ip) {
        try {
            String out = WifiService.runCmd("arp", "-a", ip);
            for (String line : out.split("\\R")) {
                if (!line.contains(ip + " ")) continue;
                Matcher m = MAC.matcher(line);
                if (m.find()) return m.group().toLowerCase().replace('-', ':');
            }
        } catch (Exception ignored) {}
        return null;
    }
}
