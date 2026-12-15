package quizarena.client.gui;

import java.awt.Color;
import java.awt.Font;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.UIManager;

/** Colours and helpers shared by all client windows. */
public final class Theme {

    public static final Color HEADER = new Color(0x1F2A44);
    public static final Color HEADER_TEXT = new Color(0xB8C4E0);
    public static final Color ACCENT = new Color(0x3D7EFF);
    public static final Color BACKGROUND = new Color(0xF4F6FB);
    public static final Color OK = new Color(0x1E9E5A);
    public static final Color ERROR = new Color(0xD64545);
    public static final Color[] ANSWER = {
        new Color(0xE2504C), new Color(0x2F7BEA), new Color(0xE8A317), new Color(0x2DA562)
    };

    private Theme() {
    }

    public static void install() {
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    break;
                }
            }
        } catch (Exception ignored) {
            // keep the default look and feel
        }
    }

    public static JButton primaryButton(String text) {
        JButton b = new JButton(text);
        b.setBackground(ACCENT);
        b.setForeground(Color.WHITE);
        b.setFont(b.getFont().deriveFont(Font.BOLD));
        b.setFocusPainted(false);
        return b;
    }

    public static javax.swing.border.Border padding(int px) {
        return BorderFactory.createEmptyBorder(px, px, px, px);
    }
}
