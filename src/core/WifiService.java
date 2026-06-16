package core;

import models.Network;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class WifiService {

    /** Snapshot of the current Wi-Fi association, read in one netsh call. */
    public static class Connection {
        public final String ssid, bssid;
        public Connection(String ssid, String bssid) { this.ssid = ssid; this.bssid = bssid; }
    }

    public static String runCmd(String... cmd) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        }
        p.waitFor();
        return sb.toString();
    }

    public static List<Network> scanWifi() {
        List<Network> list = new ArrayList<>();
        try {
            String out = runCmd("netsh", "wlan", "show", "networks", "mode=bssid");
            Network cur = null;
            for (String raw : out.split("\\R")) {
                String t = raw.trim();
                if (t.startsWith("SSID ") && !t.startsWith("BSSID")) {
                    if (cur != null && !cur.bssid.isEmpty()) list.add(cur);
                    cur = new Network();
                    cur.ssid = val(t);
                } else if (cur != null && t.startsWith("Network type"))  cur.networkType = val(t);
                else if (cur != null && t.startsWith("Authentication")) cur.auth = val(t);
                else if (cur != null && t.startsWith("Encryption"))     cur.encryption = val(t);
                else if (cur != null && t.startsWith("BSSID")) {
                    if (!cur.bssid.isEmpty()) {
                        list.add(cur);
                        Network cp = new Network();
                        cp.ssid = cur.ssid; cp.networkType = cur.networkType;
                        cp.auth = cur.auth; cp.encryption = cur.encryption;
                        cur = cp;
                    }
                    cur.bssid = val(t).toLowerCase().trim();
                } else if (cur != null && t.startsWith("Signal"))    cur.signal = val(t);
                else if (cur != null && t.startsWith("Radio type"))  cur.radioType = val(t);
                else if (cur != null && t.startsWith("Channel"))     cur.channel = val(t);
            }
            if (cur != null && !cur.bssid.isEmpty()) list.add(cur);
        } catch (Exception ignored) {}
        return list;
    }

    public static Set<String> readProfiles() {
        Set<String> names = new HashSet<>();
        try {
            for (String line : runCmd("netsh", "wlan", "show", "profiles").split("\\R"))
                if (line.contains("All User Profile")) {
                    String[] p = line.split(":", 2);
                    if (p.length > 1) names.add(p[1].trim());
                }
        } catch (Exception ignored) {}
        return names;
    }

    public static String readProfileAuth(String name) {
        try {
            for (String line : runCmd("netsh", "wlan", "show", "profile", "name=" + name).split("\\R"))
                if (line.trim().startsWith("Authentication")) return val(line.trim());
        } catch (Exception ignored) {}
        return "unknown";
    }

    public static boolean connectWifi(String ssid) {
        try {
            String out = runCmd("netsh", "wlan", "connect", "name=" + ssid).toLowerCase();
            // English Windows prints "completed successfully"; on other locales
            // fall back to "no error keyword present".
            return out.contains("success") || !(out.contains("error") || out.contains("not")
                    || out.contains("denied") || out.contains("fail"));
        } catch (Exception e) { return false; }
    }

    public static void disconnectWifi() {
        try { runCmd("netsh", "wlan", "disconnect"); } catch (Exception ignored) {}
    }

    /** Reads SSID + BSSID + state from a single `netsh wlan show interfaces` call. */
    public static Connection getConnection() {
        try {
            String out = runCmd("netsh", "wlan", "show", "interfaces");
            boolean connected = false;
            String ssid = null, bssid = null;
            for (String line : out.split("\\R")) {
                String t = line.trim();
                if (t.startsWith("State") && val(t).equalsIgnoreCase("connected")) connected = true;
                else if (t.startsWith("BSSID") || t.startsWith("AP BSSID")) bssid = val(t).toLowerCase().trim();
                else if (t.startsWith("SSID"))  ssid  = val(t);
            }
            if (!connected || ssid == null || ssid.isEmpty()) return new Connection(null, null);
            return new Connection(ssid, (bssid != null && !bssid.isEmpty()) ? bssid : null);
        } catch (Exception e) { return new Connection(null, null); }
    }

    public static String getConnectedSsidFast()  { return getConnection().ssid; }
    public static String getConnectedBssidFast() { return getConnection().bssid; }

    /** Polls until connected+BSSID appear together, or thread is interrupted (up to ~16 s). */
    public static String getConnectedBssid() {
        for (int attempt = 0; attempt < 8; attempt++) {
            try {
                Thread.sleep(2000);
                String bssid = getConnection().bssid;
                if (bssid != null) return bssid;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    public static void setProfileConnectionMode(String profile, String mode) {
        try { runCmd("netsh", "wlan", "set", "profileparameter", "name=" + profile, "connectionmode=" + mode); }
        catch (Exception ignored) {}
    }

    public static String val(String line) {
        int i = line.indexOf(':');
        return i < 0 ? line.trim() : line.substring(i + 1).trim();
    }
}
