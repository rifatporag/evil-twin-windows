package core;

import java.awt.Color;
import java.nio.charset.Charset;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

/**
 * Quarantines the machine with two named Windows Firewall rules
 * (block-all inbound + block-all outbound). Block rules override allow
 * rules in the Windows Filtering Platform, so adding them cuts all
 * traffic; deleting them restores the exact previous firewall state.
 *
 * This deliberately never touches the global firewall policy: a crash
 * while quarantined leaves two clearly-named rules an admin can delete,
 * instead of a silently rewritten system policy.
 */
public class FirewallManager {
    private static final String RULE_IN  = "EvilTwinShield-Quarantine-In";
    private static final String RULE_OUT = "EvilTwinShield-Quarantine-Out";

    private final BiConsumer<String, Color> logger;
    private final Runnable onStatusChanged;
    private final ExecutorService fwExec =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "firewall-ops");
                t.setDaemon(true);
                return t;
            });

    private volatile boolean quarantined       = false;
    private volatile boolean blockedByThreat   = false;

    public FirewallManager(BiConsumer<String, Color> logger, Runnable onStatusChanged) {
        this.logger          = logger;
        this.onStatusChanged = onStatusChanged;
    }

    public boolean isBlocked()         { return quarantined; }
    public boolean isBlockedByThreat() { return blockedByThreat; }

    /** Remove rules left behind by a previous crash, then sync state. */
    public void cleanupOnStartup() {
        fwExec.submit(() -> {
            if (ruleExists(RULE_IN) || ruleExists(RULE_OUT)) {
                logger.accept("[FW] Found leftover quarantine rules from a previous session — removing.", Constants.C_MED);
                deleteRules();
            }
        });
    }

    public void blockFirewall() {
        blockedByThreat = true;
        if (quarantined) {
            logger.accept("[🔴] Quarantine already active — evil twin threat remains.", Constants.C_HIGH);
            return;
        }
        logger.accept("[🔴] Activating firewall quarantine — evil twin threat detected...", Constants.C_HIGH);
        fwExec.submit(() -> {
            // Ensure the firewall service itself is on, then add block-all rules.
            runNetsh("advfirewall", "set", "allprofiles", "state", "on");
            boolean okOut = runNetsh("advfirewall", "firewall", "add", "rule",
                    "name=" + RULE_OUT, "dir=out", "action=block",
                    "enable=yes", "profile=any", "protocol=any");
            boolean okIn  = runNetsh("advfirewall", "firewall", "add", "rule",
                    "name=" + RULE_IN, "dir=in", "action=block",
                    "enable=yes", "profile=any", "protocol=any");
            if (okOut && okIn) {
                quarantined = true;
                logger.accept("[🔴] QUARANTINE ACTIVE — all inbound + outbound traffic blocked by rule.", Constants.C_HIGH);
                logger.accept("     Only a verified Real One connection or Disconnect restores traffic.", Constants.C_HIGH);
                notifyStatus();
            } else {
                deleteRules(); // don't leave a half-applied quarantine
                logger.accept("[WARN] Quarantine failed — administrator rights required.", Constants.C_MED);
                logger.accept("       Right-click EvilTwinShield → Run as administrator.", Constants.C_SUBTEXT);
            }
        });
    }

    /** Restore traffic unless a threat still holds the quarantine. */
    public void allowFirewall() {
        if (!quarantined) return;
        if (blockedByThreat) {
            logger.accept("[🔴] Quarantine stays active — evil twin threat not cleared.", Constants.C_HIGH);
            logger.accept("     Connect to your verified real network to restore.", Constants.C_SUBTEXT);
            return;
        }
        doRestore();
    }

    /** Restore traffic and clear the threat latch (verified-safe path). */
    public void forceAllowFirewall() {
        blockedByThreat = false;
        if (!quarantined) return;
        logger.accept("[🟢] Verified real network — lifting quarantine...", Constants.C_LOW);
        doRestore();
    }

    public void clearThreatFlag() {
        blockedByThreat = false;
    }

    /** Synchronous best-effort cleanup for the JVM shutdown hook. */
    public void restoreOnExit() {
        try {
            exec("netsh", "advfirewall", "firewall", "delete", "rule", "name=" + RULE_OUT);
            exec("netsh", "advfirewall", "firewall", "delete", "rule", "name=" + RULE_IN);
        } catch (Exception ignored) {}
    }

    private void doRestore() {
        fwExec.submit(() -> {
            if (deleteRules()) {
                quarantined = false;
                logger.accept("[🟢] QUARANTINE LIFTED — firewall back to its normal policy.", Constants.C_LOW);
                notifyStatus();
            } else {
                logger.accept("[WARN] Could not remove quarantine rules — administrator rights required.", Constants.C_MED);
            }
        });
    }

    private boolean deleteRules() {
        boolean okOut = runNetsh("advfirewall", "firewall", "delete", "rule", "name=" + RULE_OUT);
        boolean okIn  = runNetsh("advfirewall", "firewall", "delete", "rule", "name=" + RULE_IN);
        // "No rules match" exits non-zero but means the rule is already gone.
        return (okOut || !ruleExists(RULE_OUT)) && (okIn || !ruleExists(RULE_IN));
    }

    private boolean ruleExists(String name) {
        try {
            return exec("netsh", "advfirewall", "firewall", "show", "rule", "name=" + name).exitCode == 0;
        } catch (Exception e) { return false; }
    }

    private boolean runNetsh(String... args) {
        try {
            String[] cmd = new String[args.length + 1];
            cmd[0] = "netsh";
            System.arraycopy(args, 0, cmd, 1, args.length);
            ExecResult r = exec(cmd);
            if (r.exitCode != 0)
                logger.accept("       netsh: " + r.output.trim(), Constants.C_SUBTEXT);
            return r.exitCode == 0;
        } catch (Exception e) {
            logger.accept("       netsh error: " + e.getMessage(), Constants.C_SUBTEXT);
            return false;
        }
    }

    private record ExecResult(int exitCode, String output) {}

    private static ExecResult exec(String... cmd) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), Charset.defaultCharset());
        return new ExecResult(p.waitFor(), out);
    }

    private void notifyStatus() {
        if (onStatusChanged != null) onStatusChanged.run();
    }
}
