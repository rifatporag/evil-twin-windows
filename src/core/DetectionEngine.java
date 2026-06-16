package core;

import models.Network;
import models.TrustedProfile;

import java.util.*;
import java.util.function.Function;

public class DetectionEngine {

    /**
     * Risk-scores one observed access point.
     *
     * Enterprise-aware: large deployments (university campuses, offices)
     * legitimately broadcast one SSID from hundreds of BSSIDs. An unknown
     * BSSID is therefore split into two cases — same vendor with intact
     * security (ESS roam candidate, small weight) versus different/unknown
     * vendor or downgraded security (the actual twin signal, large weight).
     */
    public static void assess(Network n, Set<String> savedProfiles,
                              Map<String, List<TrustedProfile>> trustedProfiles,
                              Map<String, String> profileAuth,
                              Function<String, String> vendorOf) {
        assess(n, savedProfiles, trustedProfiles, profileAuth, vendorOf, null);
    }

    /**
     * @param liveContext set of neighbor BSSIDs currently visible (STAPA
     *                    spatial factor); null disables the context check.
     */
    public static void assess(Network n, Set<String> savedProfiles,
                              Map<String, List<TrustedProfile>> trustedProfiles,
                              Map<String, String> profileAuth,
                              Function<String, String> vendorOf,
                              Set<String> liveContext) {
        n.riskScore = 0;
        n.warnings.clear();
        n.contextSim = -1;
        boolean isSaved = savedProfiles.contains(n.ssid);

        List<TrustedProfile> tps = trustedProfiles.get(n.ssid);
        TrustedProfile matched = null;
        if (tps != null)
            for (TrustedProfile tp : tps)
                if (tp.bssid.equalsIgnoreCase(n.bssid)) { matched = tp; break; }

        boolean roamCandidate = false;
        if (tps != null && !tps.isEmpty() && matched == null) {
            roamCandidate = isEssRoamCandidate(n.vendor, n.auth, tps, vendorOf);
            if (roamCandidate) {
                n.riskScore += Constants.W_ROAM;
                n.warnings.add("Unenrolled AP of trusted network — same vendor, security intact (ESS roam candidate)");
            } else if (isSaved) {
                n.riskScore += Constants.W_BSSID;
                n.warnings.add("Unknown hardware broadcasting trusted SSID (BSSID/vendor mismatch)");
            }
        }

        String expAuth = (matched != null && !matched.auth.isEmpty())
                ? matched.auth : profileAuth.getOrDefault(n.ssid, null);
        if (expAuth == null && tps != null && !tps.isEmpty())
            expAuth = strongestAuth(tps);
        if (expAuth != null && authLevel(n.auth) < authLevel(expAuth)) {
            n.riskScore += Constants.W_AUTH;
            n.warnings.add("Security downgrade: " + n.auth + " < " + expAuth);
        }

        if (matched != null && !matched.encryption.isEmpty() && !n.encryption.isEmpty()
                && !matched.encryption.equalsIgnoreCase(n.encryption)) {
            n.riskScore += 10;
            n.warnings.add("Encryption changed: " + n.encryption + " (was " + matched.encryption + ")");
        }

        // Standing next to a legitimate campus AP gives >90% too — this is a
        // weak corroborating signal, never raised for a recognised ESS member.
        int pct = parseSignal(n.signal);
        if (pct > 90 && !roamCandidate && matched == null) {
            n.riskScore += Constants.W_SIGNAL;
            n.warnings.add("Unusually strong signal (" + n.signal + ") — transmitter very close");
        }

        String expCh = matched != null && !matched.channel.isEmpty() ? matched.channel : null;
        if (isSaved && expCh != null && !n.channel.isEmpty() && !n.channel.equals(expCh)) {
            n.riskScore += Constants.W_CHANNEL;
            n.warnings.add("Channel changed: " + n.channel + " (was " + expCh + ")");
        }

        if (matched != null && !matched.radioType.isEmpty() && !n.radioType.isEmpty()
                && !matched.radioType.equalsIgnoreCase(n.radioType)) {
            n.riskScore += 5;
            n.warnings.add("Radio type changed: " + n.radioType + " (was " + matched.radioType + ")");
        }

        if (n.auth.toLowerCase().contains("open")) {
            n.riskScore += Constants.W_OPEN;
            n.warnings.add("Open network (no password)");
        }

        if (isSaved && "Unknown".equals(n.vendor) && tps != null && !tps.isEmpty() && !roamCandidate) {
            n.riskScore += 5;
            n.warnings.add("Unrecognized hardware vendor");
        }

        // STAPA spatial factor: a fingerprinted SSID appearing in an RF
        // neighborhood that doesn't match any enrolled location is physically
        // elsewhere — a strong twin signal that survives even exact BSSID
        // spoofing. Corroborates Real One when it matches.
        if (tps != null && !tps.isEmpty() && liveContext != null) {
            double sim = ContextEngine.bestContextSimilarity(tps, liveContext);
            n.contextSim = sim;
            if (ContextEngine.isLocationMismatch(sim)) {
                n.riskScore += Constants.W_CONTEXT;
                n.warnings.add(String.format(
                        "RF location mismatch (context-leash break, %.0f%% neighbor overlap)", sim * 100));
            }
        }

        n.riskLevel = n.riskScore >= Constants.THRESH_HIGH ? "HIGH"
                    : n.riskScore >= Constants.THRESH_MED  ? "MEDIUM" : "LOW";
    }

    // ── Badge classification ──────────────────────────────────────────────────

    /** Scan-path classification: vendor AND auth of the candidate are known. */
    public static String computeStatus(Network n, Set<String> savedProfiles,
                                       Map<String, List<TrustedProfile>> trustedProfiles,
                                       Function<String, String> vendorOf) {
        return classify(n.ssid, n.bssid, n.vendor, n.auth, savedProfiles, trustedProfiles, vendorOf);
    }

    /** Poller-path classification: only SSID + BSSID are known (auth unchecked). */
    public static String computeStatusFromStrings(String ssid, String bssid,
                                                  Set<String> savedProfiles,
                                                  Map<String, List<TrustedProfile>> trustedProfiles,
                                                  Function<String, String> vendorOf) {
        if (ssid == null || bssid == null) return "";
        return classify(ssid, bssid, vendorOf.apply(bssid), null, savedProfiles, trustedProfiles, vendorOf);
    }

    private static String classify(String ssid, String bssid, String candidateVendor,
                                   String candidateAuth, Set<String> savedProfiles,
                                   Map<String, List<TrustedProfile>> trustedProfiles,
                                   Function<String, String> vendorOf) {
        List<TrustedProfile> tps = trustedProfiles.get(ssid);
        if (tps != null && !tps.isEmpty()) {
            for (TrustedProfile tp : tps)
                if (tp.bssid.equalsIgnoreCase(bssid)) return "Real One";
            if (isEssRoamCandidate(candidateVendor, candidateAuth, tps, vendorOf))
                return "Roaming";
            if (savedProfiles.contains(ssid)) return "Evil Twin";
        }
        if (savedProfiles.contains(ssid)) return "Unverified";
        return "";
    }

    /**
     * True when an unknown BSSID looks like another member of the same
     * extended service set: its vendor matches the (known) vendor of the
     * already-trusted APs, and — when its auth is observable — security has
     * not been downgraded. Unknown vendors never qualify.
     */
    static boolean isEssRoamCandidate(String candidateVendor, String candidateAuth,
                                      List<TrustedProfile> tps,
                                      Function<String, String> vendorOf) {
        if (candidateVendor == null || candidateVendor.isEmpty()
                || "Unknown".equalsIgnoreCase(candidateVendor)) return false;
        boolean vendorMatch = false;
        for (TrustedProfile tp : tps) {
            String tv = vendorOf.apply(tp.bssid);
            if (tv != null && !"Unknown".equalsIgnoreCase(tv)
                    && tv.equalsIgnoreCase(candidateVendor)) { vendorMatch = true; break; }
        }
        if (!vendorMatch) return false;
        if (candidateAuth != null) {
            String exp = strongestAuth(tps);
            if (exp != null && authLevel(candidateAuth) < authLevel(exp)) return false;
        }
        return true;
    }

    private static String strongestAuth(List<TrustedProfile> tps) {
        String best = null;
        for (TrustedProfile tp : tps)
            if (!tp.auth.isEmpty() && (best == null || authLevel(tp.auth) > authLevel(best)))
                best = tp.auth;
        return best;
    }

    /**
     * Duplicate-SSID warning, heterogeneity-aware: a uniform enterprise ESS
     * (hundreds of same-vendor, same-auth Cisco APs) is normal and silent;
     * the warning fires only when same-SSID APs DISAGREE on hardware vendor
     * or security suite — the visible signature of a co-resident twin.
     */
    public static void checkDuplicates(List<Network> networks, Set<String> savedProfiles) {
        Map<String, Set<String>> vendors = new HashMap<>();
        Map<String, Set<String>> auths   = new HashMap<>();
        Map<String, Integer>     cnt     = new HashMap<>();
        for (Network n : networks) {
            cnt.merge(n.ssid, 1, Integer::sum);
            vendors.computeIfAbsent(n.ssid, k -> new HashSet<>()).add(n.vendor.toLowerCase());
            auths.computeIfAbsent(n.ssid, k -> new HashSet<>()).add(n.auth.toLowerCase());
        }
        for (Network n : networks) {
            if (!savedProfiles.contains(n.ssid) || cnt.getOrDefault(n.ssid, 0) < 2) continue;
            boolean mixedVendor = vendors.get(n.ssid).size() > 1;
            boolean mixedAuth   = auths.get(n.ssid).size() > 1;
            if ((mixedVendor || mixedAuth)
                    && !n.warnings.contains("Same-SSID APs with inconsistent hardware/security (evil twin indicator)")) {
                n.warnings.add("Same-SSID APs with inconsistent hardware/security (evil twin indicator)");
            }
        }
    }

    public static int parseSignal(String s) {
        if (s == null) return 0;
        try { return Integer.parseInt(s.replace("%", "").trim()); } catch (Exception e) { return 0; }
    }

    public static int authLevel(String a) {
        if (a == null) return 0;
        a = a.toUpperCase();
        if (a.contains("WPA3") || a.contains("SAE")) return 4;
        if (a.contains("WPA2") || a.contains("RSN")) return 3;
        if (a.contains("WPA"))  return 2;
        if (a.contains("WEP"))  return 1;
        return 0;
    }
}
