package ui;

import core.Constants;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

public class StatusBar {
    private final JPanel      panel;
    private final JLabel      connDot, connSsid, connBssid, fwBadge;
    private final StatusBadge connBadge;

    public StatusBar() {
        panel = new JPanel(new BorderLayout());
        panel.setBackground(Constants.C_CARD);
        panel.setBorder(new EmptyBorder(5, 14, 5, 14));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);

        connDot = new JLabel("●");
        connDot.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        connDot.setForeground(Constants.C_SUBTEXT);

        connSsid = new JLabel("Not connected");
        connSsid.setFont(new Font("Segoe UI", Font.BOLD, 12));
        connSsid.setForeground(Constants.C_SUBTEXT);

        connBadge = new StatusBadge();
        connBadge.set("");

        connBssid = new JLabel("");
        connBssid.setFont(new Font("Consolas", Font.PLAIN, 11));
        connBssid.setForeground(Constants.C_SUBTEXT);

        fwBadge = new JLabel("🟢 FW OPEN");
        fwBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        fwBadge.setForeground(Constants.C_LOW);

        left.add(connDot); left.add(connSsid); left.add(connBadge); left.add(connBssid);
        left.add(Box.createHorizontalStrut(14));
        left.add(new JSeparator(JSeparator.VERTICAL));
        left.add(Box.createHorizontalStrut(6));
        left.add(fwBadge);

        JLabel ver = new JLabel(Constants.APP_NAME + " v" + Constants.APP_VERSION + "  ");
        ver.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        ver.setForeground(Constants.C_SUBTEXT);

        panel.add(left, BorderLayout.WEST);
        panel.add(ver,  BorderLayout.EAST);
    }

    public JPanel getPanel() { return panel; }

    /** Updates the connected network display. Returns the computed badge string. */
    public void updateConnected(String ssid, String bssid, String badge) {
        if (ssid == null || ssid.isEmpty()) {
            connDot.setForeground(Constants.C_SUBTEXT);
            connSsid.setText("Not connected");
            connSsid.setForeground(Constants.C_SUBTEXT);
            connBadge.set("");
            connBssid.setText("");
            return;
        }
        Color dot, ssidColor;
        switch (badge) {
            case "Real One":   dot = Constants.C_LOW;     ssidColor = Constants.C_TEXT;  break;
            case "Evil Twin":  dot = Constants.C_HIGH;    ssidColor = Constants.C_HIGH;  break;
            case "Roaming":    dot = Constants.C_TEAL;    ssidColor = Constants.C_TEXT;  break;
            case "Unverified": dot = Constants.C_MED;     ssidColor = Constants.C_TEXT;  break;
            default:           dot = Constants.C_SUBTEXT; ssidColor = Constants.C_TEXT;
        }
        connDot.setForeground(dot);
        connSsid.setText(ssid);
        connSsid.setForeground(ssidColor);
        connBadge.set(badge);
        connBssid.setText(bssid != null && !bssid.isEmpty() ? bssid : "");
        connBssid.setForeground(Constants.C_SUBTEXT);
    }

    public void setConnecting(String ssid) {
        connDot.setForeground(Constants.C_MED);
        connSsid.setText("Verifying: " + ssid);
        connSsid.setForeground(Constants.C_MED);
        connBadge.set("");
        connBssid.setText("");
    }

    public void updateFirewallBadge(boolean blocked) {
        if (blocked) {
            fwBadge.setText("🔴 FW BLOCKED");
            fwBadge.setForeground(Constants.C_HIGH);
        } else {
            fwBadge.setText("🟢 FW OPEN");
            fwBadge.setForeground(Constants.C_LOW);
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Status-bar pill badge (standalone Swing component)
// ─────────────────────────────────────────────────────────────────────────────
class StatusBadge extends JComponent {
    private String text = "";
    private Color  pillFg = Constants.C_SUBTEXT, pillBg = null;

    void set(String badge) {
        text = badge == null ? "" : badge;
        switch (text) {
            case "Real One":   pillFg = Constants.C_LOW;     pillBg = new Color(52,211,153,50);  break;
            case "Evil Twin":  pillFg = Constants.C_HIGH;    pillBg = new Color(239,68,68,50);   break;
            case "Roaming":    pillFg = Constants.C_TEAL;    pillBg = new Color(20,184,166,40);  break;
            case "Unverified": pillFg = Constants.C_SUBTEXT; pillBg = new Color(100,116,139,25); break;
            default:           pillFg = Constants.C_SUBTEXT; pillBg = null;
        }
        setVisible(!text.isEmpty());
        revalidate();
        repaint();
    }

    @Override public Dimension getPreferredSize() {
        if (text.isEmpty()) return new Dimension(0, 0);
        FontMetrics fm = getFontMetrics(new Font("Segoe UI", Font.BOLD, 11));
        return new Dimension(fm.stringWidth(text) + 22, 22);
    }

    @Override protected void paintComponent(Graphics g) {
        if (text.isEmpty()) return;
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Font f = new Font("Segoe UI", Font.BOLD, 11);
        g2.setFont(f);
        FontMetrics fm = g2.getFontMetrics();
        int w = getWidth(), h = getHeight(), tw = fm.stringWidth(text);
        if (pillBg != null) { g2.setColor(pillBg); g2.fillRoundRect(0, 0, w, h, h, h); }
        g2.setColor(pillFg);
        g2.setStroke(new BasicStroke(1.3f));
        g2.drawRoundRect(0, 0, w-1, h-1, h, h);
        g2.drawString(text, (w - tw) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
        g2.dispose();
    }
}
