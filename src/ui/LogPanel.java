package ui;

import core.Constants;

import java.awt.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.*;

public class LogPanel {
    private final JPanel         panel;
    private final JTextPane      logPane;
    private final StyledDocument logDoc;

    public LogPanel() {
        logPane = new JTextPane();
        logPane.setEditable(false);
        logPane.setBackground(Constants.C_BG);
        logPane.setFont(new Font("Consolas", Font.PLAIN, 12));
        logDoc = logPane.getStyledDocument();

        JScrollPane scroll = new JScrollPane(logPane);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Constants.C_BG);

        JButton clearBtn = new JButton("Clear");
        clearBtn.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        clearBtn.setForeground(Constants.C_SUBTEXT);
        clearBtn.setBackground(Constants.C_CARD);
        clearBtn.setBorder(new EmptyBorder(3, 10, 3, 10));
        clearBtn.setFocusPainted(false);
        clearBtn.setContentAreaFilled(true);
        clearBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        clearBtn.addActionListener(e -> clear());

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Constants.C_BG);
        header.add(sectionLabel("SECURITY LOG"), BorderLayout.WEST);
        header.add(clearBtn, BorderLayout.EAST);

        panel = new JPanel(new BorderLayout());
        panel.setBackground(Constants.C_BG);
        panel.add(header, BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
    }

    public JPanel getPanel() { return panel; }

    public void log(String msg, Color color) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> log(msg, color));
            return;
        }
        try {
            Style ts = logPane.addStyle("t", null);
            StyleConstants.setForeground(ts, Constants.C_SUBTEXT);
            StyleConstants.setFontFamily(ts, "Consolas");
            StyleConstants.setFontSize(ts, 12);
            Style ms = logPane.addStyle("m", null);
            StyleConstants.setForeground(ms, color);
            StyleConstants.setFontFamily(ms, "Consolas");
            StyleConstants.setFontSize(ms, 12);
            String ts2 = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
            logDoc.insertString(logDoc.getLength(), "[" + ts2 + "] ", ts);
            logDoc.insertString(logDoc.getLength(), msg + "\n", ms);
            // Cap log size so days of background monitoring can't exhaust memory
            if (logDoc.getLength() > 400_000)
                logDoc.remove(0, logDoc.getLength() - 300_000);
            logPane.setCaretPosition(logDoc.getLength());
        } catch (Exception e) {
            System.err.println("[LOG-ERR] " + msg + " — " + e.getMessage());
        }
    }

    public void clear() {
        if (!SwingUtilities.isEventDispatchThread()) { SwingUtilities.invokeLater(this::clear); return; }
        try { logDoc.remove(0, logDoc.getLength()); } catch (Exception ignored) {}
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
