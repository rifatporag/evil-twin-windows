package ui;

import core.Constants;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

public class HeaderPanel {
    private final JPanel panel;
    private final JLabel countdownLabel;
    private final JLabel statusLabel;
    private final JLabel fwIndicator;
    final JLabel          threatCard;
    final JLabel          networkCard;

    public HeaderPanel() {
        threatCard  = makeStatChip("0 Threats",  Constants.C_HIGH);
        networkCard = makeStatChip("0 Networks", Constants.C_ACCENT);

        panel = new JPanel(new BorderLayout()) {
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g;
                g2.setPaint(new GradientPaint(0, 0, new Color(18,12,48), getWidth(), 0, new Color(10,22,52)));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(Constants.C_ACCENT);
                g2.fillRect(0, getHeight()-2, getWidth(), 2);
            }
        };
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(12, 18, 0, 18));

        JPanel left = new JPanel(new GridLayout(2, 1, 0, 2));
        left.setOpaque(false);
        JLabel title = new JLabel("  🛡  EVIL TWIN SHIELD");
        title.setFont(new Font("Segoe UI", Font.BOLD, 20));
        title.setForeground(Constants.C_TEXT);
        JLabel sub = new JLabel("     Wi-Fi Security Manager — Real-Time Protection & Fingerprinting");
        sub.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        sub.setForeground(Constants.C_SUBTEXT);
        left.add(title); left.add(sub);

        countdownLabel = new JLabel("Next scan in 30s  ");
        countdownLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        countdownLabel.setForeground(Constants.C_SUBTEXT);

        fwIndicator = new JLabel("  🟢 FW  ");
        fwIndicator.setFont(new Font("Segoe UI", Font.BOLD, 12));
        fwIndicator.setForeground(Constants.C_LOW);

        statusLabel = new JLabel("  ● LIVE  ");
        statusLabel.setFont(new Font("Segoe UI", Font.BOLD, 13));
        statusLabel.setForeground(Constants.C_LOW);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 4));
        right.setOpaque(false);
        right.add(countdownLabel);
        right.add(fwIndicator);
        right.add(statusLabel);

        panel.add(left,         BorderLayout.WEST);
        panel.add(right,        BorderLayout.EAST);
        panel.add(buildStatsBar(), BorderLayout.SOUTH);
    }

    public JPanel getPanel() { return panel; }

    public void setCountdown(int secs) {
        countdownLabel.setText("Next scan in " + secs + "s  ");
    }

    public void setStatusScanning() {
        statusLabel.setText("  ● SCANNING  ");
        statusLabel.setForeground(Constants.C_MED);
    }

    public void setStatusLive() {
        statusLabel.setText("  ● LIVE  ");
        statusLabel.setForeground(Constants.C_LOW);
    }

    public void setStatusThreat() {
        statusLabel.setText("  ● THREAT  ");
        statusLabel.setForeground(Constants.C_HIGH);
    }

    public void updateFirewallIndicator(boolean blocked) {
        if (blocked) {
            fwIndicator.setText("  🔴 FW  ");
            fwIndicator.setForeground(Constants.C_HIGH);
        } else {
            fwIndicator.setText("  🟢 FW  ");
            fwIndicator.setForeground(Constants.C_LOW);
        }
    }

    public void updateStats(int threats, int total) {
        threatCard.setText(threats + (threats == 1 ? " Threat" : " Threats"));
        networkCard.setText(total + " Networks");
    }

    private JPanel buildStatsBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        bar.setOpaque(false);
        JLabel legend = new JLabel(
            "   Badges:  " +
            "  ✓ Real One = verified fingerprint   " +
            "  ⇄ Roaming = same-vendor ESS member (campus/mesh)   " +
            "  ⚠ Evil Twin = unknown hardware on trusted SSID   " +
            "  ? Unverified = no fingerprint yet");
        legend.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        legend.setForeground(Constants.C_SUBTEXT);
        bar.add(threatCard); bar.add(networkCard); bar.add(legend);
        return bar;
    }

    private JLabel makeStatChip(String text, Color accent) {
        JLabel lbl = new JLabel(text) {
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g;
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 25));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.setColor(accent);
                g2.setStroke(new BasicStroke(1.2f));
                g2.drawRoundRect(0, 0, getWidth()-1, getHeight()-1, 12, 12);
                super.paintComponent(g);
            }
        };
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lbl.setForeground(accent);
        lbl.setBorder(new EmptyBorder(4, 14, 4, 14));
        lbl.setOpaque(false);
        return lbl;
    }
}
