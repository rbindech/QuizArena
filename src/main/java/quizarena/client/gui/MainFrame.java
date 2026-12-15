package quizarena.client.gui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.SwingConstants;
import javax.swing.WindowConstants;

import quizarena.client.ServerConnection;
import quizarena.common.Message;
import quizarena.common.Protocol;
import quizarena.common.Validation;

/** Main window after login: rooms + online users | lobby or game | chat. */
public final class MainFrame extends JFrame implements ServerConnection.Listener {

    /** One entry of the room list, parsed from "id:name:count:max:state". */
    static final class RoomItem {
        final int id;
        final String name;
        final int count;
        final int max;
        final String state;

        RoomItem(String summary) {
            String[] p = summary.split(":");
            id = Integer.parseInt(p[0]);
            name = p[1];
            count = Integer.parseInt(p[2]);
            max = Integer.parseInt(p[3]);
            state = p[4];
        }

        @Override
        public String toString() {
            if (id == 0) {
                return name + "  (" + count + ")";
            }
            return "#" + id + "  " + name + "   " + count + "/" + max + ("PLAYING".equals(state) ? "  - playing" : "");
        }
    }

    private final ServerConnection connection;
    private final String me;
    private final DefaultListModel<RoomItem> roomsModel = new DefaultListModel<>();
    private final JList<RoomItem> roomList = new JList<>(roomsModel);
    private final DefaultListModel<String> usersModel = new DefaultListModel<>();
    private final CardLayout cards = new CardLayout();
    private final JPanel center = new JPanel(cards);
    private final ChatPanel chat;
    private final GamePanel game;
    private final JLabel statusBar = new JLabel(" ");
    private final JLabel connectionLabel = new JLabel();
    private final JButton leaveButton = new JButton("Leave");
    private int currentRoomId = -1;
    private boolean disconnected;

    public MainFrame(ServerConnection connection, String username) {
        super("QuizArena - " + username);
        this.connection = connection;
        this.me = username;
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                connection.close();
                dispose();
                System.exit(0);
            }
        });

        chat = new ChatPanel(me, text -> send(Protocol.CHAT, text));
        game = new GamePanel(me, () -> send(Protocol.START_GAME),
                this::sendAnswer);

        add(buildHeader(), BorderLayout.NORTH);
        JSplitPane right = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildCenter(), chat);
        right.setResizeWeight(1.0);
        right.setDividerLocation(1180 - 265 - 310);
        JSplitPane main = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildSidebar(), right);
        main.setDividerLocation(265);
        add(main, BorderLayout.CENTER);
        statusBar.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        add(statusBar, BorderLayout.SOUTH);

        setPreferredSize(new Dimension(1180, 680));
        pack();
        setLocationRelativeTo(null);
        send(Protocol.LIST_ROOMS);
    }

    // ------------------------------------------------------------------ layout
    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.HEADER);
        header.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        JLabel title = new JLabel("QuizArena");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        title.setForeground(Color.WHITE);
        header.add(title, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        setConnected(true);
        JButton leaderboard = new JButton("Leaderboard");
        leaderboard.addActionListener(e -> send(Protocol.LEADERBOARD));
        JButton logout = new JButton("Log out");
        logout.addActionListener(e -> {
            connection.close();
            backToLogin(null, false);
        });
        right.add(connectionLabel);
        right.add(leaderboard);
        right.add(logout);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private JPanel buildSidebar() {
        JPanel side = new JPanel(new GridLayout(2, 1, 0, 8));
        side.setBorder(Theme.padding(8));

        roomList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focus) {
                JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focus);
                RoomItem r = (RoomItem) value;
                l.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
                if (r.id == currentRoomId) {
                    l.setFont(l.getFont().deriveFont(Font.BOLD));
                }
                return l;
            }
        });
        roomList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    joinSelected();
                }
            }
        });
        JButton create = Theme.primaryButton("New");
        create.addActionListener(e -> createRoom());
        JButton join = new JButton("Join");
        join.addActionListener(e -> joinSelected());
        leaveButton.addActionListener(e -> send(Protocol.LEAVE_ROOM));
        JPanel roomButtons = new JPanel(new GridLayout(1, 3, 4, 0));
        roomButtons.add(create);
        roomButtons.add(join);
        roomButtons.add(leaveButton);
        JPanel rooms = new JPanel(new BorderLayout(0, 4));
        rooms.setBorder(BorderFactory.createTitledBorder("Rooms (double-click to join)"));
        rooms.add(new JScrollPane(roomList), BorderLayout.CENTER);
        rooms.add(roomButtons, BorderLayout.SOUTH);

        JList<String> users = new JList<>(usersModel);
        JScrollPane usersScroll = new JScrollPane(users);
        usersScroll.setBorder(BorderFactory.createTitledBorder("Online players"));

        side.add(rooms);
        side.add(usersScroll);
        return side;
    }

    private JPanel buildCenter() {
        JPanel lobby = new JPanel(new BorderLayout());
        lobby.setBackground(Theme.BACKGROUND);
        JLabel text = new JLabel("<html><div style='text-align:center;width:380px'>"
                + "<h2>Welcome, " + me + "!</h2>"
                + "<p>You are in the <b>Lobby</b>. Chat with everybody on the right.</p><br>"
                + "<p>Click <b>New</b> to host a quiz in your own room, or double-click an existing room to join it.</p><br>"
                + "<p>Each game has 5 questions. Answer fast: a correct answer gives 100 points "
                + "plus up to 50 bonus points for speed.</p></div></html>", SwingConstants.CENTER);
        lobby.add(text, BorderLayout.CENTER);
        center.add(lobby, "lobby");
        center.add(game, "game");
        center.setPreferredSize(new Dimension(600, 500));
        center.setMinimumSize(new Dimension(420, 300));
        return center;
    }

    // ------------------------------------------------------------------ actions
    private void send(String cmd, Object... args) {
        if (!connection.send(cmd, args)) {
            setStatus("Not connected to the server", true);
        }
    }

    private void sendAnswer(String letter) {
        send(Protocol.ANSWER, game.getCurrentIndex(), letter);
    }

    private void createRoom() {
        String name = JOptionPane.showInputDialog(this, "Room name (1-20 characters):", me + "'s room");
        if (name == null) {
            return;
        }
        if (!Validation.isValidRoomName(name.trim())) {
            setStatus("Invalid room name: use letters, digits, space, _ or -", true);
            return;
        }
        send(Protocol.CREATE_ROOM, name.trim());
    }

    private void joinSelected() {
        RoomItem r = roomList.getSelectedValue();
        if (r == null) {
            setStatus("Select a room first", true);
            return;
        }
        send(Protocol.JOIN_ROOM, r.id);
    }

    private void setStatus(String text, boolean error) {
        statusBar.setForeground(error ? Theme.ERROR : Color.DARK_GRAY);
        statusBar.setText(text);
    }

    private void setConnected(boolean ok) {
        connectionLabel.setForeground(ok ? new Color(0x7EE2A8) : new Color(0xFF8A8A));
        connectionLabel.setText(ok ? "● " + me + " @ " + connection.getHost() + ":" + connection.getPort()
                : "● disconnected");
    }

    // ------------------------------------------------------------------ messages (EDT)
    @Override
    public void onMessage(Message m) {
        switch (m.command()) {
            case Protocol.CHAT_MSG:
                chat.appendMessage(m.arg(1), m.arg(2), m.arg(3));
                break;
            case Protocol.SYSTEM:
                chat.appendSystem(m.arg(0), false);
                break;
            case Protocol.ROOMS:
                updateRooms(m.args());
                break;
            case Protocol.USERS:
                usersModel.clear();
                for (String u : m.args()) {
                    usersModel.addElement(u.equals(me) ? u + " (you)" : u);
                }
                break;
            case Protocol.ROOM_STATE:
                onRoomState(m);
                break;
            case Protocol.GAME_START:
                game.gameStarting(m.argInt(0, 0), m.argInt(1, 0));
                chat.appendSystem("The game starts!", false);
                break;
            case Protocol.QUESTION:
                game.showQuestion(m.argInt(0, 0), m.argInt(1, 0), m.arg(2),
                        new String[]{m.arg(3), m.arg(4), m.arg(5), m.arg(6)}, m.argInt(7, 15));
                break;
            case Protocol.ROUND_END:
                game.roundEnded(m.arg(1), parseScores(m.arg(2)));
                break;
            case Protocol.GAME_OVER:
                game.gameOver(m.arg(0), parseScores(m.arg(1)));
                chat.appendSystem("Game over - winner: " + m.arg(0), false);
                break;
            case Protocol.LEADERBOARD_DATA:
                new LeaderboardDialog(this, m.args()).setVisible(true);
                break;
            case Protocol.ERROR:
                setStatus(m.arg(1), true);
                chat.appendSystem(m.arg(1), true);
                break;
            case Protocol.SERVER_SHUTDOWN:
                setStatus(m.arg(0), true);
                break;
            default:
                break; // OK, ANSWER_ACK, PONG...: nothing to display
        }
    }

    private void onRoomState(Message m) {
        int id = m.argInt(0, -1);
        String name = m.arg(1);
        boolean playing = "PLAYING".equals(m.arg(3));
        List<String> players = m.arg(4).isEmpty() ? new ArrayList<>() : Arrays.asList(m.arg(4).split(","));
        if (id != currentRoomId) {
            currentRoomId = id;
            chat.setRoom(name);
            game.resetForNewRoom();
            cards.show(center, id == 0 ? "lobby" : "game");
            leaveButton.setEnabled(id != 0);
            setStatus("You are in " + name, false);
            roomList.repaint();
        }
        if (id != 0) {
            game.setRoomState(name, m.arg(2), playing, players);
        }
    }

    private void updateRooms(List<String> summaries) {
        RoomItem selected = roomList.getSelectedValue();
        roomsModel.clear();
        for (String s : summaries) {
            try {
                RoomItem r = new RoomItem(s);
                roomsModel.addElement(r);
                if (selected != null && selected.id == r.id) {
                    roomList.setSelectedIndex(roomsModel.size() - 1);
                }
            } catch (RuntimeException ignored) {
                // malformed entry: skip it
            }
        }
    }

    private static List<String[]> parseScores(String s) {
        List<String[]> out = new ArrayList<>();
        if (s.isEmpty()) {
            return out;
        }
        for (String part : s.split(",")) {
            int i = part.lastIndexOf(':');
            if (i > 0) {
                out.add(new String[]{part.substring(0, i), part.substring(i + 1)});
            }
        }
        return out;
    }

    @Override
    public void onDisconnected(String reason) {
        if (disconnected) {
            return;
        }
        disconnected = true;
        setConnected(false);
        setStatus("Disconnected: " + reason, true);
        chat.appendSystem("Disconnected: " + reason, true);
        chat.setInputEnabled(false);
        JOptionPane.showMessageDialog(this,
                "Lost connection to the server:\n" + reason + "\n\nYou will be taken back to the login screen.",
                "Connection lost", JOptionPane.ERROR_MESSAGE);
        backToLogin("Connection lost: " + reason, true);
    }

    private void backToLogin(String message, boolean error) {
        disconnected = true;
        LoginFrame login = new LoginFrame(connection.getHost(), connection.getPort());
        login.setInfo(me, message == null ? "Logged out." : message, error);
        login.setVisible(true);
        dispose();
    }
}
