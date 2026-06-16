package core;

import models.Network;
import models.TrustedProfile;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * STAPA spatial factor — RF context leashing (after Gonzales et al., 2010),
 * realized passively from the ordinary OS scan with no protocol change or
 * crowd-sourcing server.
 *
 * A location is fingerprinted by the SET of neighbor BSSIDs co-visible with
 * a trusted AP at enrollment. When that SSID is later seen with a sharply
 * different neighbor set, the access point is physically elsewhere — the
 * signature of a twin operating away from the legitimate AP's location.
 * Similarity is the Jaccard index of the two BSSID sets.
 */
public class ContextEngine {

    /** Neighbor BSSIDs visible right now, excluding the AP itself. */
    public static Set<String> captureContext(String selfBssid, List<Network> scan) {
        Set<String> ctx = new HashSet<>();
        for (Network n : scan) {
            if (n.bssid == null || n.bssid.isEmpty()) continue;
            if (selfBssid != null && n.bssid.equalsIgnoreCase(selfBssid)) continue;
            ctx.add(n.bssid.toLowerCase());
        }
        return ctx;
    }

    /** Jaccard similarity |A∩B| / |A∪B|; 1.0 for two empty sets. */
    public static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) return 1.0;
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        if (union.isEmpty()) return 1.0;
        int inter = 0;
        for (String x : a) if (b.contains(x)) inter++;
        return (double) inter / union.size();
    }

    /**
     * Best context match for an SSID across its fingerprints, against the
     * current neighbor set. Returns the highest Jaccard among profiles that
     * carry enough enrolled neighbors to be meaningful, or -1 if no profile
     * has a usable context (check not applicable).
     */
    public static double bestContextSimilarity(List<TrustedProfile> tps, Set<String> liveContext) {
        double best = -1;
        for (TrustedProfile tp : tps) {
            if (tp.context == null || tp.context.size() < Constants.CONTEXT_MIN_PEERS) continue;
            double j = jaccard(tp.context, liveContext);
            if (j > best) best = j;
        }
        return best;
    }

    /** True when a context similarity score indicates a location mismatch. */
    public static boolean isLocationMismatch(double similarity) {
        return similarity >= 0 && similarity < Constants.CONTEXT_MIN_JACCARD;
    }
}
