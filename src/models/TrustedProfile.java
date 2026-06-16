package models;

import java.util.ArrayList;
import java.util.List;

public class TrustedProfile {
    public String ssid = "", bssid = "", auth = "", encryption = "";
    public String radioType = "", channel = "", networkType = "";
    public String gatewayMac = "";
    /** RF context leash: BSSIDs of neighboring networks visible at enrollment. */
    public java.util.Set<String> context = new java.util.LinkedHashSet<>();
    /** Path-latency baseline: median gateway RTT (ms) at enrollment, -1 unknown. */
    public int gwRttMs = -1;

    public static TrustedProfile from(Network n) {
        TrustedProfile tp  = new TrustedProfile();
        tp.ssid        = n.ssid;
        tp.bssid       = n.bssid.toLowerCase().trim();
        tp.auth        = n.auth;
        tp.encryption  = n.encryption;
        tp.radioType   = n.radioType;
        tp.channel     = n.channel;
        tp.networkType = n.networkType;
        return tp;
    }

    public static TrustedProfile fromCsv(String line) {
        List<String> p = splitCsv(line);
        if (p.size() < 2) return null;
        TrustedProfile tp = new TrustedProfile();
        tp.ssid  = p.get(0).trim();
        tp.bssid = p.get(1).trim().toLowerCase();
        if (p.size() <= 3) {
            tp.channel = p.size() > 2 ? p.get(2).trim() : "";
        } else {
            tp.auth        = p.get(2).trim();
            tp.encryption  = p.get(3).trim();
            tp.radioType   = p.size() > 4 ? p.get(4).trim() : "";
            tp.channel     = p.size() > 5 ? p.get(5).trim() : "";
            tp.networkType = p.size() > 6 ? p.get(6).trim() : "";
            tp.gatewayMac  = p.size() > 7 ? p.get(7).trim().toLowerCase() : "";
            if (p.size() > 8 && !p.get(8).isBlank())
                for (String b : p.get(8).split(";"))
                    if (!b.isBlank()) tp.context.add(b.trim().toLowerCase());
            if (p.size() > 9) {
                try { tp.gwRttMs = Integer.parseInt(p.get(9).trim()); }
                catch (Exception ignored) {}
            }
        }
        return tp;
    }

    public String toCsv() {
        return String.join(",", quote(ssid), bssid, auth, encryption, radioType, channel,
                networkType, gatewayMac, String.join(";", context), String.valueOf(gwRttMs));
    }

    // RFC-4180-style quoting, only needed for the free-text SSID field
    private static String quote(String s) {
        if (s.contains(",") || s.contains("\""))
            return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    private static List<String> splitCsv(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                    else inQuotes = false;
                } else cur.append(c);
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                out.add(cur.toString());
                cur.setLength(0);
            } else cur.append(c);
        }
        out.add(cur.toString());
        return out;
    }
}
