package quizarena.client.gui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;
import javax.swing.Timer;

/** The quiz area of a game room: players, start button, question, answers, timer and scores. */
public final class GamePanel extends JPanel {

    private final String me;
    private final JLabel roomTitle = new JLabel("Room");
    private final JLabel hostLabel = new JLabel(" ");
    private final JButton startButton = Theme.primaryButton("Start game");
    private final JLabel questionNumber = new JLabel(" ");
    private final JLabel questionText = new JLabel("Waiting for the host to start the game...", SwingConstants.CENTER);
    private final JButton[] answers = new JButton[4];
    private final JProgressBar timerBar = new JProgressBar();
    private final JLabel feedback = new JLabel(" ", SwingConstants.CENTER);
    private final DefaultListModel<String> scoreModel = new DefaultListModel<>();
    private final Timer countdown;

    private int currentIndex = -1;
    private boolean showingResults;
    private boolean answersOpen;
    private final java.util.Set<String> rankedPlayers = new java.util.HashSet<>();
    private String myChoice;
    private long deadline;
    private int seconds;

    public GamePanel(String me, Runnable onStart, Consumer<String> onAnswer) {
        super(new BorderLayout(8, 8));
        this.me = me;
        setBorder(Theme.padding(12));
        setBackground(Theme.BACKGROUND);

        // --- top: room info and start button
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        roomTitle.setFont(roomTitle.getFont().deriveFont(Font.BOLD, 20f));
        JPanel titles = new JPanel(new GridLayout(2, 1));
        titles.setOpaque(false);
        titles.add(roomTitle);
        titles.add(hostLabel);
        top.add(titles, BorderLayout.WEST);
        startButton.addActionListener(e -> onStart.run());
        JPanel startWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        startWrap.setOpaque(false);
        startWrap.add(startButton);
        top.add(startWrap, BorderLayout.EAST);

        // --- center: question card
        JPanel card = new JPanel(new BorderLayout(8, 8));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xD5DAE5)), Theme.padding(14)));
        questionNumber.setForeground(Color.GRAY);
        questionText.setFont(questionText.getFont().deriveFont(Font.BOLD, 17f));
        questionText.setPreferredSize(new Dimension(300, 90));
        JPanel qTop = new JPanel(new BorderLayout());
        qTop.setOpaque(false);
        qTop.add(questionNumber, BorderLayout.NORTH);
        qTop.add(questionText, BorderLayout.CENTER);
        timerBar.setStringPainted(true);
        timerBar.setString(" ");
        qTop.add(timerBar, BorderLayout.SOUTH);

        JPanel grid = new JPanel(new GridLayout(2, 2, 10, 10));
        grid.setOpaque(false);
        String[] letters = {"A", "B", "C", "D"};
        for (int i = 0; i < 4; i++) {
            final String letter = letters[i];
            JButton b = new JButton(letter);
            b.setFont(b.getFont().deriveFont(Font.BOLD, 14f));
            b.setForeground(Color.WHITE);
            b.setBackground(Theme.ANSWER[i]);
            b.setFocusPainted(false);
            b.setPreferredSize(new Dimension(150, 60));
            b.addActionListener(e -> {
                if (answersOpen && myChoice == null && currentIndex >= 0) {
                    myChoice = letter;
                    setAnswersEnabled(false);
                    b.setBackground(Theme.ANSWER[letter.charAt(0) - 'A']); // keep my choice highlighted
                    b.setForeground(Color.WHITE);
                    feedback.setForeground(Color.DARK_GRAY);
                    feedback.setText("You answered " + letter + " - waiting for the others...");
                    onAnswer.accept(letter);
                }
            });
            answers[i] = b;
            grid.add(b);
        }
        feedback.setFont(feedback.getFont().deriveFont(Font.BOLD, 14f));
        card.add(qTop, BorderLayout.NORTH);
        card.add(grid, BorderLayout.CENTER);
        card.add(feedback, BorderLayout.SOUTH);

        // --- right: scoreboard
        JList<String> scores = new JList<>(scoreModel);
        scores.setCellRenderer(new ScoreRenderer());
        JScrollPane scoreScroll = new JScrollPane(scores);
        scoreScroll.setBorder(BorderFactory.createTitledBorder("Players / scores"));
        scoreScroll.setPreferredSize(new Dimension(190, 200));
        scoreScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);

        add(top, BorderLayout.NORTH);
        add(card, BorderLayout.CENTER);
        add(scoreScroll, BorderLayout.EAST);

        countdown = new Timer(100, e -> tick());
        setAnswersEnabled(false);
    }

    /** ROOM_STATE received. */
    public void setRoomState(String name, String host, boolean playing, List<String> players) {
        roomTitle.setText(name);
        hostLabel.setText("Host: " + (host.isEmpty() ? "-" : host) + (host.equals(me) ? " (you)" : ""));
        startButton.setEnabled(host.equals(me) && !playing);
        startButton.setVisible(!playing);
        // keep the final ranking on screen after GAME_OVER as long as the same players are in the room
        boolean samePlayers = rankedPlayers.equals(new java.util.HashSet<>(players));
        if (!playing && !(showingResults && samePlayers)) {
            showingResults = false;
            scoreModel.clear();
            for (String p : players) {
                scoreModel.addElement(p + (p.equals(host) ? "  (host)" : ""));
            }
        }
    }

    public void resetForNewRoom() {
        countdown.stop();
        showingResults = false;
        rankedPlayers.clear();
        currentIndex = -1;
        myChoice = null;
        questionNumber.setText(" ");
        questionText.setText("<html><center>Waiting for the host to start the game...</center></html>");
        for (int i = 0; i < 4; i++) {
            answers[i].setText(String.valueOf((char) ('A' + i)));
            answers[i].setBackground(Theme.ANSWER[i]);
        }
        setAnswersEnabled(false);
        timerBar.setValue(0);
        timerBar.setString(" ");
        feedback.setText(" ");
    }

    public void gameStarting(int total, int secs) {
        resetForNewRoom();
        questionText.setText("<html><center>Get ready! " + total + " questions, " + secs + " s each</center></html>");
    }

    public void showQuestion(int index, int total, String text, String[] options, int secs) {
        currentIndex = index;
        myChoice = null;
        seconds = secs;
        questionNumber.setText("Question " + (index + 1) + " / " + total);
        questionText.setText("<html><center>" + escape(text) + "</center></html>");
        for (int i = 0; i < 4; i++) {
            answers[i].setText("<html><center>" + (char) ('A' + i) + ".  " + escape(options[i]) + "</center></html>");
            answers[i].setBackground(Theme.ANSWER[i]);
        }
        setAnswersEnabled(true);
        feedback.setText(" ");
        deadline = System.currentTimeMillis() + secs * 1000L;
        timerBar.setMaximum(secs * 1000);
        countdown.restart();
        tick();
    }

    private void tick() {
        long left = Math.max(0, deadline - System.currentTimeMillis());
        timerBar.setValue((int) left);
        timerBar.setString(String.format("%.1f s", left / 1000.0));
        if (left == 0) {
            countdown.stop();
            setAnswersEnabled(false);
        }
    }

    public void roundEnded(String correct, List<String[]> ranking) {
        countdown.stop();
        setAnswersEnabled(false);
        int ci = correct.isEmpty() ? -1 : correct.charAt(0) - 'A';
        for (int i = 0; i < 4; i++) {
            boolean mine = myChoice != null && myChoice.charAt(0) - 'A' == i;
            if (i == ci || mine) {
                answers[i].setBackground(i == ci ? Theme.OK : Theme.ERROR);
                answers[i].setForeground(Color.WHITE);
            }
        }
        if (myChoice == null) {
            feedback.setForeground(Theme.ERROR);
            feedback.setText("Time is up! The answer was " + correct + ".");
        } else if (myChoice.equals(correct)) {
            feedback.setForeground(Theme.OK);
            feedback.setText("Correct!");
        } else {
            feedback.setForeground(Theme.ERROR);
            feedback.setText("Wrong - the answer was " + correct + ".");
        }
        showScores(ranking);
    }

    public void gameOver(String winner, List<String[]> ranking) {
        countdown.stop();
        currentIndex = -1;
        setAnswersEnabled(false);
        questionNumber.setText("Game over");
        questionText.setText("<html><center>" + (winner.equals(me) ? "You win!" : "Winner: " + escape(winner))
                + "</center></html>");
        feedback.setForeground(Theme.ACCENT);
        feedback.setText("The host can start a new game.");
        timerBar.setValue(0);
        timerBar.setString(" ");
        for (int i = 0; i < 4; i++) {
            answers[i].setText(String.valueOf((char) ('A' + i)));
        }
        setAnswersEnabled(false);
        showScores(ranking);
        showingResults = true;
        rankedPlayers.clear();
        for (String[] r : ranking) {
            rankedPlayers.add(r[0]);
        }
    }

    private void showScores(List<String[]> ranking) {
        scoreModel.clear();
        int rank = 1;
        for (String[] r : ranking) {
            scoreModel.addElement((rank++) + ". " + r[0] + "\t" + r[1]);
        }
    }

    /**
     * Buttons stay technically enabled (a disabled Nimbus button ignores its colour, so the
     * green "correct answer" highlight would not show); clicks are ignored when closed.
     */
    private void setAnswersEnabled(boolean enabled) {
        answersOpen = enabled;
        for (int i = 0; i < 4; i++) {
            answers[i].setBackground(enabled ? Theme.ANSWER[i] : CLOSED);
            answers[i].setForeground(enabled ? Color.WHITE : new Color(0x5B6273));
        }
    }

    private static final Color CLOSED = new Color(0xC9CED8);

    /** "1. rida\t149" -> name on the left, score on the right. */
    private static final class ScoreRenderer extends javax.swing.DefaultListCellRenderer {
        private final JPanel panel = new JPanel(new BorderLayout());
        private final JLabel name = new JLabel();
        private final JLabel score = new JLabel();

        ScoreRenderer() {
            panel.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
            panel.add(name, BorderLayout.CENTER);
            panel.add(score, BorderLayout.EAST);
            score.setFont(score.getFont().deriveFont(Font.BOLD));
        }

        @Override
        public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                                                               int index, boolean selected, boolean focus) {
            String v = String.valueOf(value);
            int tab = v.indexOf('\t');
            name.setText(tab < 0 ? v : v.substring(0, tab));
            score.setText(tab < 0 ? "" : v.substring(tab + 1));
            panel.setBackground(index % 2 == 0 ? Color.WHITE : new Color(0xF2F4F8));
            return panel;
        }
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public int getCurrentIndex() {
        return currentIndex;
    }
}
