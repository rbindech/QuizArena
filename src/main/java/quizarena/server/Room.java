package quizarena.server;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import quizarena.common.Protocol;

/** A chat room. Every room except the lobby can host one quiz game at a time. */
public final class Room {

    public enum JoinResult { OK, FULL, GAME_RUNNING }

    private final int id;
    private final String name;
    private final int maxPlayers;
    private final boolean lobby;
    private final List<ClientEndpoint> members = new CopyOnWriteArrayList<>();
    private volatile String host;
    private volatile GameSession game;

    public Room(int id, String name, int maxPlayers, boolean lobby) {
        this.id = id;
        this.name = name;
        this.maxPlayers = maxPlayers;
        this.lobby = lobby;
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public boolean isLobby() {
        return lobby;
    }

    public String getHost() {
        return host;
    }

    public GameSession getGame() {
        return game;
    }

    public void setGame(GameSession game) {
        this.game = game;
    }

    public boolean isPlaying() {
        GameSession g = game;
        return g != null && g.isRunning();
    }

    /** Atomically checks capacity and game state, then adds the member. */
    public synchronized JoinResult tryAdd(ClientEndpoint c) {
        if (!lobby && members.size() >= maxPlayers) {
            return JoinResult.FULL;
        }
        if (isPlaying()) {
            return JoinResult.GAME_RUNNING;
        }
        members.add(c);
        if (host == null && !lobby) {
            host = c.getUsername();
        }
        return JoinResult.OK;
    }

    /** Removes a member and hands the host role to the next member if needed. */
    public synchronized void remove(ClientEndpoint c) {
        members.remove(c);
        if (c.getUsername() != null && c.getUsername().equals(host)) {
            host = members.isEmpty() ? null : members.get(0).getUsername();
        }
    }

    public boolean isEmpty() {
        return members.isEmpty();
    }

    public int size() {
        return members.size();
    }

    public List<String> usernames() {
        List<String> out = new ArrayList<>();
        for (ClientEndpoint c : members) {
            out.add(c.getUsername());
        }
        return out;
    }

    public void broadcast(String line) {
        for (ClientEndpoint c : members) {
            c.send(line);
        }
    }

    /** ROOM_STATE|id|name|host|state|user1,user2 */
    public String stateLine() {
        return Protocol.encode(Protocol.ROOM_STATE, id, name, host == null ? "" : host,
                isPlaying() ? "PLAYING" : "WAITING", String.join(",", usernames()));
    }

    /** id:name:count:max:state, used inside a ROOMS message. */
    public String summary() {
        return id + ":" + name + ":" + size() + ":" + (lobby ? 0 : maxPlayers) + ":" + (isPlaying() ? "PLAYING" : "WAITING");
    }
}
