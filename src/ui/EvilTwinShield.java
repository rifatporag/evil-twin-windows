package ui;

import core.*;
import models.Network;
import models.TrustedProfile;

import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;
import javax.swing.*;

public class EvilTwinShield extends JFrame {

    // ── Core services ─────────────────────────────────────────────────────────
    private final LogPanel         logPanel;
    private final FingerprintStore store;
    private final FirewallManager  firewall;
    private final VendorDatabase   vendorDb;
    private final AudioManager     audio;
    private final NetworkMonitor   monitor;

    // ── UI panels ─────────────────────────────────────────────────────────────
    private final HeaderPanel        headerPanel;
    private final StatusBar          statusBar;
    private final TablePanel         tablePanel;
    private final ButtonPanel        buttonPanel;
    private final NotificationHelper notifier;

    // ── Scan state ────────────────────────────────────────────────────────────
    private List<Network>      scannedNetworks = new ArrayList<>();
    private Set<String>        savedProfiles   = new HashSet<>();
    private Map<String,String> profileAuth     = new HashMap<>();
    private String             lastConnectedBadge = "";
    private String             lastThreatKey      = "";
    private final Set<String>  askedToTrust    = Collections.synchronizedSet(new HashSet<>());
    private int                nextScanSecs    = Constants.SCAN_INTERVAL_SECS;
    private javax.swing.Timer  scanTicker;
    private volatile boolean   scanInProgress  = false;

    // ── System tray ───────────────────────────────────────────────────────────
    private SystemTray tray;
    private TrayIcon   trayIcon;

    // ─────────────────────────────────────────────────────────────────────────
    public EvilTwinShield() {
        setTitle(Constants.APP_NAME);
        setSize(1200, 760);
        setMinimumSize(new Dimension(940, 600));
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setLocationRelativeTo(null);
        getContentPane().setBackground(Constants.C_BG);
        setLayout(new BorderLayout());
        setIconImage(NotificationHelper.createTrayImage(false));

        // Initialise service layer first (logger callback used by all services)
        logPanel  = new LogPanel();
        store     = new FingerprintStore(logPanel::log);
        firewall  = new FirewallManager(logPanel::log, this::onFirewallStatusChanged);
        vendorDb  = new VendorDatabase();
        audio     = new AudioManager(logPanel::log);
        monitor   = new NetworkMonitor(store, firewall, logPanel::log,
                                        this::onConnectionChange, () -> savedProfiles);
        monitor.setVendorLookup(vendorDb::lookupVendor);

        // Initialise UI panels
        headerPanel = new HeaderPanel();
        statusBar   = new StatusBar();
        tablePanel  = new TablePanel(this::onRowSelected);
        buttonPanel = new ButtonPanel();
        notifier    = new NotificationHelper(null);

        monitor.setOnDeauthSuspected(() -> {
            audio.playAlertSound();
            notifier.notify("🚨 Possible Deauthentication Attack!",
                    "Your Wi-Fi keeps dropping — an attacker may be forcing\n"
                    + "you off the real AP toward an evil twin.\n"
                    + "Only reconnect via [↗ Connect to Real].",
                    TrayIcon.MessageType.ERROR);
        });

        // Wire button actions
        buttonPanel.scanBtn.addActionListener(e -> doScan());
        buttonPanel.connectBtn.addActionListener(e -> doSafeConnect());
        buttonPanel.connectRealBtn.addActionListener(e -> doConnectToReal());
        buttonPanel.disconnectBtn.addActionListener(e -> doDisconnect());
        buttonPanel.dnsBtn.addActionListener(e -> doDnsCheck());
        buttonPanel.trustBtn.addActionListener(e -> doTrustSelected());
        buttonPanel.untrustBtn.addActionListener(e -> doUntrustSelected());
        buttonPanel.blockFwBtn.addActionListener(e -> firewall.blockFirewall());
        buttonPanel.allowFwBtn.addActionListener(e -> firewall.forceAllowFirewall());

        // F5 = rescan
        getRootPane().registerKeyboardAction(e -> doScan(),
                KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);

        // Build layout
        add(headerPanel.getPanel(), BorderLayout.NORTH);
        add(buildCenter(),          BorderLayout.CENTER);
        add(statusBar.getPanel(),   BorderLayout.SOUTH);

        setupSystemTray();

        addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) {
                setVisible(false);
                notifier.notify("Evil Twin Shield",
                        "Still monitoring in background.\nDouble-click the tray icon to reopen.",
                        TrayIcon.MessageType.INFO);
            }
        });
        addWindowStateListener(e -> {
            if ((e.getNewState() & Frame.ICONIFIED) != 0)
                SwingUtilities.invokeLater(() -> { setVisible(false); setState(Frame.NORMAL); });
        });

        // Start services
        store.load();
        firewall.cleanupOnStartup();
        vendorDb.fetchAsync(logPanel::log);
        monitor.startStatusPoller();
        disableWindowsAutoConnect();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            firewall.restoreOnExit();
            enableWindowsAutoConnect();
        }, "cleanup-hook"));

        // Startup log messages
        log("Evil Twin Shield v" + Constants.APP_VERSION + " started — real-time monitoring active.", Constants.C_LOW);
        log("Data folder: " + Constants.DATA_DIR, Constants.C_SUBTEXT);
        log("Tip: select a network and click [★ Trust Selected] to fingerprint it. F5 rescans.", Constants.C_SUBTEXT);
        log("Minimize or close to run in background — notifications appear in the tray.", Constants.C_SUBTEXT);
        if (!AdminHelper.isAdminProcess()) {
            log("[WARN] Not running as administrator — firewall control is DISABLED.", Constants.C_HIGH);
            log("       Restart as administrator to enable firewall quarantine.", Constants.C_HIGH);
        }
        if (store.isEmpty()) {
            log("[WARN] No trusted profiles found — Evil Twin detection is inactive.", Constants.C_MED);
            log("       Connect to your real Wi-Fi, then click [★ Trust Selected] to enable.", Constants.C_MED);
        }

        // One ticker drives both the countdown display and the periodic scan,
        // so the countdown can never drift from the real scan schedule.
        scanTicker = new javax.swing.Timer(1000, e -> {
            nextScanSecs--;
            if (nextScanSecs <= 0) doScan();
            else headerPanel.setCountdown(nextScanSecs);
        });
        scanTicker.start();
        SwingUtilities.invokeLater(this::doScan);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  LAYOUT
    // ─────────────────────────────────────────────────────────────────────────
    private Component buildCenter() {
        JSplitPane bottom = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                buttonPanel.getPanel(), logPanel.getPanel());
        bottom.setDividerLocation(215);
        bottom.setDividerSize(3);
        bottom.setBorder(null);

        JSplitPane main = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                tablePanel.getPanel(), bottom);
        main.setDividerLocation(375);
        main.setDividerSize(3);
        main.setBorder(null);
        return main;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  SYSTEM TRAY
    // ─────────────────────────────────────────────────────────────────────────
    private void setupSystemTray() {
        if (!SystemTray.isSupported()) {
            log("System tray not supported on this platform.", Constants.C_MED);
            setDefaultCloseOperation(EXIT_ON_CLOSE);
            return;
        }
        tray = SystemTray.getSystemTray();

        PopupMenu popup = new PopupMenu();
        MenuItem showItem = new MenuItem("Show / Hide");
        MenuItem scanItem = new MenuItem("Scan Now");
        MenuItem exitItem = new MenuItem("Exit");
        showItem.addActionListener(e -> SwingUtilities.invokeLater(this::toggleVisibility));
        scanItem.addActionListener(e -> SwingUtilities.invokeLater(this::doScan));
        exitItem.addActionListener(e -> { cleanup(); System.exit(0); });
        popup.add(showItem); popup.addSeparator();
        popup.add(scanItem); popup.addSeparator();
        popup.add(exitItem);

        trayIcon = new TrayIcon(NotificationHelper.createTrayImage(false), "Evil Twin Shield — Monitoring", popup);
        trayIcon.setImageAutoSize(true);
        trayIcon.addActionListener(e -> SwingUtilities.invokeLater(() -> {
            setVisible(true); setState(Frame.NORMAL); toFront(); requestFocus();
        }));
        trayIcon.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1)
                    SwingUtilities.invokeLater(EvilTwinShield.this::toggleVisibility);
            }
        });
        try {
            tray.add(trayIcon);
            notifier.setTrayIcon(trayIcon);
        } catch (AWTException ex) {
            log("Could not add tray icon: " + ex.getMessage(), Constants.C_MED);
        }
    }

    private void toggleVisibility() {
        if (isVisible()) { setVisible(false); }
        else { setVisible(true); setState(Frame.NORMAL); toFront(); requestFocus(); }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  FIREWALL STATUS CALLBACK
    // ─────────────────────────────────────────────────────────────────────────
    private void onFirewallStatusChanged() {
        boolean blocked = firewall.isBlocked();
        SwingUtilities.invokeLater(() -> {
            headerPanel.updateFirewallIndicator(blocked);
            statusBar.updateFirewallBadge(blocked);
            if (blocked) {
                notifier.notify("🔴 Firewall Quarantine Active",
                        "All traffic blocked — Evil Twin protection active!\n" +
                        "Connect to your real network to restore.", TrayIcon.MessageType.ERROR);
            } else {
                notifier.notify("🟢 Firewall Restored",
                        "Traffic restored — quarantine lifted.", TrayIcon.MessageType.INFO);
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  CONNECTION CHANGE CALLBACK  (called by NetworkMonitor on EDT)
    // ─────────────────────────────────────────────────────────────────────────
    private void onConnectionChange(String ssid, String bssid) {
        if (ssid == null) {
            audio.stopSirenSound();
            lastConnectedBadge = "";
            statusBar.updateConnected(null, null, "");
            return;
        }
        String badge = computeBadge(ssid, bssid);
        statusBar.updateConnected(ssid, bssid, badge);

        if ("Evil Twin".equals(badge) && !"Evil Twin".equals(lastConnectedBadge)) {
            audio.startSirenSound();
            notifier.notify("🚨 Evil Twin Connection Detected!",
                    "You are connected to:\n" + ssid + " [" + bssid + "]\n"
                    + "This is NOT your real router!\nFirewall quarantine engaging.",
                    TrayIcon.MessageType.ERROR);
            if (trayIcon != null) trayIcon.setImage(NotificationHelper.createTrayImage(true));
        } else if (!"Evil Twin".equals(badge)) {
            audio.stopSirenSound();
        }
        lastConnectedBadge = badge;
        promptTrustIfNeeded(ssid, bssid, badge);
        if (!"Evil Twin".equals(badge)) runPostConnectChecks(ssid, bssid, badge);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  POST-CONNECT VERIFICATION  (immediate DNS + gateway MAC pinning check)
    // ─────────────────────────────────────────────────────────────────────────
    private final Map<String, Long> postCheckDone = new HashMap<>();

    /**
     * Runs immediately after ANY association (including ones made outside
     * the app and picked up by the poller): DNS + HTTPS validation, and for
     * fingerprinted networks a gateway-MAC comparison. Strong MITM evidence
     * on a trusted network triggers automatic quarantine.
     */
    private void runPostConnectChecks(String ssid, String bssid, String badge) {
        if (ssid == null || bssid == null) return;
        String key = ssid + " " + bssid.toLowerCase();
        Long last = postCheckDone.get(key);
        long now = System.currentTimeMillis();
        if (last != null && now - last < 120_000) return;   // debounce reassociation flaps
        postCheckDone.put(key, now);

        log("STAPA verifying '" + ssid + "' — DNS/HTTPS + gateway MAC + path RTT...", Constants.C_TEAL);
        new Thread(() -> {
            // Let DHCP/DNS settle for a moment after association
            try { Thread.sleep(2500); } catch (InterruptedException e) { return; }

            DnsValidator.ScanResult scan = DnsValidator.fullScan();

            // STAPA path attestation: gateway MAC + RTT vs the pinned baseline.
            // A twin relaying through a different uplink shifts both.
            String gwMismatch  = null;
            String rttMismatch = null;
            String liveGw      = null;
            boolean roamGwAgrees = true;
            if ("Real One".equals(badge)) {
                String expected = "";
                int    baseRtt  = -1;
                TrustedProfile self = null;
                for (TrustedProfile tp : store.getProfilesFor(ssid))
                    if (tp.bssid.equalsIgnoreCase(bssid)) { self = tp; expected = tp.gatewayMac; baseRtt = tp.gwRttMs; }
                if (expected != null && !expected.isEmpty()) {
                    liveGw = GatewayValidator.getGatewayMac();
                    if (liveGw != null && !liveGw.equalsIgnoreCase(expected))
                        gwMismatch = "Gateway MAC changed: " + liveGw + " (pinned: " + expected + ")";
                    // Path-latency check: only when a baseline exists and the
                    // gateway MAC still matches (otherwise gwMismatch covers it)
                    if (gwMismatch == null && baseRtt >= 0) {
                        int liveRtt = GatewayValidator.measureGatewayRttMs();
                        if (liveRtt >= 0 && liveRtt > baseRtt * Constants.RTT_RELAY_FACTOR
                                && liveRtt - baseRtt > Constants.RTT_RELAY_ABS_MS)
                            rttMismatch = "Gateway RTT " + liveRtt + "ms vs baseline " + baseRtt
                                    + "ms — extra relay hop (possible twin uplink)";
                    }
                } else {
                    captureGatewayMac(ssid, bssid);   // first verified visit — pin STAPA factors now
                }
            } else if ("Roaming".equals(badge)) {
                // Roamed campus AP: does this AP sit behind a gateway we've
                // already pinned for this network? Buildings/VLANs can differ,
                // so a mismatch downgrades to "ask the user", never quarantine.
                Set<String> pinned = new HashSet<>();
                for (TrustedProfile tp : store.getProfilesFor(ssid))
                    if (tp.gatewayMac != null && !tp.gatewayMac.isEmpty())
                        pinned.add(tp.gatewayMac.toLowerCase());
                liveGw = GatewayValidator.getGatewayMac();
                roamGwAgrees = pinned.isEmpty() || liveGw == null || pinned.contains(liveGw.toLowerCase());
            }

            final String fGw = gwMismatch;
            final String fRtt = rttMismatch;
            final String fLiveGw = liveGw;
            final boolean fRoamGwAgrees = roamGwAgrees;
            SwingUtilities.invokeLater(() -> {
                for (String ok : scan.okLines)      log("[ OK] " + ok, Constants.C_LOW);
                for (String i  : scan.inconclusive) log("[??] " + i,  Constants.C_MED);
                for (String i  : scan.issues)       log("[!!!] " + i, Constants.C_HIGH);
                if (fGw != null)                    log("[!!!] " + fGw + " — possible ARP spoofing or twin gateway!", Constants.C_HIGH);
                if (fRtt != null)                   log("[!!!] " + fRtt, Constants.C_HIGH);

                boolean mitmEvidence = !scan.clean() || fGw != null || fRtt != null;
                if (!mitmEvidence) {
                    if ("Roaming".equals(badge)) {
                        if (fRoamGwAgrees) {
                            autoEnrollRoamedAp(ssid, bssid, fLiveGw);
                        } else {
                            log("[?] Roamed AP '" + ssid + "' [" + bssid + "] verified clean but sits behind "
                                    + "an unpinned gateway (" + fLiveGw + ") — asking before enrolling.", Constants.C_MED);
                            notifier.showActionPopup("Roamed AP — different gateway",
                                    ssid + " [" + bssid + "]\npassed DNS verification, but its gateway ("
                                    + fLiveGw + ")\nis not one already pinned for this network\n"
                                    + "(normal across campus buildings/VLANs).\nTrust this AP?",
                                    Constants.C_TEAL, "★ Trust", "✕ Not now",
                                    () -> verifyAndTrust(ssid, bssid), null);
                        }
                        return;
                    }
                    log("[ OK] Connection to '" + ssid + "' verified clean.", Constants.C_LOW);
                    return;
                }

                if ("Real One".equals(badge)) {
                    // Trusted network behaving maliciously = strongest possible
                    // signal (BSSID-spoofed twin or on-network MITM). Contain.
                    log("[!!!] MITM EVIDENCE ON TRUSTED NETWORK — quarantining!", Constants.C_HIGH);
                    audio.playAlertSound();
                    firewall.blockFirewall();
                    notifier.notify("🚨 MITM on Trusted Network!",
                            ssid + " is fingerprinted but failing verification:\n• "
                            + String.join("\n• ", scan.issues)
                            + (fGw != null ? "\n• " + fGw : "")
                            + (fRtt != null ? "\n• " + fRtt : "")
                            + "\nFirewall quarantined.", TrayIcon.MessageType.ERROR);
                } else {
                    // Unverified network: could be a captive portal — warn loudly,
                    // let the user decide, don't brick a hotel login page.
                    notifier.notify("⚠ Network Failing Verification",
                            ssid + " [" + bssid + "]\n• " + String.join("\n• ", scan.issues)
                            + "\nThis may be a captive portal — or an evil twin intercepting traffic.\n"
                            + "Do not log into anything until it verifies clean.",
                            TrayIcon.MessageType.WARNING);
                }
            });
        }, "post-connect-check").start();
    }

    private String computeBadge(String ssid, String bssid) {
        if (ssid == null || bssid == null) return "";
        return DetectionEngine.computeStatusFromStrings(ssid, bssid, savedProfiles,
                store.getProfiles(), vendorDb::lookupVendor);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  SCAN
    // ─────────────────────────────────────────────────────────────────────────
    private void doScan() {
        if (scanInProgress) return;
        scanInProgress = true;
        nextScanSecs = Constants.SCAN_INTERVAL_SECS;
        buttonPanel.scanBtn.setEnabled(false);
        buttonPanel.scanBtn.setText("↻  Scanning...");
        headerPanel.setStatusScanning();
        headerPanel.setCountdown(nextScanSecs);

        new Thread(() -> {
            // All netsh calls stay off the EDT
            List<Network>      nets  = WifiService.scanWifi();
            Set<String>        profs = WifiService.readProfiles();
            Map<String,String> pa    = new HashMap<>();
            for (String p : profs) pa.put(p, WifiService.readProfileAuth(p));
            WifiService.Connection live = WifiService.getConnection();

            SwingUtilities.invokeLater(() -> {
                try { applyScanResults(nets, profs, pa, live); }
                finally {
                    scanInProgress = false;
                    buttonPanel.scanBtn.setEnabled(true);
                    buttonPanel.scanBtn.setText("↻  Scan Networks");
                }
            });
        }, "wifi-scan").start();
    }

    private void applyScanResults(List<Network> nets, Set<String> profs,
                                  Map<String,String> pa, WifiService.Connection live) {
        scannedNetworks = nets;
        savedProfiles   = profs;
        profileAuth     = pa;
        monitor.forceReevaluate();

        // STAPA spatial factor: the full set of BSSIDs visible this scan is
        // the live RF neighborhood each fingerprint's enrolled context is
        // compared against (each AP's own BSSID is excluded inside assess).
        Set<String> liveContext = ContextEngine.captureContext(null, scannedNetworks);
        for (Network n : scannedNetworks) {
            n.vendor = vendorDb.lookupVendor(n.bssid);
            Set<String> ctxForN = new HashSet<>(liveContext);
            ctxForN.remove(n.bssid.toLowerCase());
            DetectionEngine.assess(n, savedProfiles, store.getProfiles(), profileAuth,
                    vendorDb::lookupVendor, ctxForN);
            n.status = DetectionEngine.computeStatus(n, savedProfiles, store.getProfiles(), vendorDb::lookupVendor);
            if ("Evil Twin".equals(n.status)) {
                n.riskScore = Math.max(n.riskScore, Constants.THRESH_HIGH);
                n.riskLevel = "HIGH";
            }
        }
        DetectionEngine.checkDuplicates(scannedNetworks, savedProfiles);
        tablePanel.refresh(scannedNetworks);

        List<Network> threatList = new ArrayList<>();
        for (Network n : scannedNetworks)
            if ("Evil Twin".equals(n.status)
                    || ("HIGH".equals(n.riskLevel) && savedProfiles.contains(n.ssid)))
                if (!threatList.contains(n)) threatList.add(n);

        int threats = threatList.size();
        headerPanel.updateStats(threats, nets.size());

        // If currently connected to an evil twin — act immediately
        if (live.bssid != null && live.ssid != null) {
            for (Network n : scannedNetworks) {
                if ("Evil Twin".equals(n.status) && n.bssid.equalsIgnoreCase(live.bssid)) {
                    log("[!!!] YOU ARE CONNECTED TO THE EVIL TWIN: '"
                            + n.ssid + "'  BSSID:" + live.bssid
                            + "  — ACTIVATING FIREWALL QUARANTINE!", Constants.C_HIGH);
                    statusBar.updateConnected(n.ssid, live.bssid, "Evil Twin");
                    if (trayIcon != null) trayIcon.setImage(NotificationHelper.createTrayImage(true));
                    if (!audio.isSirenRunning()) audio.startSirenSound();
                    firewall.blockFirewall();
                    if (!"Evil Twin".equals(lastConnectedBadge)) {
                        notifier.notify("🚨 EVIL TWIN — Firewall Quarantine!",
                                "You are connected to an EVIL TWIN:\n"
                                + n.ssid + "  [" + live.bssid + "]\n"
                                + "This is NOT your real router!\n"
                                + "All traffic is being blocked now.",
                                TrayIcon.MessageType.ERROR);
                    }
                    lastConnectedBadge = "Evil Twin";
                    break;
                }
            }
        }

        if (threats > 0) {
            headerPanel.setStatusThreat();
            if (trayIcon != null) trayIcon.setImage(NotificationHelper.createTrayImage(true));
            StringBuilder sb = new StringBuilder();
            log("⚠ " + threats + " threat(s) detected!", Constants.C_HIGH);
            for (Network n : threatList) {
                sb.append("• ").append(n.ssid)
                  .append(" [").append(n.bssid).append("]  ")
                  .append(n.status.isEmpty() ? n.riskLevel : n.status).append("\n");
                log("[!!!] '" + n.ssid + "'  BSSID:" + n.bssid
                        + "  Vendor:" + n.vendor + "  Badge:" + n.status
                        + "  Score:" + n.riskScore, Constants.C_HIGH);
                for (String w : n.warnings) log("      ▸ " + w, Constants.C_HIGH);
            }
            // Only pop a notification when the set of threats actually changes,
            // not on every 30-second rescan.
            String threatKey = sb.toString();
            if (!threatKey.equals(lastThreatKey)) {
                lastThreatKey = threatKey;
                notifier.notify("⚠ Evil Twin Detected!",
                        threats + " suspicious network(s) nearby:\n"
                        + threatKey.trim()
                        + "\n\nClick to open Evil Twin Shield.", TrayIcon.MessageType.ERROR);
            }
        } else {
            lastThreatKey = "";
            headerPanel.setStatusLive();
            if (trayIcon != null && !firewall.isBlocked())
                trayIcon.setImage(NotificationHelper.createTrayImage(false));
            log("Scan complete: " + nets.size() + " AP(s) — no threats detected.", Constants.C_LOW);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  SAFE CONNECT
    // ─────────────────────────────────────────────────────────────────────────
    private void doSafeConnect() {
        Network n = tablePanel.getSelectedNetwork();
        if (n == null) { showMsg("Select a network first."); return; }

        if ("HIGH".equals(n.riskLevel)) {
            log("[BLOCKED] '" + n.ssid + "' — HIGH risk. Use [↗ Connect to Real] instead.", Constants.C_HIGH);
            showWarning("Connection Blocked",
                    "HIGH RISK (score " + n.riskScore + "):\n  • "
                    + String.join("\n  • ", n.warnings)
                    + "\n\nUse [↗ Connect to Real] to reach your verified network.");
            return;
        }
        if ("MEDIUM".equals(n.riskLevel)) {
            int c = JOptionPane.showConfirmDialog(this,
                    "MEDIUM risk (score " + n.riskScore + "):\n  • "
                    + String.join("\n  • ", n.warnings) + "\n\nConnect anyway?",
                    "Security Warning", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (c != JOptionPane.YES_OPTION) { log("Cancelled MEDIUM-risk connection.", Constants.C_MED); return; }
        }

        log("Connecting to '" + n.ssid + "'...", Constants.C_TEXT);
        statusBar.setConnecting(n.ssid);
        final Network fin = n;
        final Set<String> trusted = store.trustedBssidsFor(n.ssid);
        new Thread(() -> {
            boolean started = WifiService.connectWifi(fin.ssid);
            if (!started) {
                SwingUtilities.invokeLater(() -> {
                    log("Connection failed.", Constants.C_HIGH);
                    statusBar.updateConnected(null, null, "");
                });
                return;
            }
            String got = trusted.isEmpty() ? WifiService.getConnectedBssidFast() : WifiService.getConnectedBssid();
            SwingUtilities.invokeLater(() -> {
                String landedBadge = computeBadge(fin.ssid, got);
                if (got != null && !trusted.isEmpty() && !trusted.contains(got)
                        && !"Roaming".equals(landedBadge)) {
                    log("[!!!] EVIL TWIN CONNECTION: landed on " + got
                            + " instead of trusted AP. Disconnecting!", Constants.C_HIGH);
                    notifier.notify("🚨 Evil Twin Connection Blocked!",
                            "Safe Connect landed on the EVIL TWIN:\n"
                            + fin.ssid + " [" + got + "]\n"
                            + "Firewall quarantined + Auto-disconnected.", TrayIcon.MessageType.ERROR);
                    firewall.blockFirewall();
                    doDisconnect();
                    showWarning("Evil Twin Detected After Connect",
                            "Windows connected you to the evil twin:\n  " + got
                            + "\n\nThis is NOT your trusted AP.\n"
                            + "Firewall QUARANTINED. Auto-disconnected.\n"
                            + "Use [↗ Connect to Real] instead.");
                } else {
                    if (got != null)
                        log("[OK] Connected to '" + fin.ssid + "'  BSSID: " + got
                                + (trusted.isEmpty() ? "  (no fingerprint to verify against)"
                                 : trusted.contains(got) ? "  ✓ verified"
                                 : "  ⇄ same-vendor ESS AP — verification in progress"),
                                Constants.C_LOW);
                    firewall.forceAllowFirewall();
                    onConnectionChange(fin.ssid, got);
                    startHijackMonitor(fin);
                }
            });
        }, "safe-connect").start();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  CONNECT TO REAL
    // ─────────────────────────────────────────────────────────────────────────
    private void doConnectToReal() {
        Network sel = tablePanel.getSelectedNetwork();
        if (sel == null) { showMsg("Select any row for the target network."); return; }
        String ssid = sel.ssid;

        Set<String> trusted = store.trustedBssidsFor(ssid);
        if (trusted.isEmpty()) {
            showMsg("No trusted fingerprint for '" + ssid + "'.\n\n"
                  + "1. Select the REAL access point row.\n"
                  + "2. Click [★ Trust Selected].\n"
                  + "3. Then click [↗ Connect to Real].");
            return;
        }

        Network realAP = null;
        for (Network n : scannedNetworks)
            if (n.ssid.equals(ssid) && trusted.contains(n.bssid.toLowerCase())) { realAP = n; break; }

        if (realAP == null) {
            showMsg("Trusted AP for '" + ssid + "' is not visible right now.\n"
                  + "Only the suspicious network is in range.\n"
                  + "Move closer to your real router.");
            return;
        }

        final Network fin = realAP;
        log("→ Connecting to REAL '" + ssid + "'  [trusted BSSID: " + realAP.bssid + "]...", Constants.C_TEAL);
        statusBar.setConnecting(ssid);

        new Thread(() -> {
            String got = null;
            final int MAX = 5;
            for (int attempt = 1; attempt <= MAX; attempt++) {
                final int att = attempt;
                SwingUtilities.invokeLater(() ->
                    log("  Attempt " + att + "/" + MAX + " — connecting to '" + ssid + "'...", Constants.C_SUBTEXT));

                if (!WifiService.connectWifi(ssid)) break;
                got = WifiService.getConnectedBssid();

                // Trusted BSSID is the goal; a same-vendor ESS member (campus
                // roam target) is also acceptable — post-connect checks verify it.
                if (got != null && (trusted.contains(got)
                        || "Roaming".equals(computeBadge(ssid, got)))) break;

                final String wrong = got;
                SwingUtilities.invokeLater(() -> {
                    if (wrong != null) log("  Got wrong BSSID " + wrong + " (evil twin) — retrying...", Constants.C_MED);
                    else               log("  No BSSID detected — retrying...", Constants.C_MED);
                });
                try { WifiService.disconnectWifi(); Thread.sleep(2500); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            }

            final String finalGot = got;
            SwingUtilities.invokeLater(() -> {
                if (finalGot == null) {
                    log("[??] Could not detect connected BSSID after all attempts.", Constants.C_MED);
                    onConnectionChange(null, null);
                    return;
                }
                if (trusted.contains(finalGot)) {
                    log("[OK] Verified → connected to REAL '" + ssid + "'  BSSID: " + finalGot, Constants.C_LOW);
                    log("[TIP] Consider a VPN for additional protection.", Constants.C_SUBTEXT);
                    firewall.forceAllowFirewall();
                    onConnectionChange(ssid, finalGot);
                    startHijackMonitor(fin);
                } else if ("Roaming".equals(computeBadge(ssid, finalGot))) {
                    log("[OK] Connected to same-vendor ESS AP " + finalGot
                            + " of '" + ssid + "' — verifying & enrolling...", Constants.C_TEAL);
                    onConnectionChange(ssid, finalGot);
                    startHijackMonitor(fin);
                } else {
                    log("[!!!] All " + MAX + " attempts landed on evil twin [" + finalGot + "]. Giving up.", Constants.C_HIGH);
                    notifier.notify("🚨 Evil Twin Persistent!",
                            "All " + MAX + " connection attempts hit the evil twin.\n"
                            + ssid + " [" + finalGot + "]\n"
                            + "Move closer to your real router. Firewall quarantined.", TrayIcon.MessageType.ERROR);
                    firewall.blockFirewall();
                    doDisconnect();
                    showWarning("Evil Twin Persistent",
                            "All " + MAX + " attempts connected to the evil twin:\n  " + finalGot
                            + "\n\nMove closer to your real router.\nFirewall QUARANTINED for protection.");
                }
            });
        }, "connect-real").start();
    }

    private void startHijackMonitor(Network expected) {
        monitor.startConnMonitor(expected, () -> {
            notifier.notify("🚨 Connection Hijacked!",
                    "Your Wi-Fi silently moved to a different BSSID.\nFirewall quarantined + Auto-disconnected.",
                    TrayIcon.MessageType.ERROR);
            audio.playAlertSound();
            doDisconnect();
            showWarning("Connection Hijacked",
                    "Your connection moved to an untrusted AP.\n\nFirewall QUARANTINED.\nAuto-disconnected to protect you.");
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  DISCONNECT
    // ─────────────────────────────────────────────────────────────────────────
    private void doDisconnect() {
        monitor.stopConnMonitor();
        log("Disconnecting...", Constants.C_TEXT);
        new Thread(WifiService::disconnectWifi, "wifi-disconnect").start();
        log("Disconnected.", Constants.C_MED);
        onConnectionChange(null, null);
        firewall.clearThreatFlag();
        firewall.forceAllowFirewall();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  DNS CHECK
    // ─────────────────────────────────────────────────────────────────────────
    private void doDnsCheck() {
        log("Running DNS + HTTPS validation...", Constants.C_TEXT);
        new Thread(() -> {
            DnsValidator.ScanResult scan = DnsValidator.fullScan();
            SwingUtilities.invokeLater(() -> {
                for (String ok : scan.okLines)      log("[ OK] " + ok, Constants.C_LOW);
                for (String i  : scan.inconclusive) log("[??] " + i,  Constants.C_MED);
                for (String i  : scan.issues)       log("[!!!] " + i, Constants.C_HIGH);
                if (!scan.clean()) {
                    log("[!!!] " + scan.issues.size() + " issue(s) — network may be compromised!", Constants.C_HIGH);
                    notifier.notify("⚠ DNS Anomaly Detected!",
                            scan.issues.size() + " DNS/HTTPS issue(s) found.\n" +
                            "Your traffic may be intercepted. Check the app.", TrayIcon.MessageType.WARNING);
                    notifier.showActionPopup("⚠ Security Alert",
                            scan.issues.size() + " DNS/HTTPS issue(s) detected:\n• "
                            + String.join("\n• ", scan.issues) + "\nDisconnect now?",
                            Constants.C_HIGH, "✕ Disconnect", "Keep Connection",
                            this::doDisconnect, null);
                } else {
                    log("[ OK] All DNS/HTTPS checks passed.", Constants.C_LOW);
                }
            });
        }, "dns-check").start();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  TRUST / UNTRUST SELECTED
    // ─────────────────────────────────────────────────────────────────────────
    private void doTrustSelected() {
        Network n = tablePanel.getSelectedNetwork();
        if (n == null) { showMsg("Select a network first."); return; }

        TrustedProfile tp = TrustedProfile.from(n);
        store.addProfile(tp);

        log("★ Fingerprint saved for '" + n.ssid + "':", Constants.C_PURPLE);
        log("     BSSID        : " + n.bssid + "  [" + n.vendor + "]", Constants.C_PURPLE);
        log("     Auth         : " + n.auth,        Constants.C_PURPLE);
        log("     Encryption   : " + n.encryption,  Constants.C_PURPLE);
        log("     Radio Type   : " + n.radioType,   Constants.C_PURPLE);
        log("     Channel      : " + n.channel,     Constants.C_PURPLE);
        log("     Network Type : " + n.networkType, Constants.C_PURPLE);

        // Auto-trust all visible networks with the same SSID and same vendor
        // (covers multi-band routers and mesh nodes from the same maker)
        String targetSsid   = n.ssid;
        String targetVendor = n.vendor;
        if (targetVendor != null && !targetVendor.equalsIgnoreCase("Unknown")) {
            for (Network other : scannedNetworks) {
                if (!other.bssid.equalsIgnoreCase(n.bssid)
                        && other.ssid.equals(targetSsid)
                        && targetVendor.equalsIgnoreCase(other.vendor)) {
                    store.addProfile(TrustedProfile.from(other));
                    log("  ↳ Also trusted: " + other.bssid + "  [" + other.vendor + "]", Constants.C_PURPLE);
                }
            }
        }

        store.save();
        captureGatewayMac(n.ssid, n.bssid);
        doScan();
    }

    private void doUntrustSelected() {
        Network n = tablePanel.getSelectedNetwork();
        if (n == null) { showMsg("Select a network first."); return; }
        if (!store.removeProfile(n.ssid, n.bssid)) {
            showMsg("No fingerprint on file for '" + n.ssid + "' [" + n.bssid + "].");
            return;
        }
        store.save();
        askedToTrust.remove(n.ssid + " " + n.bssid.toLowerCase());
        log("✩ Fingerprint removed for '" + n.ssid + "' [" + n.bssid + "].", Constants.C_PURPLE);
        doScan();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  ROW SELECTED
    // ─────────────────────────────────────────────────────────────────────────
    private void onRowSelected() {
        Network n = tablePanel.getSelectedNetwork();
        if (n == null) return;
        Color wc = "HIGH".equals(n.riskLevel) ? Constants.C_HIGH
                 : "MEDIUM".equals(n.riskLevel) ? Constants.C_MED : Constants.C_SUBTEXT;

        log("──────────────────", Constants.C_BORDER);
        log("Selected : " + n.ssid + "  [" + n.bssid + "]  Badge: " + (n.status.isEmpty()?"—":n.status), Constants.C_ACCENT);
        log("Risk     : " + n.riskLevel + "  Score: " + n.riskScore
                + "  Vendor: " + n.vendor + "  Auth: " + n.auth + "  Ch: " + n.channel, Constants.C_TEXT);
        if (n.contextSim >= 0)
            log(String.format("STAPA    : RF context %.0f%% match vs enrolled location%s",
                    n.contextSim * 100,
                    ContextEngine.isLocationMismatch(n.contextSim) ? "  ⚠ location mismatch" : "  ✓"),
                    ContextEngine.isLocationMismatch(n.contextSim) ? Constants.C_HIGH : Constants.C_TEAL);
        if (n.warnings.isEmpty()) log("  No warnings.", Constants.C_LOW);
        else for (String w : n.warnings) log("  ▸ " + w, wc);

        List<TrustedProfile> fps = store.getProfilesFor(n.ssid);
        if (!fps.isEmpty()) {
            log("  Fingerprint(s) on file:", Constants.C_PURPLE);
            for (TrustedProfile fp : fps)
                log("    BSSID:" + fp.bssid + "  Auth:" + fp.auth
                        + "  Enc:" + fp.encryption + "  Ch:" + fp.channel
                        + "  GW:" + (fp.gatewayMac.isEmpty() ? "—" : fp.gatewayMac)
                        + "  RTT:" + (fp.gwRttMs < 0 ? "—" : fp.gwRttMs + "ms")
                        + "  Ctx:" + fp.context.size() + "AP", Constants.C_PURPLE);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  AUTO-CONNECT CONTROL
    // ─────────────────────────────────────────────────────────────────────────
    private void disableWindowsAutoConnect() {
        new Thread(() -> {
            Set<String> profiles = WifiService.readProfiles();
            for (String p : profiles) WifiService.setProfileConnectionMode(p, "manual");
            final int c = profiles.size();
            SwingUtilities.invokeLater(() -> {
                log("[OK] Windows auto-connect disabled for " + c + " profile(s).", Constants.C_LOW);
                log("     This app now controls all Wi-Fi connections via trusted BSSIDs.", Constants.C_SUBTEXT);
            });
        }, "disable-autoconnect").start();
    }

    private void enableWindowsAutoConnect() {
        Set<String> profiles = WifiService.readProfiles();
        for (String p : profiles) WifiService.setProfileConnectionMode(p, "auto");
    }

    private void cleanup() {
        log("Restoring Wi-Fi auto-connect and firewall before exit...", Constants.C_SUBTEXT);
        enableWindowsAutoConnect();
        firewall.restoreOnExit();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  TRUST PROMPT
    // ─────────────────────────────────────────────────────────────────────────
    /**
     * Shown whenever we connect to a BSSID with no trusted fingerprint —
     * as a tray-corner toast with [Trust]/[Untrust] buttons, so it works
     * while the app runs hidden in the background.
     */
    private void promptTrustIfNeeded(String ssid, String bssid, String badge) {
        if (ssid == null || ssid.isEmpty() || bssid == null || bssid.isEmpty()) return;
        if (!badge.isEmpty() && !"Unverified".equals(badge)) return;
        String key = ssid + " " + bssid.toLowerCase();
        if (!askedToTrust.add(key)) return;

        String vendor = vendorDb.lookupVendor(bssid);
        notifier.showActionPopup("Unrecognized access point — trust it?",
                "Connected to:\n" + ssid + "  [" + bssid + "]\nVendor: " + vendor + "\n\n"
                + "Trust runs vendor + DNS verification first.\n"
                + "Untrust keeps it unverified (no protection actions).",
                Constants.C_ACCENT, "★ Trust", "✕ Untrust",
                () -> verifyAndTrust(ssid, bssid),
                () -> log("Untrusted: '" + ssid + "' [" + bssid + "] stays unverified.", Constants.C_SUBTEXT));
    }

    /**
     * Trust button handler: verify the AP looks legitimate (vendor sanity,
     * DNS + HTTPS validation, no duplicate-SSID conflict) before
     * fingerprinting it. Refuses if the network behaves like an evil twin.
     */
    private void verifyAndTrust(String ssid, String bssid) {
        log("Verifying '" + ssid + "' [" + bssid + "] before trusting...", Constants.C_TEAL);
        new Thread(() -> {
            String vendor = vendorDb.lookupVendor(bssid);
            List<String> objections = new ArrayList<>();

            // Vendor sanity: a same-SSID AP from different hardware nearby is
            // the classic twin pair — only the connected one can be vouched for.
            boolean rivalVendor = false;
            for (Network other : scannedNetworks)
                if (other.ssid.equals(ssid) && !other.bssid.equalsIgnoreCase(bssid)
                        && !other.vendor.equalsIgnoreCase(vendor))
                    rivalVendor = true;
            if ("Unknown".equals(vendor))
                objections.add("Hardware vendor is unrecognized (not in the IEEE OUI registry)");

            // DNS + HTTPS validation through this very connection
            DnsValidator.ScanResult scan = DnsValidator.fullScan();

            final boolean fRival = rivalVendor;
            SwingUtilities.invokeLater(() -> {
                for (String ok : scan.okLines)      log("[ OK] " + ok, Constants.C_LOW);
                for (String i  : scan.inconclusive) log("[??] " + i,  Constants.C_MED);
                for (String i  : scan.issues)       log("[!!!] " + i, Constants.C_HIGH);

                if (!scan.clean()) {
                    askedToTrust.remove(ssid + " " + bssid.toLowerCase());
                    log("[BLOCKED] Trust REFUSED for '" + ssid + "' — network shows MITM behavior.", Constants.C_HIGH);
                    notifier.notify("🚨 Trust Refused — Possible Evil Twin",
                            ssid + " [" + bssid + "]\nfailed verification:\n• "
                            + String.join("\n• ", scan.issues)
                            + "\nRecommended: disconnect from this network.",
                            TrayIcon.MessageType.ERROR);
                    return;
                }
                for (String o : objections)
                    log("[WARN] " + o + " — trusting anyway on your instruction.", Constants.C_MED);

                Network match = null;
                for (Network n : scannedNetworks)
                    if (n.ssid.equals(ssid) && n.bssid.equalsIgnoreCase(bssid)) { match = n; break; }
                TrustedProfile tp = match != null ? TrustedProfile.from(match) : new TrustedProfile();
                if (match == null) { tp.ssid = ssid; tp.bssid = bssid.toLowerCase(); }
                store.addProfile(tp);

                // Extend trust to same-SSID siblings ONLY when the vendor matches
                // (multi-band / mesh nodes); never to differing-vendor twins.
                if (!"Unknown".equals(vendor)) {
                    for (Network other : scannedNetworks) {
                        if (!other.bssid.equalsIgnoreCase(bssid) && other.ssid.equals(ssid)
                                && vendor.equalsIgnoreCase(other.vendor)) {
                            store.addProfile(TrustedProfile.from(other));
                            log("  ↳ Also trusted (same vendor): " + other.bssid, Constants.C_PURPLE);
                        }
                    }
                }
                if (fRival)
                    log("[WARN] Another '" + ssid + "' AP with DIFFERENT vendor is in range — NOT trusted (possible twin).",
                            Constants.C_MED);

                store.save();
                log("★ Verified & trusted '" + ssid + "': " + bssid + "  [" + vendor + "]", Constants.C_PURPLE);
                notifier.notify("★ Network Trusted",
                        ssid + " [" + bssid + "]\npassed vendor + DNS verification and is now fingerprinted.",
                        TrayIcon.MessageType.INFO);
                captureGatewayMac(ssid, bssid);
                onConnectionChange(ssid, bssid);
                doScan();
            });
        }, "verify-trust").start();
    }

    /**
     * Enterprise ESS support: a roamed same-vendor AP that passed DNS
     * verification and sits behind an already-pinned gateway is enrolled
     * automatically — so a campus laptop converges to fully-trusted without
     * a prompt per access point.
     */
    private void autoEnrollRoamedAp(String ssid, String bssid, String gatewayMac) {
        Network match = null;
        for (Network n : scannedNetworks)
            if (n.ssid.equals(ssid) && n.bssid.equalsIgnoreCase(bssid)) { match = n; break; }
        TrustedProfile tp = match != null ? TrustedProfile.from(match) : new TrustedProfile();
        if (match == null) { tp.ssid = ssid; tp.bssid = bssid.toLowerCase(); }
        if (gatewayMac != null) tp.gatewayMac = gatewayMac.toLowerCase();
        store.addProfile(tp);
        store.save();
        log("★ ESS roam verified — auto-trusted '" + ssid + "' AP " + bssid
                + " [" + vendorDb.lookupVendor(bssid) + "]"
                + (gatewayMac != null ? "  gateway: " + gatewayMac : ""), Constants.C_PURPLE);
        notifier.notify("★ Roamed AP Verified",
                ssid + " [" + bssid + "]\nSame vendor + clean DNS + known gateway — fingerprinted.",
                TrayIcon.MessageType.INFO);
        if (firewall.isBlocked()) firewall.forceAllowFirewall();
        onConnectionChange(ssid, bssid);
        doScan();
    }

    /**
     * STAPA enrollment capture (async): pins the three attestation factors
     * into the fingerprint — gateway MAC, gateway RTT baseline (path), and
     * the RF neighbor context (location). Backwards-compatible with the
     * earlier gateway-only behavior.
     */
    private void captureGatewayMac(String ssid, String bssid) {
        // Snapshot the RF context on the EDT (scannedNetworks is EDT-owned)
        final Set<String> ctx = ContextEngine.captureContext(bssid, scannedNetworks);
        new Thread(() -> {
            WifiService.Connection live = WifiService.getConnection();
            if (live.bssid == null || !live.bssid.equalsIgnoreCase(bssid)) return;
            String gw  = GatewayValidator.getGatewayMac();
            int    rtt = GatewayValidator.measureGatewayRttMs();
            SwingUtilities.invokeLater(() -> {
                for (TrustedProfile tp : store.getProfilesFor(ssid))
                    if (tp.bssid.equalsIgnoreCase(bssid)) {
                        if (gw != null) tp.gatewayMac = gw;
                        if (rtt >= 0)   tp.gwRttMs = rtt;
                        if (ctx.size() >= Constants.CONTEXT_MIN_PEERS) tp.context = ctx;
                    }
                store.save();
                StringBuilder sb = new StringBuilder("  ↳ STAPA enrolled:");
                if (gw != null)  sb.append("  gateway=").append(gw);
                if (rtt >= 0)    sb.append("  rtt=").append(rtt).append("ms");
                if (!ctx.isEmpty()) sb.append("  context=").append(ctx.size()).append(" APs");
                log(sb.toString(), Constants.C_PURPLE);
            });
        }, "stapa-enroll").start();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  HELPERS
    // ─────────────────────────────────────────────────────────────────────────
    private void log(String msg, Color color) { logPanel.log(msg, color); }

    private void showMsg(String m)          { JOptionPane.showMessageDialog(this, m); }
    private void showWarning(String t, String m) {
        JOptionPane.showMessageDialog(this, m, t, JOptionPane.ERROR_MESSAGE);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  MAIN
    // ─────────────────────────────────────────────────────────────────────────
    public static void main(String[] args) {
        if (!AdminHelper.isAdminProcess()) {
            if (AdminHelper.showElevationDialogAndRelaunch()) return;
        }

        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
            catch (Exception ignored) {}
            UIManager.put("OptionPane.background",        new Color(22,27,45));
            UIManager.put("Panel.background",             new Color(22,27,45));
            UIManager.put("OptionPane.messageForeground", new Color(226,232,240));
            new EvilTwinShield().setVisible(true);
        });
    }
}
