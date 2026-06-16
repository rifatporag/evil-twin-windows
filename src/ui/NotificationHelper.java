package ui;

import core.Constants;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import javax.swing.*;

public class NotificationHelper {
    private TrayIcon trayIcon;

    public NotificationHelper(TrayIcon trayIcon) {
        this.trayIcon = trayIcon;
    }

    public void setTrayIcon(TrayIcon icon) { this.trayIcon = icon; }

    public void notify(String title, String message, TrayIcon.MessageType type) {
        if (trayIcon != null) trayIcon.displayMessage(title, message, type);
        Color accent = type == TrayIcon.MessageType.ERROR   ? Constants.C_HIGH
                     : type == TrayIcon.MessageType.WARNING ? Constants.C_MED : Constants.C_LOW;
        showPopup(title, message, accent);
    }

    public void showPopup(String title, String message, Color accent) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> showPopup(title, message, accent));
            return;
        }
        JDialog popup = new JDialog((Frame) null, false);
        popup.setUndecorated(true);
        popup.setAlwaysOnTop(true);
        popup.setFocusableWindowState(false);

        JPanel panel = new JPanel(new BorderLayout(0, 7));
        panel.setBackground(Constants.C_CARD);
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(accent, 2),
            new javax.swing.border.EmptyBorder(12, 16, 12, 16)));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JLabel ttl = new JLabel(title);
        ttl.setFont(new Font("Segoe UI", Font.BOLD, 13));
        ttl.setForeground(accent);
        JLabel close = new JLabel("  ✕");
        close.setFont(new Font("Segoe UI", Font.BOLD, 12));
        close.setForeground(Constants.C_SUBTEXT);
        close.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        close.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) { popup.dispose(); }
        });
        top.add(ttl, BorderLayout.CENTER);
        top.add(close, BorderLayout.EAST);

        JLabel msg = new JLabel("<html><body style='width:290px;color:#E2E8F0'>"
                + message.replace("\n", "<br>") + "</body></html>");
        msg.setFont(new Font("Segoe UI", Font.PLAIN, 11));

        panel.add(top, BorderLayout.NORTH);
        panel.add(msg, BorderLayout.CENTER);
        popup.setContentPane(panel);
        popup.pack();
        popup.setSize(Math.max(360, popup.getWidth()), Math.max(90, popup.getHeight()));

        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        popup.setLocation(screen.width  - popup.getWidth()  - 16,
                          screen.height - popup.getHeight() - 52);
        popup.setVisible(true);

        javax.swing.Timer dismiss = new javax.swing.Timer(6000, e -> popup.dispose());
        dismiss.setRepeats(false);
        dismiss.start();
    }

    /**
     * Toast with two action buttons, anchored bottom-right like the info
     * popups. Works while the main window is hidden in the tray. Auto-
     * dismisses after 30 s (counts as "no").
     */
    public void showActionPopup(String title, String message, Color accent,
                                String yesLabel, String noLabel,
                                Runnable onYes, Runnable onNo) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() ->
                showActionPopup(title, message, accent, yesLabel, noLabel, onYes, onNo));
            return;
        }
        JDialog popup = new JDialog((Frame) null, false);
        popup.setUndecorated(true);
        popup.setAlwaysOnTop(true);
        popup.setFocusableWindowState(false);

        JPanel panel = new JPanel(new BorderLayout(0, 9));
        panel.setBackground(Constants.C_CARD);
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(accent, 2),
            new javax.swing.border.EmptyBorder(12, 16, 12, 16)));

        JLabel ttl = new JLabel(title);
        ttl.setFont(new Font("Segoe UI", Font.BOLD, 13));
        ttl.setForeground(accent);

        JLabel msg = new JLabel("<html><body style='width:290px;color:#E2E8F0'>"
                + message.replace("\n", "<br>") + "</body></html>");
        msg.setFont(new Font("Segoe UI", Font.PLAIN, 11));

        javax.swing.Timer dismiss = new javax.swing.Timer(30_000, null);
        dismiss.setRepeats(false);

        JButton yesBtn = popupBtn(yesLabel, Constants.C_LOW);
        JButton noBtn  = popupBtn(noLabel,  Constants.C_SUBTEXT);
        yesBtn.addActionListener(e -> { dismiss.stop(); popup.dispose(); if (onYes != null) onYes.run(); });
        noBtn.addActionListener(e ->  { dismiss.stop(); popup.dispose(); if (onNo  != null) onNo.run();  });

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);
        btns.add(noBtn);
        btns.add(yesBtn);

        panel.add(ttl,  BorderLayout.NORTH);
        panel.add(msg,  BorderLayout.CENTER);
        panel.add(btns, BorderLayout.SOUTH);
        popup.setContentPane(panel);
        popup.pack();
        popup.setSize(Math.max(380, popup.getWidth()), Math.max(120, popup.getHeight()));

        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        popup.setLocation(screen.width  - popup.getWidth()  - 16,
                          screen.height - popup.getHeight() - 52);
        popup.setVisible(true);

        dismiss.addActionListener(e -> { popup.dispose(); if (onNo != null) onNo.run(); });
        dismiss.start();
    }

    private static JButton popupBtn(String text, Color accent) {
        JButton b = new JButton(text);
        b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setForeground(accent);
        b.setBackground(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 30));
        b.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(accent, 1),
            new javax.swing.border.EmptyBorder(5, 16, 5, 16)));
        b.setFocusPainted(false);
        b.setContentAreaFilled(true);
        b.setOpaque(true);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    public static BufferedImage createTrayImage(boolean threat) {
        int sz = 32;
        BufferedImage img = new BufferedImage(sz, sz, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Color fill   = threat ? new Color(200, 40, 40) : new Color(30, 170, 110);
        Color border = threat ? new Color(239, 68, 68)  : new Color(52, 211, 153);
        int[] xs = {16, 28, 28, 16, 4, 4};
        int[] ys = {2,  6,  18, 30, 18, 6};
        g.setColor(fill);   g.fillPolygon(xs, ys, 6);
        g.setColor(border); g.setStroke(new BasicStroke(1.5f)); g.drawPolygon(xs, ys, 6);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (threat) {
            g.drawLine(16, 10, 16, 20);
            g.fillOval(14, 24, 4, 4);
        } else {
            g.drawLine(10, 17, 14, 22);
            g.drawLine(14, 22, 23, 11);
        }
        g.dispose();
        return img;
    }
}
