package core;

import java.net.InetAddress;
import java.net.URI;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import javax.naming.Context;
import javax.naming.directory.*;
import javax.net.ssl.HttpsURLConnection;

public class DnsValidator {

    public static final String[] PROBE_DOMAINS =
            {"www.google.com", "www.cloudflare.com", "www.microsoft.com"};

    /** Outcome of a full DNS + HTTPS validation pass. */
    public static class ScanResult {
        public final List<String> okLines     = new ArrayList<>();
        public final List<String> issues      = new ArrayList<>();   // strong MITM signals
        public final List<String> inconclusive = new ArrayList<>();  // resolver errors etc.
        public boolean clean() { return issues.isEmpty(); }
    }

    /**
     * Runs the complete validation suite (blocking, several seconds).
     * Strong signals only: DNS answers redirected into private address
     * space, or a failed/intercepted TLS handshake.
     */
    public static ScanResult fullScan() {
        ScanResult r = new ScanResult();
        for (String d : PROBE_DOMAINS) {
            try {
                String result = checkDomain(d);
                if (result != null && result.startsWith("HIJACK:")) {
                    r.issues.add("DNS HIJACK: " + d + " → " + result.substring(7));
                } else {
                    r.okLines.add("DNS: " + d + " → " + InetAddress.getByName(d).getHostAddress());
                }
            } catch (Exception e) {
                r.inconclusive.add("DNS: " + d + " — " + e.getMessage());
            }
        }
        String cert = checkHttpsCert();
        if (cert == null)                    r.issues.add("HTTPS certificate handshake failed — possible MITM");
        else if (cert.startsWith("ERROR"))   r.inconclusive.add("HTTPS: " + cert);
        else                                 r.okLines.add("HTTPS cert: " + cert);
        return r;
    }

    public static String queryDns(String domain, String server) {
        try {
            Hashtable<String, String> env = new Hashtable<>();
            env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory");
            env.put(Context.PROVIDER_URL, "dns://" + server);
            DirContext ctx = new InitialDirContext(env);
            Attributes attrs = ctx.getAttributes(domain, new String[]{"A"});
            ctx.close();
            return attrs.get("A") != null ? attrs.get("A").get().toString() : "NONE";
        } catch (Exception e) { return "ERROR"; }
    }

    public static boolean isPrivateIp(String ip) {
        if (ip == null) return false;
        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("169.254."))
            return true;
        // 172.16.0.0/12 covers 172.16.x.x through 172.31.x.x
        if (ip.startsWith("172.")) {
            try {
                int second = Integer.parseInt(ip.split("\\.")[1]);
                return second >= 16 && second <= 31;
            } catch (Exception ignored) {}
        }
        // 100.64.0.0/10 — carrier-grade NAT, also used by captive portals
        if (ip.startsWith("100.")) {
            try {
                int second = Integer.parseInt(ip.split("\\.")[1]);
                return second >= 64 && second <= 127;
            } catch (Exception ignored) {}
        }
        return false;
    }

    /** Returns issuer string if OK, null if MITM (SSLHandshakeException), "ERROR" on other failure. */
    public static String checkHttpsCert() {
        try {
            HttpsURLConnection conn = (HttpsURLConnection)
                    URI.create("https://www.google.com").toURL().openConnection();
            conn.setConnectTimeout(5000);
            conn.connect();
            Certificate[] certs = conn.getServerCertificates();
            String issuer = "";
            if (certs.length > 0 && certs[0] instanceof X509Certificate)
                issuer = ((X509Certificate) certs[0]).getIssuerX500Principal().getName();
            conn.disconnect();
            return issuer.isEmpty() ? "UNKNOWN" : issuer;
        } catch (javax.net.ssl.SSLHandshakeException e) {
            return null;
        } catch (Exception e) {
            return "ERROR:" + e.getMessage();
        }
    }

    /** Returns null if OK, or "HIJACK:ip" if the resolved IP looks hijacked. */
    public static String checkDomain(String domain) throws Exception {
        String netIp = InetAddress.getByName(domain).getHostAddress();
        String refIp = queryDns(domain, "8.8.8.8");
        if (!netIp.equals(refIp) && isPrivateIp(netIp)) return "HIJACK:" + netIp;
        return null;
    }
}
