package core;

import models.Network;

import java.awt.Color;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;

public class NetworkMonitor {
    private final FingerprintStore          store;
    private final FirewallManager           firewall;
    private final BiConsumer<String, Color> logger;
    private final BiConsumer<String, String> onConnectionChange;
    private final Supplier<Set<String>>     savedProfilesGetter;

    private volatile Thread statusPoller;
    private volatile Thread connMonitor;
    private volatile String lastSsid  = " INIT";
    private volatile String lastBssid = " INIT";

    // Deauthentication-flood heuristic: timestamps of recent involuntary drops
    private static final int  DEAUTH_WINDOW_MS = 90_000;
    private static final int  DEAUTH_THRESHOLD = 3;
    private final java.util.ArrayDeque<Long> recentDrops = new java.util.ArrayDeque<>();
    private volatile long lastDeauthAlert = 0;
    private volatile Runnable onDeauthSuspected;

    public NetworkMonitor(FingerprintStore store,
                          FirewallManager firewall,
                          BiConsumer<String, Color> logger,
                          BiConsumer<String, String> onConnectionChange,
                          Supplier<Set<String>> savedProfilesGetter) {
        this.store               = store;
        this.firewall            = firewall;
        this.logger              = logger;
        this.onConnectionChange  = onConnectionChange;
        this.savedProfilesGetter = savedProfilesGetter;
    }

    public void setOnDeauthSuspected(Runnable r) { this.onDeauthSuspected = r; }

    private volatile java.util.function.Function<String, String> vendorLookup = b -> "Unknown";

    public void setVendorLookup(java.util.function.Function<String, String> f) {
        if (f != null) this.vendorLookup = f;
    }

    /** Call when a connected→disconnected transition is observed. */
    private void recordDrop() {
        long now = System.currentTimeMillis();
        synchronized (recentDrops) {
            recentDrops.addLast(now);
            while (!recentDrops.isEmpty() && now - recentDrops.peekFirst() > DEAUTH_WINDOW_MS)
                recentDrops.pollFirst();
            if (recentDrops.size() >= DEAUTH_THRESHOLD && now - lastDeauthAlert > DEAUTH_WINDOW_MS) {
                lastDeauthAlert = now;
                SwingUtilities.invokeLater(() -> {
                    logger.accept("[!!!] " + recentDrops.size() + " Wi-Fi drops within "
                            + (DEAUTH_WINDOW_MS / 1000) + "s — possible DEAUTHENTICATION ATTACK in progress.",
                            Constants.C_HIGH);
                    logger.accept("      An attacker may be forcing you off the real AP toward an evil twin. "
                            + "Do not reconnect to unverified networks.", Constants.C_HIGH);
                    if (onDeauthSuspected != null) onDeauthSuspected.run();
                });
            }
        }
    }

    public void startStatusPoller() {
        if (statusPoller != null) statusPoller.interrupt();
        lastSsid  = " INIT";
        lastBssid = " INIT";
        statusPoller = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                WifiService.Connection conn = WifiService.getConnection();
                String ssid  = conn.ssid;
                String bssid = conn.bssid;
                if (ssid != null && bssid == null) {
                    // BSSID can lag the SSID by a moment during association
                    try { Thread.sleep(1500); } catch (InterruptedException e) { break; }
                    bssid = WifiService.getConnectedBssidFast();
                }

                boolean changed = !Objects.equals(ssid, lastSsid) || !Objects.equals(bssid, lastBssid);
                if (changed) {
                    String prevSsid = lastSsid;
                    lastSsid  = ssid;
                    lastBssid = bssid;
                    // connected → disconnected transition (not startup, not a roam)
                    if (ssid == null && prevSsid != null && !prevSsid.equals(" INIT"))
                        recordDrop();
                    final String fs = ssid, fb = bssid;
                    final String badge = computeStatus(ssid, bssid);

                    SwingUtilities.invokeLater(() -> {
                        if (onConnectionChange != null) onConnectionChange.accept(fs, fb);

                        if (fs == null) {
                            logger.accept("[INFO] Wi-Fi disconnected.", Constants.C_SUBTEXT);
                            firewall.allowFirewall();
                        } else if ("Evil Twin".equals(badge)) {
                            logger.accept("[!!!] STATUS MONITOR: Connected to EVIL TWIN '"
                                    + fs + "'  [" + fb + "]! Blocking firewall.", Constants.C_HIGH);
                            firewall.blockFirewall();
                        } else if ("Real One".equals(badge)) {
                            logger.accept("[OK] Status monitor: connected to verified '"
                                    + fs + "'  [" + fb + "].", Constants.C_LOW);
                            if (firewall.isBlocked()) firewall.forceAllowFirewall();
                        } else if ("Roaming".equals(badge)) {
                            logger.accept("[ROAM] Status monitor: roamed to unenrolled AP of trusted '"
                                    + fs + "'  [" + fb + "] — same vendor, verifying...", Constants.C_TEAL);
                            // Not blocked, not auto-cleared: post-connect checks
                            // decide whether this AP gets enrolled.
                        } else if ("Unverified".equals(badge)) {
                            logger.accept("[?] Status monitor: connected to unverified '"
                                    + fs + "'  [" + (fb != null ? fb : "?") + "]"
                                    + (firewall.isBlockedByThreat() ? " — firewall stays blocked." : "."),
                                    Constants.C_MED);
                        } else if (fs != null) {
                            logger.accept("[INFO] Status monitor: connected to '"
                                    + fs + "'  [" + (fb != null ? fb : "?") + "] (no fingerprint).",
                                    Constants.C_SUBTEXT);
                        }
                    });
                }
                try { Thread.sleep(Constants.POLL_INTERVAL_MS); } catch (InterruptedException e) { break; }
            }
        }, "status-poller");
        statusPoller.setDaemon(true);
        statusPoller.start();
    }

    public void startConnMonitor(Network expected, Runnable onHijack) {
        if (connMonitor != null) connMonitor.interrupt();
        connMonitor = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try { Thread.sleep(15000); } catch (InterruptedException e) { break; }
                // Fast check first; retry once if null (transient association)
                String cur = WifiService.getConnectedBssidFast();
                if (cur == null) {
                    try { Thread.sleep(2000); } catch (InterruptedException e) { break; }
                    cur = WifiService.getConnectedBssidFast();
                }
                if (cur == null) continue;

                Set<String> trusted = store.trustedBssidsFor(expected.ssid);
                if (!trusted.isEmpty() && !trusted.contains(cur)) {
                    // Same-vendor migration is normal 802.11 roaming inside an
                    // enterprise ESS — let the status poller verify and enroll
                    // it. Only a vendor-mismatched migration is a hijack.
                    String badge = DetectionEngine.computeStatusFromStrings(
                            expected.ssid, cur,
                            savedProfilesGetter != null ? savedProfilesGetter.get() : Collections.emptySet(),
                            store.getProfiles(), vendorLookup);
                    if ("Roaming".equals(badge)) {
                        final String roamedTo = cur;
                        SwingUtilities.invokeLater(() ->
                            logger.accept("[ROAM] BSSID moved to same-vendor AP " + roamedTo
                                    + " (ESS roam) — verification in progress.", Constants.C_TEAL));
                        continue;
                    }
                    final String hijackedTo = cur;
                    SwingUtilities.invokeLater(() -> {
                        logger.accept("[!!!] HIJACK — BSSID silently changed to " + hijackedTo + ". Disconnecting!", Constants.C_HIGH);
                        firewall.blockFirewall();
                        if (onHijack != null) onHijack.run();
                    });
                    break;
                }
            }
        }, "conn-monitor");
        connMonitor.setDaemon(true);
        connMonitor.start();
    }

    public void stopConnMonitor() {
        if (connMonitor != null) { connMonitor.interrupt(); connMonitor = null; }
    }

    /** Reset poller state so the next 4s tick re-evaluates the current connection. */
    public void forceReevaluate() {
        lastSsid  = " INIT";
        lastBssid = " INIT";
    }

    private String computeStatus(String ssid, String bssid) {
        if (ssid == null || bssid == null) return "";
        Set<String> saved = savedProfilesGetter != null ? savedProfilesGetter.get() : Collections.emptySet();
        return DetectionEngine.computeStatusFromStrings(ssid, bssid, saved, store.getProfiles(), vendorLookup);
    }
}
