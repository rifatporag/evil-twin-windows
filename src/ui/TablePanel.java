package ui;

import core.Constants;
import core.DetectionEngine;
import models.Network;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.*;

public class TablePanel {
    private final JPanel           panel;
    private final JTable           networkTable;
    private final DefaultTableModel tableModel;
    private List<Network>          networks = new ArrayList<>();
    private final Runnable         onRowSelected;

    public TablePanel(Runnable onRowSelected) {
        this.onRowSelected = onRowSelected;

        String[] cols = {"SSID","Status","BSSID","Vendor","Security","Signal","Ch","Score","Risk"};
        tableModel = new DefaultTableModel(cols, 0) {
            public boolean isCellEditable(int r, int c) { return false; }
        };

        networkTable = new JTable(tableModel);
        networkTable.setBackground(Constants.C_PANEL);
        networkTable.setForeground(Constants.C_TEXT);
        networkTable.setFont(new Font("Consolas", Font.PLAIN, 13));
        networkTable.setRowHeight(34);
        networkTable.setShowGrid(false);
        networkTable.setIntercellSpacing(new Dimension(0, 1));
        networkTable.setSelectionBackground(new Color(55,65,105));
        networkTable.setSelectionForeground(Color.WHITE);
        networkTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        networkTable.setToolTipText("");

        networkTable.setDefaultRenderer(Object.class, new RowRenderer());
        networkTable.getColumnModel().getColumn(1).setCellRenderer(new BadgeRenderer());

        int[] widths = {200, 105, 150, 90, 120, 95, 42, 52, 75};
        for (int i = 0; i < widths.length; i++)
            networkTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);

        JTableHeader th = networkTable.getTableHeader();
        th.setBackground(Constants.C_CARD);
        th.setForeground(Constants.C_SUBTEXT);
        th.setFont(new Font("Segoe UI", Font.BOLD, 12));
        th.setBorder(BorderFactory.createMatteBorder(0,0,1,0, Constants.C_BORDER));
        th.setPreferredSize(new Dimension(0, 34));

        networkTable.getSelectionModel().addListSelectionListener(
            e -> { if (!e.getValueIsAdjusting() && onRowSelected != null) onRowSelected.run(); });

        JScrollPane scroll = new JScrollPane(networkTable);
        scroll.setBorder(BorderFactory.createMatteBorder(0,0,1,0,Constants.C_BORDER));
        scroll.getViewport().setBackground(Constants.C_PANEL);
        scroll.setBackground(Constants.C_PANEL);

        panel = new JPanel(new BorderLayout());
        panel.setBackground(Constants.C_BG);
        panel.add(sectionLabel("NEARBY NETWORKS"), BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
    }

    public JPanel  getPanel() { return panel; }
    public JTable  getTable() { return networkTable; }
    public List<Network> getNetworks() { return networks; }

    public void refresh(List<Network> nets) {
        this.networks = nets;
        tableModel.setRowCount(0);
        for (Network n : nets)
            tableModel.addRow(new Object[]{
                n.ssid, n.status, n.bssid, n.vendor, n.auth, n.signal, n.channel, n.riskScore, n.riskLevel
            });
    }

    public Network getSelectedNetwork() {
        int row = networkTable.getSelectedRow();
        return (row >= 0 && row < networks.size()) ? networks.get(row) : null;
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

    // ── Row tooltip ───────────────────────────────────────────────────────────
    class RowTooltipTable extends JTable {
        public String getToolTipText(java.awt.event.MouseEvent e) {
            int row = rowAtPoint(e.getPoint());
            if (row < 0 || row >= networks.size()) return null;
            Network n = networks.get(row);
            if (n.warnings.isEmpty()) return null;
            return "<html>" + String.join("<br>▸ ", n.warnings) + "</html>";
        }
    }

    // ── Row renderer  (all columns except Status) ─────────────────────────────
    class RowRenderer extends DefaultTableCellRenderer {
        public Component getTableCellRendererComponent(
                JTable t, Object val, boolean sel, boolean foc, int row, int col) {
            JLabel c = (JLabel) super.getTableCellRendererComponent(t, val, sel, foc, row, col);
            c.setBorder(new EmptyBorder(0, 10, 0, 10));
            if (row >= networks.size()) return c;
            Network n = networks.get(row);

            if (col == 5) c.setText(sigBar(DetectionEngine.parseSignal(n.signal)) + "  " + n.signal);
            if (col == 8) c.setFont(new Font("Segoe UI", Font.BOLD, 12));

            if (!sel) {
                switch (n.riskLevel) {
                    case "HIGH":
                        c.setBackground(Constants.C_HIGH_BG);
                        c.setForeground(col == 8 ? Constants.C_HIGH : Constants.C_TEXT); break;
                    case "MEDIUM":
                        c.setBackground(Constants.C_MED_BG);
                        c.setForeground(col == 8 ? Constants.C_MED  : Constants.C_TEXT); break;
                    default:
                        c.setBackground(row % 2 == 0 ? Constants.C_PANEL : Constants.C_BG);
                        c.setForeground(col == 8 ? Constants.C_LOW  : Constants.C_TEXT);
                }
                c.setOpaque(true);
            }
            // Tooltip with warnings
            if (!n.warnings.isEmpty())
                c.setToolTipText("<html>▸ " + String.join("<br>▸ ", n.warnings) + "</html>");
            else
                c.setToolTipText(null);
            return c;
        }
    }

    // ── Badge renderer  (Status column) ──────────────────────────────────────
    class BadgeRenderer extends DefaultTableCellRenderer {
        private String badge = "";
        private Color  pillFg, pillBg, rowBg;

        public Component getTableCellRendererComponent(
                JTable t, Object val, boolean sel, boolean foc, int row, int col) {
            super.getTableCellRendererComponent(t, val, sel, foc, row, col);
            badge = val != null ? val.toString() : "";

            if (row < networks.size()) {
                Network n = networks.get(row);
                rowBg = sel ? new Color(55,65,105)
                        : "HIGH".equals(n.riskLevel)   ? Constants.C_HIGH_BG
                        : "MEDIUM".equals(n.riskLevel) ? Constants.C_MED_BG
                        : row % 2 == 0 ? Constants.C_PANEL : Constants.C_BG;
            } else { rowBg = Constants.C_PANEL; }

            switch (badge) {
                case "Real One":
                    pillFg = Constants.C_LOW;     pillBg = new Color(52,211,153,40);  break;
                case "Evil Twin":
                    pillFg = Constants.C_HIGH;    pillBg = new Color(239,68,68,40);   break;
                case "Roaming":
                    pillFg = Constants.C_TEAL;    pillBg = new Color(20,184,166,35);  break;
                case "Unverified":
                    pillFg = Constants.C_SUBTEXT; pillBg = new Color(100,116,139,20); break;
                default:
                    pillFg = Constants.C_SUBTEXT; pillBg = null;
            }
            setText("");
            setBackground(rowBg);
            setOpaque(true);
            return this;
        }

        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (badge == null || badge.isEmpty()) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Font f = new Font("Segoe UI", Font.BOLD, 11);
            g2.setFont(f);
            FontMetrics fm = g2.getFontMetrics();
            int tw = fm.stringWidth(badge);
            int pw = tw + 20, ph = 22;
            int px = (getWidth() - pw) / 2;
            int py = (getHeight() - ph) / 2;
            if (pillBg != null) { g2.setColor(pillBg); g2.fillRoundRect(px, py, pw, ph, ph, ph); }
            g2.setColor(pillFg);
            g2.setStroke(new BasicStroke(1.3f));
            g2.drawRoundRect(px, py, pw-1, ph-1, ph, ph);
            int tx = px + (pw - tw) / 2;
            int ty = py + (ph + fm.getAscent() - fm.getDescent()) / 2 - 1;
            g2.drawString(badge, tx, ty);
            g2.dispose();
        }
    }

    static String sigBar(int pct) {
        if (pct >= 80) return "████";
        if (pct >= 60) return "███░";
        if (pct >= 40) return "██░░";
        if (pct >= 20) return "█░░░";
        return "░░░░";
    }
}
