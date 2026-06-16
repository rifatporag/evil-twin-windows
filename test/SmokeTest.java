import core.Constants;
import core.ContextEngine;
import core.DetectionEngine;
import core.DnsValidator;
import core.GatewayValidator;
import models.Network;
import models.TrustedProfile;

import java.util.*;

public class SmokeTest {
    static int fails = 0;
    static void check(boolean ok, String name) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        // CSV round-trip with comma + quote in SSID
        Network n = new Network();
        n.ssid = "Cafe, \"Best\" WiFi"; n.bssid = "AA:BB:CC:DD:EE:FF";
        n.auth = "WPA2-Personal"; n.encryption = "CCMP"; n.radioType = "802.11ax";
        n.channel = "36"; n.networkType = "Infrastructure";
        TrustedProfile tp = TrustedProfile.from(n);
        tp.gatewayMac = "a4:2b:b0:11:22:33";
        TrustedProfile back = TrustedProfile.fromCsv(tp.toCsv());
        check(back != null && back.ssid.equals(n.ssid) && back.bssid.equals("aa:bb:cc:dd:ee:ff")
                && back.auth.equals("WPA2-Personal") && back.channel.equals("36")
                && back.gatewayMac.equals("a4:2b:b0:11:22:33"), "CSV round-trip (incl. gateway MAC)");

        // Legacy 3-field CSV still parses
        TrustedProfile legacy = TrustedProfile.fromCsv("Home,11:22:33:44:55:66,6");
        check(legacy != null && legacy.channel.equals("6"), "Legacy CSV");

        // 7-field CSV from v3.0 (pre-gateway) still parses
        TrustedProfile v30 = TrustedProfile.fromCsv("Home,11:22:33:44:55:66,WPA2-Personal,CCMP,802.11n,6,Infrastructure");
        check(v30 != null && v30.networkType.equals("Infrastructure") && v30.gatewayMac.isEmpty(), "v3.0 CSV");

        // Gateway discovery (environment-dependent — informational, not asserted)
        System.out.println("INFO gateway IP : " + GatewayValidator.getGatewayIp());
        System.out.println("INFO gateway MAC: " + GatewayValidator.getGatewayMac());

        // Private IP ranges
        check(DnsValidator.isPrivateIp("172.20.1.1"),  "172.20 private");
        check(DnsValidator.isPrivateIp("100.100.1.1"), "CGNAT private");
        check(!DnsValidator.isPrivateIp("100.20.1.1"), "100.20 public");
        check(!DnsValidator.isPrivateIp("8.8.8.8"),    "8.8.8.8 public");

        // Vendor lookup stub: maps full BSSIDs to vendors
        Map<String, String> vmap = new HashMap<>();
        vmap.put("11:22:33:44:55:66", "TP-Link");      // trusted home AP
        vmap.put("aa:00:00:00:00:01", "Cisco");        // trusted campus AP 1
        vmap.put("aa:00:00:00:00:02", "Cisco");        // trusted campus AP 2
        vmap.put("aa:00:00:00:00:99", "Cisco");        // unenrolled campus AP (roam)
        vmap.put("de:ad:be:ef:00:01", "Unknown");      // attacker laptop
        java.util.function.Function<String, String> vendorOf =
                b -> vmap.getOrDefault(b == null ? "" : b.toLowerCase(), "Unknown");

        // Detection: trusted BSSID = Real One; other BSSID on saved SSID = Evil Twin
        Map<String, List<TrustedProfile>> trust = new HashMap<>();
        trust.put("Home", new ArrayList<>(List.of(legacy)));
        Set<String> saved = Set.of("Home", "CampusWiFi");
        check("Real One".equals(DetectionEngine.computeStatusFromStrings(
                "Home", "11:22:33:44:55:66", saved, trust, vendorOf)), "Real One badge");
        check("Evil Twin".equals(DetectionEngine.computeStatusFromStrings(
                "Home", "de:ad:be:ef:00:01", saved, trust, vendorOf)), "Evil Twin badge");
        check("".equals(DetectionEngine.computeStatusFromStrings(
                "Stranger", "de:ad:be:ef:00:02", saved, trust, vendorOf)), "Unknown SSID no badge");

        // ── Enterprise ESS (campus) scenarios ────────────────────────────────
        TrustedProfile campus1 = TrustedProfile.fromCsv(
                "CampusWiFi,aa:00:00:00:00:01,WPA2-Enterprise,CCMP,802.11ax,36,Infrastructure");
        TrustedProfile campus2 = TrustedProfile.fromCsv(
                "CampusWiFi,aa:00:00:00:00:02,WPA2-Enterprise,CCMP,802.11ax,149,Infrastructure");
        trust.put("CampusWiFi", new ArrayList<>(List.of(campus1, campus2)));

        // Unenrolled same-vendor AP = Roaming, NOT Evil Twin
        check("Roaming".equals(DetectionEngine.computeStatusFromStrings(
                "CampusWiFi", "aa:00:00:00:00:99", saved, trust, vendorOf)), "Campus roam badge");
        // Unknown-vendor AP on campus SSID = still Evil Twin
        check("Evil Twin".equals(DetectionEngine.computeStatusFromStrings(
                "CampusWiFi", "de:ad:be:ef:00:01", saved, trust, vendorOf)), "Campus twin badge");

        // Roam candidate risk must stay LOW even with strong signal
        Network roam = new Network();
        roam.ssid = "CampusWiFi"; roam.bssid = "aa:00:00:00:00:99"; roam.vendor = "Cisco";
        roam.auth = "WPA2-Enterprise"; roam.encryption = "CCMP"; roam.signal = "96%"; roam.channel = "44";
        Map<String,String> paC = Map.of("CampusWiFi", "WPA2-Enterprise", "Home", "WPA2-Personal");
        DetectionEngine.assess(roam, saved, trust, paC, vendorOf);
        check("LOW".equals(roam.riskLevel),
                "Campus roam LOW risk (score=" + roam.riskScore + ")");

        // Same vendor but DOWNGRADED security = not a roam candidate, HIGH
        Network downg = new Network();
        downg.ssid = "CampusWiFi"; downg.bssid = "aa:00:00:00:00:99"; downg.vendor = "Cisco";
        downg.auth = "Open"; downg.encryption = "None"; downg.signal = "96%";
        DetectionEngine.assess(downg, saved, trust, paC, vendorOf);
        check("HIGH".equals(downg.riskLevel) && !"Roaming".equals(
                DetectionEngine.computeStatus(downg, saved, trust, vendorOf)),
                "Downgraded same-vendor AP HIGH (score=" + downg.riskScore + ")");

        // Duplicate-SSID warning: uniform ESS silent, heterogeneous flagged
        Network c1 = new Network(); c1.ssid="CampusWiFi"; c1.bssid="aa:00:00:00:00:01";
        c1.vendor="Cisco"; c1.auth="WPA2-Enterprise";
        Network c2 = new Network(); c2.ssid="CampusWiFi"; c2.bssid="aa:00:00:00:00:99";
        c2.vendor="Cisco"; c2.auth="WPA2-Enterprise";
        List<Network> ess = new ArrayList<>(List.of(c1, c2));
        DetectionEngine.checkDuplicates(ess, saved);
        check(c1.warnings.isEmpty() && c2.warnings.isEmpty(), "Uniform ESS no duplicate warning");
        Network rogue = new Network(); rogue.ssid="CampusWiFi"; rogue.bssid="de:ad:be:ef:00:01";
        rogue.vendor="Unknown"; rogue.auth="Open";
        ess.add(rogue);
        DetectionEngine.checkDuplicates(ess, saved);
        check(!rogue.warnings.isEmpty(), "Heterogeneous duplicate flagged");

        // ── Home scenarios (regression) ──────────────────────────────────────
        // Risk scoring: BSSID mismatch + auth downgrade should be HIGH
        Network evil = new Network();
        evil.ssid = "Home"; evil.bssid = "de:ad:be:ef:00:01"; evil.vendor = "Unknown";
        evil.auth = "Open"; evil.encryption = "None"; evil.signal = "95%"; evil.channel = "11";
        DetectionEngine.assess(evil, saved, trust, paC, vendorOf);
        check("HIGH".equals(evil.riskLevel) && evil.riskScore >= 50,
                "Evil twin risk HIGH (score=" + evil.riskScore + ")");

        // ── STAPA spatial factor (RF context-leashing) ───────────────────────
        // Jaccard maths
        Set<String> A = new HashSet<>(List.of("a","b","c","d"));
        Set<String> B = new HashSet<>(List.of("a","b","c","d"));
        check(ContextEngine.jaccard(A, B) == 1.0, "Jaccard identical = 1.0");
        Set<String> C = new HashSet<>(List.of("a","b","x","y"));
        check(Math.abs(ContextEngine.jaccard(A, C) - (2.0/6.0)) < 1e-9, "Jaccard half-overlap");
        check(ContextEngine.jaccard(A, new HashSet<>(List.of("z"))) == 0.0, "Jaccard disjoint = 0.0");

        // CSV round-trip preserves context set + RTT baseline
        TrustedProfile ctxTp = new TrustedProfile();
        ctxTp.ssid="Home"; ctxTp.bssid="11:22:33:44:55:66"; ctxTp.gatewayMac="aa:bb:cc:00:11:22";
        ctxTp.gwRttMs = 7;
        ctxTp.context = new LinkedHashSet<>(List.of("aa:11:22:33:44:01","aa:11:22:33:44:02","cc:99:88:77:66:55"));
        TrustedProfile ctxBack = TrustedProfile.fromCsv(ctxTp.toCsv());
        check(ctxBack.gwRttMs == 7 && ctxBack.context.size() == 3
                && ctxBack.context.contains("cc:99:88:77:66:55"), "STAPA CSV round-trip (context+RTT)");

        // Real One at the WRONG location (context-leash break) gains risk
        TrustedProfile homeTp = TrustedProfile.fromCsv(
                "Home,11:22:33:44:55:66,WPA2-Personal,CCMP,802.11ax,6,Infrastructure,"
                + "aa:bb:cc:00:11:22,n1;n2;n3;n4;n5,7");
        Map<String,List<TrustedProfile>> trustCtx = new HashMap<>();
        trustCtx.put("Home", new ArrayList<>(List.of(homeTp)));
        Set<String> savedH = Set.of("Home");
        java.util.function.Function<String,String> vOf = b -> "TP-Link";

        Network hereOk = new Network();
        hereOk.ssid="Home"; hereOk.bssid="11:22:33:44:55:66"; hereOk.vendor="TP-Link"; hereOk.auth="WPA2-Personal";
        Set<String> sameLoc = new HashSet<>(List.of("n1","n2","n3","n4","n5"));
        DetectionEngine.assess(hereOk, savedH, trustCtx, Map.of(), vOf, sameLoc);
        check("LOW".equals(hereOk.riskLevel) && hereOk.contextSim == 1.0,
                "Real One at home location LOW (ctx=" + hereOk.contextSim + ")");

        Network elsewhere = new Network();
        elsewhere.ssid="Home"; elsewhere.bssid="11:22:33:44:55:66"; elsewhere.vendor="TP-Link"; elsewhere.auth="WPA2-Personal";
        Set<String> farLoc = new HashSet<>(List.of("z1","z2","z3","z4","z5"));
        DetectionEngine.assess(elsewhere, savedH, trustCtx, Map.of(), vOf, farLoc);
        check(elsewhere.riskScore >= Constants.W_CONTEXT && ContextEngine.isLocationMismatch(elsewhere.contextSim),
                "BSSID-cloned twin at wrong location flagged (score=" + elsewhere.riskScore
                + ", ctx=" + String.format("%.2f", elsewhere.contextSim) + ")");

        // Too few enrolled neighbors → context check not applicable (no penalty)
        TrustedProfile thinCtx = TrustedProfile.fromCsv(
                "Home,11:22:33:44:55:66,WPA2-Personal,CCMP,802.11ax,6,Infrastructure,aa:bb:cc:00:11:22,n1;n2,7");
        Map<String,List<TrustedProfile>> trustThin = new HashMap<>();
        trustThin.put("Home", new ArrayList<>(List.of(thinCtx)));
        Network thinN = new Network();
        thinN.ssid="Home"; thinN.bssid="11:22:33:44:55:66"; thinN.vendor="TP-Link"; thinN.auth="WPA2-Personal";
        DetectionEngine.assess(thinN, savedH, trustThin, Map.of(), vOf, farLoc);
        check("LOW".equals(thinN.riskLevel) && thinN.contextSim < 0,
                "Sparse context = check skipped (ctx=" + thinN.contextSim + ")");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILURES");
        System.exit(fails);
    }
}
