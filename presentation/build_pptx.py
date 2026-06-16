#!/usr/bin/env python3
"""Generate a light-themed standard PowerPoint deck for Evil Twin Shield (STAPA)."""
import os
from pptx import Presentation
from pptx.util import Inches, Pt, Emu
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE
from pptx.oxml.ns import qn

HERE   = os.path.dirname(os.path.abspath(__file__))
PAPER  = os.path.join(HERE, "..", "paper")
IMG_ATTACK  = os.path.join(PAPER, "evil_twin_working_process.png")
IMG_DETECT  = os.path.join(PAPER, "detection_techniques.png")
IMG_PREVENT = os.path.join(PAPER, "prevention_technique.png")
OUT = os.path.join(HERE, "EvilTwinShield_Presentation.pptx")

# ── Light palette ──────────────────────────────────────────────────────────
WHITE   = RGBColor(0xFF, 0xFF, 0xFF)
BG      = RGBColor(0xF8, 0xFA, 0xFC)   # near-white slate-50
PANEL   = RGBColor(0xF1, 0xF5, 0xF9)   # slate-100
CARD    = RGBColor(0xFF, 0xFF, 0xFF)
BORDER  = RGBColor(0xE2, 0xE8, 0xF0)   # slate-200
INK     = RGBColor(0x0F, 0x17, 0x2A)   # slate-900 titles
BODY    = RGBColor(0x33, 0x41, 0x55)   # slate-700
MUTED   = RGBColor(0x64, 0x74, 0x8B)   # slate-500
INDIGO  = RGBColor(0x4F, 0x46, 0xE5)
TEAL    = RGBColor(0x0D, 0x94, 0x88)
PURPLE  = RGBColor(0x7C, 0x3A, 0xED)
RED     = RGBColor(0xDC, 0x26, 0x26)
AMBER   = RGBColor(0xD9, 0x77, 0x06)
GREEN   = RGBColor(0x05, 0x96, 0x69)

FONT = "Segoe UI"
EMU_IN = 914400

prs = Presentation()
prs.slide_width  = Inches(13.333)
prs.slide_height = Inches(7.5)
BLANK = prs.slide_layouts[6]
SW, SH = prs.slide_width, prs.slide_height


def slide():
    s = prs.slides.add_slide(BLANK)
    bg = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, 0, 0, SW, SH)
    bg.fill.solid(); bg.fill.fore_color.rgb = BG
    bg.line.fill.background()
    bg.shadow.inherit = False
    s.shapes._spTree.remove(bg._element); s.shapes._spTree.insert(2, bg._element)
    return s


def _set_font(run, size, color, bold=False, italic=False, font=FONT):
    run.font.size = Pt(size); run.font.bold = bold; run.font.italic = italic
    run.font.name = font; run.font.color.rgb = color


def text(s, x, y, w, h, runs, align=PP_ALIGN.LEFT, anchor=MSO_ANCHOR.TOP,
         space_after=4, line_spacing=1.0, wrap=True):
    """runs: list of paragraphs; each paragraph is list of (txt,size,color,bold,italic)."""
    tb = s.shapes.add_textbox(x, y, w, h); tf = tb.text_frame
    tf.word_wrap = wrap; tf.vertical_anchor = anchor
    tf.margin_left = tf.margin_right = Emu(0); tf.margin_top = tf.margin_bottom = Emu(0)
    for i, para in enumerate(runs):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.alignment = align; p.space_after = Pt(space_after); p.space_before = Pt(0)
        p.line_spacing = line_spacing
        for seg in para:
            txt, size, color = seg[0], seg[1], seg[2]
            bold = seg[3] if len(seg) > 3 else False
            italic = seg[4] if len(seg) > 4 else False
            r = p.add_run(); r.text = txt; _set_font(r, size, color, bold, italic)
    return tb


def rect(s, x, y, w, h, fill, line=None, line_w=1.0, round_=True):
    shp = s.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE if round_ else MSO_SHAPE.RECTANGLE,
                             x, y, w, h)
    if round_:
        try: shp.adjustments[0] = 0.06
        except Exception: pass
    if fill is None:
        shp.fill.background()
    else:
        shp.fill.solid(); shp.fill.fore_color.rgb = fill
    if line is None:
        shp.line.fill.background()
    else:
        shp.line.color.rgb = line; shp.line.width = Pt(line_w)
    shp.shadow.inherit = False
    return shp


def accent_bar(s, color=INDIGO):
    rect(s, 0, 0, SW, Inches(0.16), color, round_=False)


def header(s, kicker, kicker_color, title):
    accent_bar(s, kicker_color)
    text(s, Inches(0.7), Inches(0.42), Inches(12), Inches(0.4),
         [[(kicker.upper(), 13, kicker_color, True)]])
    text(s, Inches(0.7), Inches(0.78), Inches(12), Inches(0.9),
         [[(title, 30, INK, True)]])


def footer(s, n):
    text(s, Inches(0.7), Inches(7.02), Inches(8), Inches(0.35),
         [[("Evil Twin Shield  ·  STAPA + Automated Containment", 9, MUTED)]])
    text(s, Inches(11.6), Inches(7.02), Inches(1.1), Inches(0.35),
         [[(str(n), 9, MUTED)]], align=PP_ALIGN.RIGHT)


def card(s, x, y, w, h, accent=None):
    c = rect(s, x, y, w, h, CARD, BORDER, 1.0)
    if accent:
        rect(s, x, y, Inches(0.08), h, accent, round_=False)
    return c


def pill(s, x, y, label, color, w=Inches(1.7)):
    p = rect(s, x, y, w, Inches(0.38), None, color, 1.25)
    text(s, x, y, w, Inches(0.38), [[(label, 11, color, True)]],
         align=PP_ALIGN.CENTER, anchor=MSO_ANCHOR.MIDDLE)
    return p


def img_framed(s, path, x, y, w, h):
    """Fit image (3:2) into box, centered, with a light frame + caption space."""
    from PIL import Image
    iw, ih = Image.open(path).size
    box_ratio = w / h
    img_ratio = iw / ih
    if img_ratio > box_ratio:
        nw = w; nh = int(w / img_ratio)
    else:
        nh = h; nw = int(h * img_ratio)
    nx = x + (w - nw) // 2; ny = y + (h - nh) // 2
    rect(s, x, y, w, h, WHITE, BORDER, 1.0)
    s.shapes.add_picture(path, nx, ny, nw, nh)


# ════════════════════════════════════════════════════════════════════════════
# SLIDE 1 — TITLE
# ════════════════════════════════════════════════════════════════════════════
s = slide()
rect(s, 0, 0, SW, Inches(0.16), INDIGO, round_=False)
rect(s, 0, Inches(7.34), SW, Inches(0.16), TEAL, round_=False)
# Shield mark
text(s, Inches(0.7), Inches(1.5), Inches(2), Inches(1.2), [[("\U0001F6E1", 60, INDIGO)]])
text(s, Inches(0.7), Inches(2.75), Inches(12), Inches(1.6),
     [[("Evil Twin Shield", 46, INK, True)]])
text(s, Inches(0.72), Inches(3.75), Inches(11.8), Inches(1.0),
     [[("Spatio-Temporal Access-Point Attestation & Automated", 22, INDIGO, True)],
      [("Firewall Containment of Evil Twin Wi-Fi Attacks on User Endpoints", 22, INDIGO, True)]],
     line_spacing=1.05)
text(s, Inches(0.72), Inches(4.95), Inches(11.6), Inches(0.9),
     [[("Binding every trusted access point to three hard-to-forge planes — identity, location, and "
        "path — then quarantining traffic and steering the user back to the real network. Automatically.",
        14, BODY)]], line_spacing=1.15)
for i, (lbl, col) in enumerate([("Real One", GREEN), ("Roaming", TEAL),
                                 ("Evil Twin", RED), ("Unverified", MUTED)]):
    pill(s, Inches(0.72 + i * 1.95), Inches(6.1), lbl, col, w=Inches(1.75))

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 2 — THE PROBLEM
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "01 · The Problem", RED, "One SSID, two routers — the device can't tell")
text(s, Inches(0.7), Inches(1.75), Inches(12), Inches(1.0),
     [[("An ", 15, BODY), ("evil twin", 15, RED, True),
       (" is a rogue access point broadcasting the same network name (SSID) as a network you "
        "trust. Operating systems reconnect to saved networks by name alone — so the attacker "
        "only needs a stronger signal.", 15, BODY)]], line_spacing=1.2)
stats = [("$0", RED, "Attack cost — any laptop or phone hotspot can clone an SSID in minutes"),
         ("100%", AMBER, "Of victim traffic flows through the attacker once associated"),
         ("0 clicks", INDIGO, "Needed from the victim — auto-reconnect joins the twin silently")]
cw = Inches(3.86); gap = Inches(0.2); x0 = Inches(0.7); y0 = Inches(3.0)
for i, (big, col, desc) in enumerate(stats):
    x = x0 + i * (cw + gap)
    card(s, x, y0, cw, Inches(2.5), col)
    text(s, x + Inches(0.3), y0 + Inches(0.35), cw - Inches(0.5), Inches(0.9),
         [[(big, 40, col, True)]])
    text(s, x + Inches(0.3), y0 + Inches(1.35), cw - Inches(0.55), Inches(1.0),
         [[(desc, 13, BODY)]], line_spacing=1.15)
text(s, Inches(0.7), Inches(5.9), Inches(12), Inches(0.8),
     [[("Once connected, the attacker can capture credentials, redirect DNS, strip TLS, and "
        "inject content — a full man-in-the-middle position.", 13, MUTED, False, True)]])
footer(s, 2)

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 3 — HOW THE ATTACK WORKS (image)
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "02 · Attack Anatomy", RED, "How an evil twin attack unfolds")
img_framed(s, IMG_ATTACK, Inches(0.7), Inches(1.75), Inches(7.4), Inches(4.95))
# Right column — 5 stages
stages = [("1  Reconnaissance", "Capture SSID, BSSID, channel, encryption of the target"),
          ("2  Rogue AP", "Stand up a clone with the same SSID & security config"),
          ("3  Deauth burst", "Forged deauth frames kick clients off the real AP"),
          ("4  Auto-join", "Devices reconnect to the strongest transmitter — the twin"),
          ("5  Interception", "MITM: credentials, DNS redirection, TLS strip, injection")]
x = Inches(8.35); y = Inches(1.8); h = Inches(0.94)
for i, (t, d) in enumerate(stages):
    col = RED if i == 4 else INK
    card(s, x, y + i * (h + Inches(0.04)), Inches(4.25), h, RED if i == 4 else INDIGO)
    text(s, x + Inches(0.28), y + i * (h + Inches(0.04)) + Inches(0.12),
         Inches(3.85), Inches(0.35), [[(t, 13, col, True)]])
    text(s, x + Inches(0.28), y + i * (h + Inches(0.04)) + Inches(0.46),
         Inches(3.85), Inches(0.45), [[(d, 10.5, BODY)]], line_spacing=1.05)
footer(s, 3)

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 4 — THE GAP IN PRIOR WORK
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "03 · The Gap in Prior Work", AMBER, "Each defense uses one factor — at a steep cost")
papers = [("Context / location — Gonzales 2010",
           "Bind trust to the AP neighborhood. Needs an 802.1X protocol change + crowd-sourcing server."),
          ("Inter-packet timing — Yang 2012",
           "Detect the twin's extra hop from packet timing. Needs a remote server + training data."),
          ("Gateway independence — Nakhila 2018",
           "Catch same- and different-uplink twins via virtual clients. Needs monitor mode + LORCON."),
          ("RTT while walking — Kitisriworapan 2020",
           "Classify rogue APs from RTT + MCS (F=0.9). Needs the user to walk + MCS data access.")]
cw = Inches(5.95); ch = Inches(1.7); gx = Inches(0.2); gy = Inches(0.2)
x0 = Inches(0.7); y0 = Inches(1.8)
for i, (t, d) in enumerate(papers):
    x = x0 + (i % 2) * (cw + gx); y = y0 + (i // 2) * (ch + gy)
    card(s, x, y, cw, ch, AMBER)
    text(s, x + Inches(0.3), y + Inches(0.22), cw - Inches(0.55), Inches(0.5),
         [[(t, 15, INK, True)]])
    text(s, x + Inches(0.3), y + Inches(0.75), cw - Inches(0.55), Inches(0.85),
         [[(d, 12.5, BODY)]], line_spacing=1.15)
card(s, Inches(0.7), Inches(5.95), Inches(11.9), Inches(0.85), INDIGO)
text(s, Inches(1.0), Inches(5.95), Inches(11.4), Inches(0.85),
     [[("The gap:  ", 14, INDIGO, True),
       ("no one fuses the spatial + path factors on stock-OS primitives — and none of them act on "
        "the verdict. That is STAPA.", 14, BODY)]], anchor=MSO_ANCHOR.MIDDLE)
footer(s, 4)

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 5 — STAPA: THE NOVEL APPROACH
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "04 · STAPA — The Novel Approach", INDIGO,
       "Bind the AP to three planes a twin can't all fake")
text(s, Inches(0.7), Inches(1.72), Inches(12), Inches(0.6),
     [[("An attacker can clone the SSID, the BSSID, even the gateway MAC — but cannot ", 13.5, BODY),
       ("simultaneously", 13.5, INK, True),
       (" be at the victim's location and on its upstream path.", 13.5, BODY)]], line_spacing=1.15)
planes = [("PLANE 1 · IDENTITY", INDIGO, "Who the hardware claims to be",
           "BSSID + vendor OUI + security suite. Cheap to clone — necessary, not sufficient."),
          ("PLANE 2 · SPATIAL", TEAL, "Where it physically is",
           "Jaccard similarity of the co-visible neighbor-AP set vs enrollment. Catches an "
           "exact-BSSID clone at a different location — the case identity misses."),
          ("PLANE 3 · PATH", PURPLE, "How it reaches the Internet",
           "Gateway MAC (different-uplink twin) + gateway RTT baseline (same-gateway relay adds "
           "latency). Via ARP & ICMP only.")]
cw = Inches(3.86); x0 = Inches(0.7); y0 = Inches(2.5); ch = Inches(2.95)
for i, (tag, col, h3, body) in enumerate(planes):
    x = x0 + i * (cw + Inches(0.2))
    card(s, x, y0, cw, ch, col)
    text(s, x + Inches(0.3), y0 + Inches(0.25), cw - Inches(0.55), Inches(0.35),
         [[(tag, 12, col, True)]])
    text(s, x + Inches(0.3), y0 + Inches(0.72), cw - Inches(0.55), Inches(0.5),
         [[(h3, 15, INK, True)]])
    text(s, x + Inches(0.3), y0 + Inches(1.4), cw - Inches(0.55), Inches(1.4),
         [[(body, 12, BODY)]], line_spacing=1.18)
card(s, Inches(0.7), Inches(5.75), Inches(11.9), Inches(0.95), GREEN)
text(s, Inches(1.0), Inches(5.75), Inches(11.4), Inches(0.95),
     [[("The novelty:  ", 13.5, GREEN, True),
       ("prior work needed a server, monitor mode, or walking for one plane. STAPA fuses all three "
        "from the ordinary Wi-Fi scan, ARP, and ICMP — then acts on the verdict.", 13.5, BODY)]],
     anchor=MSO_ANCHOR.MIDDLE, line_spacing=1.1)
footer(s, 5)

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 6 — DETECTION METHODOLOGY (image) + scoring
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "05 · Detection Methodology", INDIGO, "Fingerprint the real AP, score everything else")
img_framed(s, IMG_DETECT, Inches(0.7), Inches(1.75), Inches(6.6), Inches(4.95))
x = Inches(7.55); w = Inches(5.05)
text(s, x, Inches(1.8), w, Inches(0.4), [[("WEIGHTED RISK SCORE  ·  HIGH ≥ 50  ·  MED ≥ 20", 12, MUTED, True)]])
weights = [("Vendor-mismatched BSSID", 40, RED),
           ("Auth downgrade (e.g. WPA2→Open)", 30, AMBER),
           ("RF location mismatch (spatial)", 25, TEAL),
           ("ESS roam candidate", 10, INDIGO),
           ("Signal anomaly / channel / cipher", 10, MUTED),
           ("Open / unknown vendor / radio", 5, MUTED)]
yb = Inches(2.3); bh = Inches(0.5); maxw = 4.4
for i, (lbl, val, col) in enumerate(weights):
    yy = yb + i * (bh + Inches(0.12))
    rect(s, x, yy, Inches(maxw), Inches(0.34), PANEL, round_=True)
    rect(s, x, yy, Inches(maxw * val / 40.0), Inches(0.34), col, round_=True)
    text(s, x + Inches(0.12), yy, Inches(maxw - 0.5), Inches(0.34),
         [[(lbl, 11, INK, True)]], anchor=MSO_ANCHOR.MIDDLE)
    text(s, x + Inches(maxw + 0.08), yy, Inches(0.5), Inches(0.34),
         [[("+" + str(val), 12, col, True)]], anchor=MSO_ANCHOR.MIDDLE)
text(s, x, Inches(6.15), w, Inches(0.7),
     [[("Only attack-shaped configs cross HIGH: foreign hardware (40) + credential downgrade (30) "
        "clear it together; a campus roam stays LOW (10).", 11, MUTED, False, True)]],
     line_spacing=1.12)
footer(s, 6)

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 7 — STAPA FACTORS IN DEPTH
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "06 · STAPA Factors in Depth", TEAL, "Spatial leashing + path attestation")
# Spatial card
card(s, Inches(0.7), Inches(1.8), Inches(5.85), Inches(4.9), TEAL)
text(s, Inches(1.0), Inches(2.05), Inches(5.3), Inches(0.4), [[("SPATIAL · RF CONTEXT LEASHING", 13, TEAL, True)]])
text(s, Inches(1.0), Inches(2.55), Inches(5.3), Inches(0.9),
     [[("A location is characterized by the set of co-visible neighbor BSSIDs at enrollment. "
        "Agreement is the Jaccard index:", 12.5, BODY)]], line_spacing=1.18)
card(s, Inches(1.0), Inches(3.5), Inches(5.25), Inches(0.85), None)
text(s, Inches(1.0), Inches(3.5), Inches(5.25), Inches(0.85),
     [[("J(Ce, Cl) = |Ce ∩ Cl| / |Ce ∪ Cl|", 18, TEAL, True)]],
     align=PP_ALIGN.CENTER, anchor=MSO_ANCHOR.MIDDLE)
text(s, Inches(1.0), Inches(4.55), Inches(5.3), Inches(2.0),
     [[("•  J < 0.30  →  different RF neighborhood = physically elsewhere", 12, BODY)],
      [("•  Catches an exact-BSSID clone — invisible to identity checks", 12, BODY)],
      [("•  Needs ≥ 4 enrolled neighbors; else the check abstains", 12, BODY)],
      [("•  Free by-product of the OS scan — no server (cf. Gonzales)", 12, BODY)]],
     line_spacing=1.25, space_after=6)
# Path card
card(s, Inches(6.75), Inches(1.8), Inches(5.85), Inches(4.9), PURPLE)
text(s, Inches(7.05), Inches(2.05), Inches(5.3), Inches(0.4), [[("PATH · GATEWAY + LATENCY ATTESTATION", 13, PURPLE, True)]])
text(s, Inches(7.05), Inches(2.55), Inches(5.3), Inches(1.7),
     [[("Gateway MAC", 13, INK, True), ("  (pinned via ARP)", 12, MUTED)],
      [("Re-resolved on every reconnect. A twin NATs victims through its own gateway hardware "
        "→ MAC mismatch exposes the different-uplink variant.", 12, BODY)]],
     line_spacing=1.18, space_after=8)
text(s, Inches(7.05), Inches(4.35), Inches(5.3), Inches(2.2),
     [[("Gateway RTT", 13, INK, True), ("  (median ICMP baseline)", 12, MUTED)],
      [("Re-measured on connect. A same-gateway relay inserts an extra hop; when live RTT exceeds "
        "the baseline by > 2.5× and > 60 ms, the path is flagged as relayed.", 12, BODY)],
      [("Server-free analogue of Yang / Kitisriworapan timing.", 11.5, MUTED, False, True)]],
     line_spacing=1.18, space_after=8)
footer(s, 7)

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 8 — PREVENTION & CONTAINMENT (image)
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "07 · Prevention & Containment", GREEN, "Acting on the verdict — firewall quarantine")
img_framed(s, IMG_PREVENT, Inches(0.7), Inches(1.75), Inches(6.6), Inches(4.95))
x = Inches(7.55); w = Inches(5.05)
text(s, x, Inches(1.78), w, Inches(0.8),
     [[("On a confirmed rogue association, two named block-all rules are injected into the Windows "
        "firewall — block overrides allow, so traffic stops instantly.", 12.5, BODY)]], line_spacing=1.15)
props = [("↩  Reversible", "Global policy untouched; deleting two named rules restores the exact prior posture."),
         ("⚡  Crash-safe", "Leftover rules are clearly named and auto-removed at next startup."),
         ("\U0001F512  Threat-latched", "Cannot lift while still on the rogue AP — only a verified AP or disconnect releases it.")]
y = Inches(2.85)
for i, (t, d) in enumerate(props):
    yy = y + i * Inches(1.05)
    card(s, x, yy, w, Inches(0.95), GREEN)
    text(s, x + Inches(0.28), yy + Inches(0.13), w - Inches(0.5), Inches(0.35),
         [[(t, 13, GREEN, True)]])
    text(s, x + Inches(0.28), yy + Inches(0.46), w - Inches(0.5), Inches(0.45),
         [[(d, 11, BODY)]], line_spacing=1.05)
footer(s, 8)

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 9 — ENTERPRISE-AWARE / BADGES
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "08 · Enterprise-Aware Classification", INDIGO,
       "Works on campus ESS — one SSID, hundreds of APs")
text(s, Inches(0.7), Inches(1.72), Inches(12), Inches(0.55),
     [[("A naïve ‘unknown BSSID = twin’ rule collapses on a university campus. STAPA assigns "
        "four badges and treats a same-vendor roam as legitimate.", 13.5, BODY)]], line_spacing=1.15)
badges = [("Real One", GREEN, "BSSID + location + path all match the fingerprint."),
          ("Roaming", TEAL, "Unknown BSSID, same vendor, security intact — an ESS member; verified then auto-enrolled."),
          ("Evil Twin", RED, "Foreign hardware, security downgrade, or RF-location mismatch → HIGH, quarantine."),
          ("Unverified", MUTED, "Saved SSID with no fingerprint yet — watched, not trusted.")]
y0 = Inches(2.55)
for i, (lbl, col, desc) in enumerate(badges):
    yy = y0 + i * Inches(0.92)
    card(s, Inches(0.7), yy, Inches(11.9), Inches(0.82), col)
    pill(s, Inches(1.0), yy + Inches(0.22), lbl, col, w=Inches(1.85))
    text(s, Inches(3.1), yy, Inches(9.2), Inches(0.82),
         [[(desc, 13, BODY)]], anchor=MSO_ANCHOR.MIDDLE)
footer(s, 9)

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 10 — IMPLEMENTATION & ARCHITECTURE
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "09 · Implementation", INDIGO, "A production Windows application")
layers = [("DATA LAYER", PURPLE, "Network observations + persistent TrustedProfile store "
           "(identity, spatial context, path baseline) — per-user, no elevation."),
          ("CORE LAYER", INDIGO, "WifiService · DetectionEngine · ContextEngine (Jaccard) · "
           "GatewayValidator (MAC + RTT) · FirewallManager · DNS/HTTPS validator · NetworkMonitor."),
          ("PRESENTATION", TEAL, "Live risk-classified dashboard, security log, tray notifications, "
           "action toasts, audible siren — runs minimized in the background.")]
cw = Inches(3.86); x0 = Inches(0.7); y0 = Inches(1.8); ch = Inches(2.5)
for i, (tag, col, body) in enumerate(layers):
    x = x0 + i * (cw + Inches(0.2))
    card(s, x, y0, cw, ch, col)
    text(s, x + Inches(0.3), y0 + Inches(0.25), cw - Inches(0.55), Inches(0.4),
         [[(tag, 12.5, col, True)]])
    text(s, x + Inches(0.3), y0 + Inches(0.8), cw - Inches(0.55), Inches(1.6),
         [[(body, 12, BODY)]], line_spacing=1.2)
specs = [("Java / JDK 24", "~2,900 LOC, Swing UI"),
         ("netsh wlan", "scan & association control"),
         ("ARP + ICMP", "path attestation"),
         ("netsh advfirewall", "named-rule quarantine")]
y = Inches(4.55); cw2 = Inches(2.9)
for i, (a, b) in enumerate(specs):
    x = x0 + i * (cw2 + Inches(0.13))
    card(s, x, y, cw2, Inches(1.4))
    text(s, x + Inches(0.22), y + Inches(0.22), cw2 - Inches(0.4), Inches(0.5),
         [[(a, 14, INDIGO, True)]])
    text(s, x + Inches(0.22), y + Inches(0.72), cw2 - Inches(0.4), Inches(0.6),
         [[(b, 11.5, BODY)]], line_spacing=1.1)
text(s, Inches(0.7), Inches(6.2), Inches(12), Inches(0.5),
     [[("Trusted fingerprints persist as RFC-4180 CSV in %LOCALAPPDATA%; firewall control "
        "requests UAC elevation and degrades to detection-only if declined.", 11.5, MUTED, False, True)]])
footer(s, 10)

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 11 — FUNCTIONAL EVALUATION
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "10 · Functional Evaluation", INDIGO, "Contained in seconds across live scenarios")
rows = [("Exact-BSSID clone, different location", "Spatial factor flags (Jaccard ≈ 0)"),
        ("Same-gateway relay (longer path)", "Path RTT exceeds baseline → quarantine"),
        ("Different-uplink twin (4G modem)", "Gateway-MAC mismatch → quarantine"),
        ("OS auto-joins twin (stronger signal)", "Detected ≤ 4 s; quarantine before interaction"),
        ("Mid-session BSSID hijack", "Detected ≤ 15 s; quarantine + disconnect"),
        ("DNS redirection by rogue gateway", "Cross-resolver mismatch flagged"),
        ("Trust attempted on a live twin", "Enrollment refused (vendor / DNS fail)"),
        ("Campus roam to unenrolled Cisco AP", "Verified & auto-enrolled — no false alarm"),
        ("Rogue AP inside campus ESS", "Classified Evil Twin (HIGH ≥ 70)"),
        ("Crash while quarantined", "Named rules self-heal at next startup")]
x = Inches(0.7); y = Inches(1.8); w = Inches(11.9); rh = Inches(0.46)
# header row
rect(s, x, y, Inches(7.0), rh, INDIGO, round_=False)
rect(s, x + Inches(7.0), y, Inches(4.9), rh, TEAL, round_=False)
text(s, x + Inches(0.2), y, Inches(6.8), rh, [[("SCENARIO", 12, WHITE, True)]], anchor=MSO_ANCHOR.MIDDLE)
text(s, x + Inches(7.2), y, Inches(4.6), rh, [[("OBSERVED BEHAVIOR", 12, WHITE, True)]], anchor=MSO_ANCHOR.MIDDLE)
for i, (sc, res) in enumerate(rows):
    yy = y + rh + i * Inches(0.44)
    bg = WHITE if i % 2 == 0 else PANEL
    rect(s, x, yy, w, Inches(0.44), bg, round_=False)
    hot = i < 3
    text(s, x + Inches(0.2), yy, Inches(6.8), Inches(0.44),
         [[(sc, 11.5, INK, hot)]], anchor=MSO_ANCHOR.MIDDLE)
    text(s, x + Inches(7.2), yy, Inches(4.6), Inches(0.44),
         [[("✓  " + res, 11.5, GREEN if hot else BODY, hot)]], anchor=MSO_ANCHOR.MIDDLE)
footer(s, 11)

# ════════════════════════════════════════════════════════════════════════════
# SLIDE 12 — CONCLUSION
# ════════════════════════════════════════════════════════════════════════════
s = slide()
header(s, "11 · Conclusion", GREEN, "From detection to protection")
stats = [("≤ 4 s", GREEN, "rogue association detected — exposure bounded, not unbounded"),
         ("0", INDIGO, "extra hardware, drivers, or infrastructure cooperation required"),
         ("3", TEAL, "attestation planes fused — a twin must defeat all at once")]
cw = Inches(3.86); x0 = Inches(0.7); y0 = Inches(1.85)
for i, (big, col, desc) in enumerate(stats):
    x = x0 + i * (cw + Inches(0.2))
    card(s, x, y0, cw, Inches(2.1), col)
    text(s, x + Inches(0.3), y0 + Inches(0.3), cw - Inches(0.5), Inches(0.9), [[(big, 40, col, True)]])
    text(s, x + Inches(0.3), y0 + Inches(1.25), cw - Inches(0.55), Inches(0.8),
         [[(desc, 12.5, BODY)]], line_spacing=1.15)
card(s, Inches(0.7), Inches(4.2), Inches(11.9), Inches(1.0), TEAL)
text(s, Inches(1.0), Inches(4.2), Inches(11.4), Inches(1.0),
     [[("STAPA in one line:  ", 14, TEAL, True),
       ("fuse identity + location + path on stock-OS primitives, so a twin must defeat all three at "
        "once — then act on it with reversible firewall containment.", 14, BODY)]],
     anchor=MSO_ANCHOR.MIDDLE, line_spacing=1.1)
text(s, Inches(0.7), Inches(5.5), Inches(12), Inches(0.4), [[("FUTURE WORK", 12, MUTED, True)]])
text(s, Inches(0.7), Inches(5.9), Inches(11.9), Inches(0.9),
     [[("•  Clock-skew / frame-timing as a 4th plane    •  Linux port (nmcli / nftables)    "
        "•  802.11w protected management frames    •  ML-learned weighting of the three planes",
        12.5, BODY)]], line_spacing=1.3)
footer(s, 12)

prs.save(OUT)
print("Saved", OUT, "with", len(prs.slides._sldIdLst), "slides")
