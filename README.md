# Evil Twin Shield

**Spatio-Temporal Access-Point Attestation (STAPA)** and **automated firewall
containment** of evil twin Wi-Fi attacks on Windows endpoints. Each trusted AP
is bound to three independently hard-to-forge planes — **identity** (BSSID,
vendor OUI, security), **spatial** (the co-visible neighbor-AP set, scored by
Jaccard similarity), and **path** (gateway MAC + RTT baseline). A twin can
clone the SSID, BSSID, even the gateway MAC, but cannot simultaneously
reproduce the victim location's RF neighborhood *and* the legitimate upstream
path latency. When a rogue association is confirmed, the app quarantines all
traffic with named Windows Firewall rules, disconnects, and steers you back to
the verified AP — automatically.

All three planes are captured passively from primitives a stock OS already
exposes (the Wi-Fi scan, ARP, ICMP) — no monitor mode, no remote server, no
training data, no special hardware. See `paper/main.tex` for the full
method and its grounding in the prior literature (Gonzales 2010, Yang 2012,
Nakhila 2018, Kitisriworapan 2020).

## Features

- **STAPA fingerprinting** — enroll your real router across all three planes:
  identity (BSSID, auth, cipher, channel, radio, vendor), spatial (neighbor-AP
  context set), and path (gateway MAC + median gateway RTT). Every later
  sighting of that SSID is attested against the fingerprint.
- **Spatial factor (RF context leashing)** — an evil twin that clones the
  *exact* BSSID is still flagged because it sits in a different RF
  neighborhood (Jaccard similarity below 0.30 vs the enrolled neighbor set).
  This is the case all identity-only detectors miss.
- **Path factor (gateway + latency attestation)** — gateway MAC catches a twin
  using a different uplink; gateway RTT exceeding the enrolled baseline by
  >2.5× and >60 ms catches a same-gateway relay that adds a hop.
- **Verification-gated trust toast** — connecting to any unfingerprinted
  BSSID raises a background-capable Trust/Untrust popup; Trust runs vendor
  consistency + DNS/HTTPS validation first and refuses twins. Same-SSID
  siblings are co-trusted only when the vendor matches.
- **Instant post-connect verification** — every association (even ones made
  outside the app) gets an immediate DNS + HTTPS check. MITM evidence on a
  fingerprinted network auto-quarantines; on unverified networks a
  captive-portal-aware warning is raised instead.
- **Deauth-flood heuristic** — ≥3 involuntary drops within 90 s raises a
  deauthentication-attack alarm.
- **Four-badge classification, enterprise-aware** — `Real One` / `Roaming` /
  `Evil Twin` / `Unverified`. On campus/office ESS networks (one SSID,
  hundreds of APs, e.g. Cisco), an un-enrolled BSSID whose vendor matches the
  trusted APs with security intact is a `Roaming` candidate (LOW, +10) — it
  gets verified (DNS + gateway-MAC agreement) and auto-enrolled, never
  falsely quarantined. Mid-session roams between same-vendor APs are likewise
  verified instead of treated as hijacks.
- **Weighted risk score** — vendor-mismatched BSSID 40, auth downgrade 30,
  RF location mismatch 25, ESS roam 10, signal anomaly 10 (suppressed for roam
  candidates), channel/cipher change 10, misc 5; HIGH ≥ 50, MEDIUM ≥ 20. A
  campus roam scores 10 (LOW); a credential-downgrade twin scores ≥ 70 (HIGH);
  an exact-BSSID clone at a different location scores 25 (MEDIUM) and is
  escalated by the path factor on connection.
- **Heterogeneity-aware duplicate detection** — many same-SSID APs are normal
  for an ESS; the duplicate warning fires only when they disagree on vendor
  or security suite.
- **Firewall quarantine** — block-all inbound + outbound rules
  (`EvilTwinShield-Quarantine-In/Out`) injected on confirmed rogue
  association. Reversible (global policy never modified), crash-safe
  (leftover rules auto-removed at next startup), and threat-latched (cannot
  be lifted while still on the rogue AP).
- **Connect to Real** — retries association up to 5×, rejecting unknown
  BSSIDs, until the fingerprinted AP is reached.
- **Hijack monitor** — re-reads the active BSSID every 15 s; silent BSSID
  migration triggers quarantine + disconnect.
- **DNS + HTTPS validation** — cross-resolver DNS checks and TLS certificate
  verification for MITM evidence.
- **Auto-connect hardening** — saved Wi-Fi profiles switched to manual mode
  while the app runs (restored on exit).
- Background operation via system tray, toast popups, audible siren, F5 rescan.

## Layout

```
src/
  models/   Network, TrustedProfile (data layer; STAPA context + RTT fields)
  core/     WifiService, DetectionEngine, ContextEngine (spatial/Jaccard),
            GatewayValidator (path: ARP MAC + RTT), FirewallManager,
            FingerprintStore, NetworkMonitor, DnsValidator, VendorDatabase,
            AudioManager, AdminHelper, Constants
  ui/       EvilTwinShield (main frame), TablePanel, LogPanel, HeaderPanel,
            ButtonPanel, StatusBar, NotificationHelper
test/       SmokeTest (logic tests, no UI)
paper/      LaTeX paper + figures + Literature Review/ (cited PDFs)
presentation/  HTML deck (title + 10 content slides)
```

User data (trusted fingerprints, OUI cache) lives in
`%LOCALAPPDATA%\EvilTwinShield` — no elevation needed for enrollment.
Firewall control requires administrator rights; the app offers UAC elevation
at startup and degrades to detection-only mode if declined.

## Build & run

```powershell
# compile
javac -encoding UTF-8 -d out\production\untitled2 (Get-ChildItem -Recurse src -Filter *.java | ForEach-Object FullName)

# jar
jar cfm EvilTwinShield.jar MANIFEST.MF -C out\production\untitled2 .

# run (will offer UAC elevation for firewall control)
java -jar EvilTwinShield.jar
```

Smoke tests (no admin, no UI):

```powershell
javac -encoding UTF-8 -cp out\production\untitled2 -d out test\SmokeTest.java
java -cp "out;out\production\untitled2" SmokeTest
```

Package as a self-contained exe:

```powershell
jpackage --type app-image --name EvilTwinShield --input . --main-jar EvilTwinShield.jar --dest dist
```

Requires JDK 21+ (developed on JDK 24) and Windows 10/11.
