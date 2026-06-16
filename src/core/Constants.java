package core;

import java.awt.Color;
import java.nio.file.Files;
import java.nio.file.Path;

public class Constants {
    public static final String APP_NAME    = "Evil Twin Shield";
    public static final String APP_VERSION = "3.0";

    // ── Theme ────────────────────────────────────────────────────────────────
    public static final Color C_BG      = new Color(13,  17,  28);
    public static final Color C_PANEL   = new Color(20,  25,  42);
    public static final Color C_CARD    = new Color(28,  35,  58);
    public static final Color C_BORDER  = new Color(45,  55,  85);
    public static final Color C_HIGH    = new Color(239, 68,  68);
    public static final Color C_HIGH_BG = new Color(60,  20,  20);
    public static final Color C_MED     = new Color(245, 158, 11);
    public static final Color C_MED_BG  = new Color(55,  38,  10);
    public static final Color C_LOW     = new Color(52,  211, 153);
    public static final Color C_LOW_BG  = new Color(10,  45,  35);
    public static final Color C_ACCENT  = new Color(99,  102, 241);
    public static final Color C_TEAL    = new Color(20,  184, 166);
    public static final Color C_TEXT    = new Color(226, 232, 240);
    public static final Color C_SUBTEXT = new Color(100, 116, 139);
    public static final Color C_PURPLE  = new Color(139, 92,  246);

    // ── Risk model ───────────────────────────────────────────────────────────
    // W_BSSID   — fingerprinted SSID broadcast from unknown hardware of a
    //             DIFFERENT vendor: the core twin signal.
    // W_AUTH    — security downgrade vs the expected suite (e.g. WPA2 → Open):
    //             the second signal an attacker can rarely avoid.
    // W_ROAM    — unknown BSSID but SAME vendor + same-or-better auth: a
    //             legitimate ESS roam candidate (campus/mesh), kept LOW.
    // W_SIGNAL  — unusually strong signal; weak alone (standing next to a
    //             campus AP is normal), suppressed for roam candidates.
    public static final int W_BSSID = 40, W_AUTH = 30, W_ROAM = 10,
                            W_SIGNAL = 10, W_CHANNEL = 10, W_OPEN = 5;
    public static final int THRESH_MED = 20, THRESH_HIGH = 50;

    // ── STAPA: Spatio-Temporal Access-Point Attestation ──────────────────────
    // W_CONTEXT  — fingerprinted SSID seen in an RF neighborhood that does NOT
    //              match the enrolled location (context-leash break): a strong
    //              "the AP is somewhere else" signal pointing at a twin.
    // CONTEXT_*  — a context check is only meaningful with enough enrolled
    //              neighbors; Jaccard below the threshold = location mismatch.
    public static final int    W_CONTEXT          = 25;
    public static final int    CONTEXT_MIN_PEERS  = 4;
    public static final double CONTEXT_MIN_JACCARD = 0.30;
    // Upstream-path attestation: a relayed twin adds hops/latency to the
    // gateway. Flag when live RTT exceeds baseline by BOTH a factor and an
    // absolute margin (so a 2 ms→6 ms jitter never trips it).
    public static final double RTT_RELAY_FACTOR    = 2.5;
    public static final int    RTT_RELAY_ABS_MS    = 60;
    public static final int    RTT_PROBE_COUNT     = 5;

    // ── Timing ───────────────────────────────────────────────────────────────
    public static final int SCAN_INTERVAL_SECS = 30;
    public static final int POLL_INTERVAL_MS   = 4000;

    // ── Storage: per-user, writable without elevation ────────────────────────
    public static final String DATA_DIR       = resolveDataDir();
    public static final String FP_FILE        = DATA_DIR + "\\trusted_profiles.csv";
    public static final String OUI_CACHE_FILE = DATA_DIR + "\\oui_cache.json";
    public static final long   OUI_CACHE_TTL  = 7L * 24 * 3600 * 1000;

    private static String resolveDataDir() {
        String base = System.getenv("LOCALAPPDATA");
        if (base == null || base.isBlank())
            base = System.getProperty("user.home", ".");
        String dir = base + "\\EvilTwinShield";
        try { Files.createDirectories(Path.of(dir)); }
        catch (Exception e) { dir = "."; }
        return dir;
    }
}
