package quizarena.client.gui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

import quizarena.common.Validation;

/** Chat of the current room: styled message list plus an input line. */
public final class ChatPanel extends JPanel {

    private static final Color[] NAME_COLORS = {
        new Color(0x2F6FD6), new Color(0xB4442B), new Color(0x2C8C5A), new Color(0x8A4FC7),
        new Color(0xB8860B), new Color(0x1F8A9A)
    };

    private final JTextPane area = new JTextPane();
    private final JTextField input = new JTextField();
    private final JLabel title = new JLabel("Chat");
    private final String me;

    public ChatPanel(String me, Consumer<String> onSend) {
        super(new BorderLayout(4, 4));
        this.me = me;
        setBorder(Theme.padding(8));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 14f));
        area.setEditable(false);
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(new Color(0xD5DAE5)));

        JButton send = Theme.primaryButton("Send");
        Runnable doSend = () -> {
            String text = input.getText().trim();
            if (Validation.isValidChat(text)) {
                onSend.accept(text);
                input.setText("");
            }
        };
        send.addActionListener(e -> doSend.run());
        input.addActionListener(e -> doSend.run());
        JPanel bottom = new JPanel(new BorderLayout(4, 0));
        bottom.add(input, BorderLayout.CENTER);
        bottom.add(send, BorderLayout.EAST);

        add(title, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(300, 400));
        setMinimumSize(new Dimension(280, 200));
    }

    public void setRoom(String roomName) {
        title.setText("Chat - " + roomName);
        area.setText("");
    }

    public void appendMessage(String user, String text, String time) {
        SimpleAttributeSet timeStyle = new SimpleAttributeSet();
        StyleConstants.setForeground(timeStyle, Color.GRAY);
        StyleConstants.setFontSize(timeStyle, 11);
        SimpleAttributeSet nameStyle = new SimpleAttributeSet();
        StyleConstants.setBold(nameStyle, true);
        StyleConstants.setForeground(nameStyle, user.equals(me) ? Color.BLACK
                : NAME_COLORS[Math.abs(user.hashCode()) % NAME_COLORS.length]);
        append(time + "  ", timeStyle);
        append(user + ": ", nameStyle);
        append(text + "\n", new SimpleAttributeSet());
    }

    public void appendSystem(String text, boolean error) {
        SimpleAttributeSet s = new SimpleAttributeSet();
        StyleConstants.setItalic(s, true);
        StyleConstants.setForeground(s, error ? Theme.ERROR : new Color(0x6B7385));
        append("* " + text + "\n", s);
    }

    private void append(String text, SimpleAttributeSet style) {
        StyledDocument doc = area.getStyledDocument();
        try {
            doc.insertString(doc.getLength(), text, style);
        } catch (BadLocationException ignored) {
            // cannot happen when appending at the end
        }
        area.setCaretPosition(doc.getLength());
    }

    public void setInputEnabled(boolean enabled) {
        input.setEnabled(enabled);
    }
}
