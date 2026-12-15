package quizarena.client.gui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.IOException;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;

import quizarena.client.ServerConnection;
import quizarena.common.Message;
import quizarena.common.Protocol;
import quizarena.common.Validation;

/** First window: server address, login and account creation. */
public final class LoginFrame extends JFrame implements ServerConnection.Listener {

    private final JTextField hostField;
    private final JTextField portField;
    private final JTextField userField = new JTextField(14);
    private final JPasswordField passField = new JPasswordField(14);
    private final JButton loginButton = Theme.primaryButton("Log in");
    private final JButton registerButton = new JButton("Create account");
    private final JLabel status = new JLabel(" ");

    private ServerConnection connection;
    private SwingDispatcher dispatcher;
    private String pendingUser;

    public LoginFrame(String host, int port) {
        super("QuizArena - Login");
        hostField = new JTextField(host, 14);
        portField = new JTextField(String.valueOf(port), 6);
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.HEADER);
        header.setBorder(Theme.padding(18));
        JLabel title = new JLabel("QuizArena");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 26f));
        title.setForeground(Color.WHITE);
        JLabel subtitle = new JLabel("Multiplayer quiz & chat");
        subtitle.setForeground(Theme.HEADER_TEXT);
        header.add(title, BorderLayout.NORTH);
        header.add(subtitle, BorderLayout.SOUTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(Theme.padding(16));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.anchor = GridBagConstraints.WEST;
        addRow(form, c, 0, "Server", hostField);
        addRow(form, c, 1, "Port", portField);
        addRow(form, c, 2, "Username", userField);
        addRow(form, c, 3, "Password", passField);

        JPanel buttons = new JPanel();
        buttons.add(registerButton);
        buttons.add(loginButton);
        c.gridx = 0;
        c.gridy = 4;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.CENTER;
        form.add(buttons, c);
        c.gridy = 5;
        form.add(status, c);

        loginButton.addActionListener(e -> submit(Protocol.LOGIN));
        registerButton.addActionListener(e -> submit(Protocol.REGISTER));
        passField.addActionListener(e -> submit(Protocol.LOGIN));
        getRootPane().setDefaultButton(loginButton);

        add(header, BorderLayout.NORTH);
        add(form, BorderLayout.CENTER);
        setPreferredSize(new Dimension(380, 400));
        pack();
        setResizable(false);
        setLocationRelativeTo(null);
    }

    private static void addRow(JPanel p, GridBagConstraints c, int row, String label, java.awt.Component field) {
        c.gridx = 0;
        c.gridy = row;
        c.gridwidth = 1;
        p.add(new JLabel(label), c);
        c.gridx = 1;
        p.add(field, c);
    }

    /** Pre-fills the form, e.g. after a lost connection. */
    public void setInfo(String user, String message, boolean error) {
        userField.setText(user == null ? "" : user);
        showStatus(message, error);
    }

    private void showStatus(String text, boolean error) {
        status.setForeground(error ? Theme.ERROR : Theme.OK);
        status.setText("<html><div style='width:260px;text-align:center'>" + text + "</div></html>");
    }

    private void submit(String command) {
        String host = hostField.getText().trim();
        String user = userField.getText().trim();
        String pass = new String(passField.getPassword());
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            showStatus("The port must be a number", true);
            return;
        }
        if (!Validation.isValidUsername(user)) {
            showStatus("Username: 3-16 letters, digits or _", true);
            return;
        }
        if (!Validation.isValidPassword(pass)) {
            showStatus("Password: at least " + Validation.MIN_PASSWORD + " characters", true);
            return;
        }
        setBusy(true);
        showStatus("Connecting...", false);
        new SwingWorker<Void, Void>() {
            private String error;

            @Override
            protected Void doInBackground() {
                try {
                    if (connection == null || !connection.isConnected()) {
                        connection = new ServerConnection();
                        dispatcher = new SwingDispatcher(LoginFrame.this);
                        connection.setListener(dispatcher);
                        connection.connect(host, port, 4000);
                        connection.send(Protocol.HELLO, Protocol.VERSION);
                    }
                    pendingUser = user;
                    connection.send(command, user, pass);
                } catch (IOException e) {
                    error = e.getMessage();
                }
                return null;
            }

            @Override
            protected void done() {
                if (error != null) {
                    setBusy(false);
                    showStatus(error, true);
                }
            }
        }.execute();
    }

    private void setBusy(boolean busy) {
        loginButton.setEnabled(!busy);
        registerButton.setEnabled(!busy);
    }

    @Override
    public void onMessage(Message m) {
        switch (m.command()) {
            case Protocol.WELCOME:
                showStatus("Connected to " + m.arg(1), false);
                break;
            case Protocol.OK:
                if (Protocol.REGISTER.equals(m.arg(0))) {
                    setBusy(false);
                    showStatus("Account created. You can log in now.", false);
                } else if (Protocol.LOGIN.equals(m.arg(0))) {
                    MainFrame main = new MainFrame(connection, m.arg(1));
                    dispatcher.setTarget(main); // following messages go to the main window
                    main.setVisible(true);
                    dispose();
                }
                break;
            case Protocol.ERROR:
                setBusy(false);
                showStatus(m.arg(1), true);
                break;
            default:
                break;
        }
    }

    @Override
    public void onDisconnected(String reason) {
        setBusy(false);
        connection = null;
        showStatus(reason, true);
    }

    public String getPendingUser() {
        return pendingUser;
    }
}
