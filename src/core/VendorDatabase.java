package core;

import java.awt.Color;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.SwingUtilities;

public class VendorDatabase {
    private static final String OUI_URL = "https://www.wireshark.org/assets/json/manuf.json";

    private static final Map<String, String> BUILTIN = new HashMap<>();
    static {
        String[][] ouis = {
            {"TP-Link",  "50C7BF,98DAC4,A42BB0,EC086B,B0BE76,C80E14,90F652,98DED0"},
            {"Netgear",  "A040A0,C40415,9C3DCF,20E52A,6CB0CE,744401,28C68E,A021B7"},
            {"ASUS",     "049226,305A3A,AC84C6,107B44,2C56DC,F832E4,50465D,04D9F5"},
            {"Linksys",  "C05627,20AA4B,149182,C47B8B,48F8B3,58EF68,00173F,001CF0"},
            {"D-Link",   "00265A,B0C554,1C7EE5,CC2D8B,84C9B2,A0AB1B,F07D68,28107B"},
            {"Huawei",   "001E10,2C9EFB,48DB50,6C8D37,7054F5,AC853D,286ED4,5C4CA9"},
            {"Cisco",    "001A2F,001B0D,70691F,F4CFE2,886786,000C85,34DB9F,68BC0C"},
            {"Xiaomi",   "28E31F,64B473,F48B32,0C1DAF,9C99A0,28652F,AC2350,8CBEBE"},
            {"Tenda",    "C83A35,1C74B0,4CCBF5,50D4F7,18A6F7,989B62,D4610E,702E22"},
            {"Ubiquiti", "0418D6,44D9E7,788A20,DC9FDB,F09FC2,24A43C,E063DA,B4FBE4"},
        };
        for (String[] kv : ouis)
            for (String oui : kv[1].split(",")) BUILTIN.put(oui.trim(), kv[0]);
    }

    private final ConcurrentHashMap<String, String> db = new ConcurrentHashMap<>(BUILTIN);

    public String lookupVendor(String bssid) {
        if (bssid == null || bssid.length() < 8) return "Unknown";
        String key = bssid.replace(":", "").replace("-", "").toUpperCase();
        return key.length() >= 6 ? db.getOrDefault(key.substring(0, 6), "Unknown") : "Unknown";
    }

    public void fetchAsync(BiConsumer<String, Color> logger) {
        Thread t = new Thread(() -> {
            try {
                Path cache = Path.of(Constants.OUI_CACHE_FILE);
                if (Files.exists(cache)) {
                    long age = System.currentTimeMillis() - Files.getLastModifiedTime(cache).toMillis();
                    if (age < Constants.OUI_CACHE_TTL) {
                        int n = parseOuiJson(Files.readString(cache));
                        SwingUtilities.invokeLater(() ->
                            logger.accept("Vendor DB: " + n + " OUI entries loaded from cache.", Constants.C_LOW));
                        return;
                    }
                }
            } catch (Exception ignored) {}

            SwingUtilities.invokeLater(() ->
                logger.accept("Fetching vendor database from Wireshark OUI list...", Constants.C_SUBTEXT));
            try {
                HttpURLConnection conn = (HttpURLConnection)
                        URI.create(OUI_URL).toURL().openConnection();
                conn.setConnectTimeout(10_000);
                conn.setReadTimeout(30_000);
                conn.setRequestProperty("User-Agent", "EvilTwinShield/2.1");

                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line).append('\n');
                }
                String json = sb.toString();
                int n = parseOuiJson(json);
                try { Files.writeString(Path.of(Constants.OUI_CACHE_FILE), json); } catch (Exception ignored) {}

                SwingUtilities.invokeLater(() ->
                    logger.accept("Vendor DB: " + n + " OUI entries loaded from Wireshark.", Constants.C_LOW));
            } catch (Exception e) {
                SwingUtilities.invokeLater(() ->
                    logger.accept("Vendor DB fetch failed (" + e.getMessage() + ") — using built-in list.", Constants.C_MED));
            }
        }, "oui-fetch");
        t.setDaemon(true);
        t.start();
    }

    private int parseOuiJson(String json) {
        Map<String, String> fresh = new HashMap<>();
        Matcher m = Pattern.compile("\"([0-9a-fA-F]{6})\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        int count = 0;
        while (m.find()) { fresh.put(m.group(1).toUpperCase(), m.group(2)); count++; }
        db.putAll(fresh);
        return count;
    }
}
