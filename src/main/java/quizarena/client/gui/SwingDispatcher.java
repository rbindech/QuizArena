package quizarena.client.gui;

import javax.swing.SwingUtilities;

import quizarena.client.ServerConnection;
import quizarena.common.Message;

/**
 * Moves network events onto the Swing Event Dispatch Thread, in order.
 * The target can be switched (login window -> main window) without losing
 * messages, because the switch itself happens on the EDT between two events.
 */
public final class SwingDispatcher implements ServerConnection.Listener {

    private volatile ServerConnection.Listener target;

    public SwingDispatcher(ServerConnection.Listener target) {
        this.target = target;
    }

    /** Must be called on the EDT. */
    public void setTarget(ServerConnection.Listener t) {
        this.target = t;
    }

    @Override
    public void onMessage(Message m) {
        SwingUtilities.invokeLater(() -> target.onMessage(m));
    }

    @Override
    public void onDisconnected(String reason) {
        SwingUtilities.invokeLater(() -> target.onDisconnected(reason));
    }
}
