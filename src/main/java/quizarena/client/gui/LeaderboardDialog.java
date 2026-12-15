package quizarena.client.gui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Frame;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

/** Top-10 players by total score (data comes from the server database). */
public final class LeaderboardDialog extends JDialog {

    public LeaderboardDialog(Frame owner, List<String> rows) {
        super(owner, "Leaderboard - Top 10", true);
        DefaultTableModel model = new DefaultTableModel(new Object[]{"#", "Player", "Total", "Games", "Best"}, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        int rank = 1;
        for (String row : rows) {
            String[] p = row.split(":");
            if (p.length == 4) {
                model.addRow(new Object[]{rank++, p[0], p[1], p[2], p[3]});
            }
        }
        JTable table = new JTable(model);
        table.setRowHeight(24);
        table.getColumnModel().getColumn(0).setMaxWidth(40);
        JButton close = new JButton("Close");
        close.addActionListener(e -> dispose());
        JPanel south = new JPanel();
        south.add(close);
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(420, 340));
        pack();
        setLocationRelativeTo(owner);
    }
}
