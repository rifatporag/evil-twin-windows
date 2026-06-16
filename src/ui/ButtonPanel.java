package ui;

import core.Constants;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

public class ButtonPanel {
    private final JPanel  panel;
    final JButton scanBtn, connectBtn, connectRealBtn, disconnectBtn, dnsBtn, trustBtn, untrustBtn;
    final JButton blockFwBtn, allowFwBtn;

    public ButtonPanel() {
        panel = new JPanel();
        panel.setBackground(Constants.C_PANEL);
        panel.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Constants.C_BORDER));
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.add(sectionLabel("ACTIONS"));

        scanBtn        = flatBtn("↻  Scan Networks",   Constants.C_ACCENT);
        connectBtn     = flatBtn("✓  Safe Connect",     Constants.C_LOW);
        connectRealBtn = flatBtn("↗  Connect to Real",  Constants.C_TEAL);
        disconnectBtn  = flatBtn("✕  Disconnect",       Constants.C_HIGH);
        dnsBtn         = flatBtn("⊙  DNS Check",        Constants.C_MED);
        trustBtn       = flatBtn("★  Trust Selected",   Constants.C_PURPLE);
        untrustBtn     = flatBtn("✩  Untrust Selected", Constants.C_PURPLE);
        blockFwBtn     = flatBtn("🔴  Block Firewall",  Constants.C_HIGH);
        allowFwBtn     = flatBtn("🟢  Allow Firewall",  Constants.C_LOW);

        scanBtn.setToolTipText("Rescan nearby access points now (F5)");
        connectBtn.setToolTipText("Connect to the selected network with risk checks and BSSID verification");
        connectRealBtn.setToolTipText("Force-connect to the fingerprinted real AP, retrying past the evil twin");
        disconnectBtn.setToolTipText("Disconnect Wi-Fi and lift the firewall quarantine");
        dnsBtn.setToolTipText("Validate DNS answers and the HTTPS certificate chain");
        trustBtn.setToolTipText("Save the selected AP's fingerprint (BSSID, auth, channel...) as trusted");
        untrustBtn.setToolTipText("Remove the selected AP's fingerprint from the trusted store");
        blockFwBtn.setToolTipText("Manually activate the block-all firewall quarantine");
        allowFwBtn.setToolTipText("Manually lift the quarantine and restore normal traffic");

        for (JButton b : new JButton[]{scanBtn, connectBtn, connectRealBtn, disconnectBtn, dnsBtn, trustBtn, untrustBtn})
            addBtn(b);

        // Separator between WiFi and FW actions
        panel.add(Box.createVerticalStrut(6));
        JSeparator sep = new JSeparator(JSeparator.HORIZONTAL);
        sep.setForeground(Constants.C_BORDER);
        sep.setBackground(Constants.C_BORDER);
        sep.setAlignmentX(Component.LEFT_ALIGNMENT);
        sep.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        panel.add(sep);
        panel.add(Box.createVerticalStrut(6));

        addBtn(blockFwBtn);
        addBtn(allowFwBtn);
        panel.add(Box.createVerticalGlue());
    }

    public JPanel getPanel() { return panel; }

    private void addBtn(JButton b) {
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, b.getPreferredSize().height));
        panel.add(Box.createVerticalStrut(3));
        panel.add(b);
    }

    private JButton flatBtn(String text, Color accent) {
        JButton btn = new JButton(text) {
            boolean hover;
            { addMouseListener(new MouseAdapter() {
                public void mouseEntered(MouseEvent e){hover=true;repaint();}
                public void mouseExited(MouseEvent e){hover=false;repaint();}
            }); }
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g;
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(hover ? accent.darker()
                        : new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 28));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                if (!hover) {
                    g2.setColor(accent);
                    g2.setStroke(new BasicStroke(1f));
                    g2.drawRoundRect(0, 0, getWidth()-1, getHeight()-1, 8, 8);
                }
                super.paintComponent(g);
            }
        };
        btn.setForeground(accent);
        btn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btn.setBorder(new EmptyBorder(9, 14, 9, 14));
        btn.setFocusPainted(false);
        btn.setContentAreaFilled(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private JLabel sectionLabel(String text) {
        JLabel l = new JLabel("  " + text);
        l.setFont(new Font("Segoe UI", Font.BOLD, 11));
        l.setForeground(Constants.C_SUBTEXT);
        l.setBorder(new EmptyBorder(9, 6, 5, 0));
        l.setBackground(Constants.C_BG);
        l.setOpaque(true);
        return l;
    }
}
