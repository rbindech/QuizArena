package quizarena.server;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

import quizarena.server.db.Database;

/** Small administration window: live log, online users and a stop button. */
public final class ServerMonitorFrame extends JFrame implements ServerEventListener {

    private final QuizServer server;
    private final Database db;
    private final JTextArea logArea = new JTextArea();
    private final DefaultListModel<String> usersModel = new DefaultListModel<>();
    private final JLabel status = new JLabel("Starting...");

    public ServerMonitorFrame(QuizServer server, Database db) {
        super("QuizArena Server Monitor");
        this.server = server;
        this.db = db;
        server.addListener(this);
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                shutdown();
            }
        });

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(new Color(0x1F2A44));
        header.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        JLabel title = new JLabel("QuizArena Server");
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        status.setForeground(new Color(0xB8C4E0));
        header.add(title, BorderLayout.WEST);
        header.add(status, BorderLayout.EAST);

        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JList<String> users = new JList<>(usersModel);
        JScrollPane usersScroll = new JScrollPane(users);
        usersScroll.setBorder(BorderFactory.createTitledBorder("Online users"));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder("Server log"));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, usersScroll, logScroll);
        split.setDividerLocation(170);

        JButton stop = new JButton("Stop server");
        stop.addActionListener(e -> shutdown());
        JPanel south = new JPanel(new BorderLayout());
        south.setBorder(BorderFactory.createEmptyBorder(6, 8, 8, 8));
        south.add(stop, BorderLayout.EAST);

        add(header, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(760, 460));
        pack();
        setLocationRelativeTo(null);
    }

    private void shutdown() {
        server.stop();
        db.close();
        dispose();
        System.exit(0);
    }

    @Override
    public void onLog(String line) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(line + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    @Override
    public void onClientsChanged(List<String> onlineUsers, int openConnections) {
        SwingUtilities.invokeLater(() -> {
            usersModel.clear();
            for (String u : onlineUsers) {
                usersModel.addElement(u);
            }
            status.setText("Port " + server.getPort() + "  |  " + openConnections + " connection(s)  |  "
                    + onlineUsers.size() + " logged in");
        });
    }
}
