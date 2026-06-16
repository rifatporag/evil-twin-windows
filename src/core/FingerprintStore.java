package core;

import models.TrustedProfile;

import java.awt.Color;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiConsumer;

public class FingerprintStore {
    private final BiConsumer<String, Color> logger;
    private final Map<String, List<TrustedProfile>> profiles = new HashMap<>();

    public FingerprintStore(BiConsumer<String, Color> logger) {
        this.logger = logger;
    }

    public Map<String, List<TrustedProfile>> getProfiles() { return profiles; }

    public List<TrustedProfile> getProfilesFor(String ssid) {
        List<TrustedProfile> tps = profiles.get(ssid);
        return tps != null ? tps : Collections.emptyList();
    }

    public Set<String> trustedBssidsFor(String ssid) {
        List<TrustedProfile> tps = profiles.get(ssid);
        if (tps == null) return Collections.emptySet();
        Set<String> set = new HashSet<>();
        for (TrustedProfile tp : tps) set.add(tp.bssid);
        return set;
    }

    public void addProfile(TrustedProfile tp) {
        profiles.computeIfAbsent(tp.ssid, k -> new ArrayList<>())
                .removeIf(p -> p.bssid.equalsIgnoreCase(tp.bssid));
        profiles.get(tp.ssid).add(tp);
    }

    /** Removes one fingerprint; returns true if something was removed. */
    public boolean removeProfile(String ssid, String bssid) {
        List<TrustedProfile> tps = profiles.get(ssid);
        if (tps == null) return false;
        boolean removed = tps.removeIf(p -> p.bssid.equalsIgnoreCase(bssid));
        if (tps.isEmpty()) profiles.remove(ssid);
        return removed;
    }

    public boolean isEmpty() { return profiles.isEmpty(); }

    public void load() {
        try {
            Path path = Path.of(Constants.FP_FILE);
            if (!Files.exists(path)) return;
            int count = 0;
            for (String line : Files.readAllLines(path)) {
                if (line.isBlank()) continue;
                TrustedProfile tp = TrustedProfile.fromCsv(line);
                if (tp != null && !tp.bssid.isEmpty()) {
                    profiles.computeIfAbsent(tp.ssid, k -> new ArrayList<>()).add(tp);
                    count++;
                }
            }
            logger.accept("Loaded " + count + " trusted fingerprint(s) from " + Constants.FP_FILE + ".", Constants.C_LOW);
        } catch (Exception e) {
            logger.accept("Could not load fingerprints: " + e.getMessage(), Constants.C_MED);
        }
    }

    public void save() {
        try {
            List<String> lines = new ArrayList<>();
            for (List<TrustedProfile> tps : profiles.values())
                for (TrustedProfile tp : tps) lines.add(tp.toCsv());
            Files.write(Path.of(Constants.FP_FILE), lines);
        } catch (Exception e) {
            logger.accept("Save error: " + e.getMessage(), Constants.C_HIGH);
        }
    }
}
