package quizarena.server;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Creates, finds and removes rooms. Room 0 is the permanent lobby. */
public final class RoomManager {

    public static final int LOBBY_ID = 0;

    private final Map<Integer, Room> rooms = new ConcurrentSkipListMap<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final int maxPlayers;

    public RoomManager(int maxPlayersPerRoom) {
        this.maxPlayers = maxPlayersPerRoom;
        rooms.put(LOBBY_ID, new Room(LOBBY_ID, "Lobby", Integer.MAX_VALUE, true));
    }

    public Room lobby() {
        return rooms.get(LOBBY_ID);
    }

    /**
     * Creates a room with its creator already inside (and host) before the room becomes
     * visible to others, so nobody can "steal" the host role in between.
     */
    public Room create(String name, ClientEndpoint creator) {
        Room r = new Room(nextId.getAndIncrement(), name.trim(), maxPlayers, false);
        r.tryAdd(creator);
        rooms.put(r.getId(), r);
        return r;
    }

    public Room get(int id) {
        return rooms.get(id);
    }

    public Collection<Room> all() {
        return new ArrayList<>(rooms.values());
    }

    /** Game rooms are deleted as soon as the last member leaves. */
    public synchronized void removeIfEmpty(Room r) {
        if (!r.isLobby() && r.isEmpty()) {
            rooms.remove(r.getId());
            GameSession g = r.getGame();
            if (g != null) {
                g.cancel();
            }
        }
    }

    /** Arguments for a ROOMS message. */
    public Object[] summaries() {
        List<String> out = new ArrayList<>();
        for (Room r : rooms.values()) {
            out.add(r.summary());
        }
        return out.toArray();
    }
}
