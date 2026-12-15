package quizarena.server;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import quizarena.common.Protocol;
import quizarena.common.Question;
import quizarena.server.db.Repositories.ScoreRepository;

/**
 * One quiz game inside a room.
 *
 * <pre>
 * start() -> GAME_START -> [QUESTION -> answers / timeout -> ROUND_END] x N -> GAME_OVER -> saved in DB
 * </pre>
 *
 * Scoring: a correct answer gives 100 points plus a speed bonus of up to 50 points
 * (proportional to the time left). Wrong or missing answers give 0.
 * All public methods are synchronized because they are called from many client threads
 * and from the scheduler thread.
 */
public final class GameSession {

    public static final int BASE_POINTS = 100;
    public static final int MAX_BONUS = 50;

    private final Room room;
    private final List<Question> questions;
    private final ScoreRepository scoreRepo;
    private final ScheduledExecutorService scheduler;
    private final long questionMillis;
    private final long pauseMillis;
    private final LongSupplier clock;
    private final Runnable onFinish;
    private final java.util.function.Consumer<String> log;

    private final Map<String, Integer> scores = new LinkedHashMap<>();
    private final Set<String> active = new HashSet<>();
    private final Set<String> answered = new HashSet<>();

    /** volatile so that other threads (room listings) can read it without taking this lock. */
    private volatile boolean running;
    private boolean roundOpen;
    private int current = -1;
    private long questionStart;
    private ScheduledFuture<?> pending;
    private String winner;

    public GameSession(Room room, List<Question> questions, ScoreRepository scoreRepo,
                       ScheduledExecutorService scheduler, long questionMillis, long pauseMillis,
                       LongSupplier clock, Runnable onFinish, java.util.function.Consumer<String> log) {
        if (questions.isEmpty()) {
            throw new IllegalArgumentException("a game needs at least one question");
        }
        this.room = room;
        this.questions = new ArrayList<>(questions);
        this.scoreRepo = scoreRepo;
        this.scheduler = scheduler;
        this.questionMillis = questionMillis;
        this.pauseMillis = pauseMillis;
        this.clock = clock;
        this.onFinish = onFinish;
        this.log = log;
    }

    public synchronized void start() {
        for (String u : room.usernames()) {
            scores.put(u, 0);
            active.add(u);
        }
        running = true;
        room.broadcast(Protocol.encode(Protocol.GAME_START, questions.size(), questionMillis / 1000));
        log.accept("Game started in room '" + room.getName() + "' with " + active);
        schedule(() -> ask(0), pauseMillis);
    }

    private void schedule(Runnable r, long delayMillis) {
        pending = scheduler.schedule(() -> {
            try {
                r.run();
            } catch (RuntimeException e) {
                log.accept("Game error: " + e);
            }
        }, delayMillis, TimeUnit.MILLISECONDS);
    }

    private synchronized void ask(int index) {
        if (!running) {
            return;
        }
        current = index;
        answered.clear();
        roundOpen = true;
        questionStart = clock.getAsLong();
        Question q = questions.get(index);
        room.broadcast(Protocol.encode(Protocol.QUESTION, index, questions.size(), q.getText(),
                q.getOption(0), q.getOption(1), q.getOption(2), q.getOption(3), questionMillis / 1000));
        final int idx = index;
        schedule(() -> endRound(idx), questionMillis);
    }

    /**
     * @return true if the answer was accepted (right question, first answer of that player, in time).
     */
    public synchronized boolean submitAnswer(String user, int index, String letter) {
        return submitAnswer(user, index, letter, null);
    }

    /**
     * Same as {@link #submitAnswer(String, int, String)}; {@code onAccepted} runs before a possible
     * early ROUND_END so that the player receives ANSWER_ACK first.
     */
    public synchronized boolean submitAnswer(String user, int index, String letter, Runnable onAccepted) {
        if (!running || !roundOpen || index != current || !active.contains(user) || answered.contains(user)) {
            return false;
        }
        answered.add(user);
        if (onAccepted != null) {
            onAccepted.run();
        }
        Question q = questions.get(current);
        if (q.isCorrect(letter)) {
            long remaining = Math.max(0, questionMillis - (clock.getAsLong() - questionStart));
            int points = BASE_POINTS + (int) Math.round(MAX_BONUS * (double) remaining / questionMillis);
            scores.merge(user, points, Integer::sum);
        }
        if (answered.containsAll(active)) { // everybody answered: no need to wait for the timer
            if (pending != null) {
                pending.cancel(false);
            }
            endRound(current);
        }
        return true;
    }

    private synchronized void endRound(int index) {
        if (!running || !roundOpen || index != current) {
            return;
        }
        roundOpen = false;
        Question q = questions.get(index);
        room.broadcast(Protocol.encode(Protocol.ROUND_END, index, String.valueOf(q.getCorrect()), scoreString()));
        if (index + 1 < questions.size()) {
            schedule(() -> ask(index + 1), pauseMillis);
        } else {
            finish();
        }
    }

    private void finish() {
        running = false;
        winner = null;
        int best = Integer.MIN_VALUE;
        for (Map.Entry<String, Integer> e : scores.entrySet()) {
            if (e.getValue() > best) {
                best = e.getValue();
                winner = e.getKey();
            }
        }
        try { // save first, so that a LEADERBOARD request right after GAME_OVER already sees the game
            scoreRepo.saveGame(winner, new LinkedHashMap<>(scores));
        } catch (RuntimeException e) {
            log.accept("Could not save game results: " + e.getMessage());
        }
        room.broadcast(Protocol.encode(Protocol.GAME_OVER, winner == null ? "" : winner, scoreString()));
        log.accept("Game over in room '" + room.getName() + "', winner: " + winner + " " + scores);
        onFinish.run();
    }

    /** A player disconnected or left the room during the game. */
    public synchronized void playerLeft(String user) {
        if (!running) {
            return;
        }
        active.remove(user);
        if (active.isEmpty()) {
            cancel();
            return;
        }
        if (roundOpen && answered.containsAll(active)) {
            if (pending != null) {
                pending.cancel(false);
            }
            endRound(current);
        }
    }

    /** Stops the game without saving (room emptied or server shutting down). */
    public synchronized void cancel() {
        if (!running) {
            return;
        }
        running = false;
        roundOpen = false;
        if (pending != null) {
            pending.cancel(false);
        }
        log.accept("Game in room '" + room.getName() + "' cancelled");
        onFinish.run();
    }

    public boolean isRunning() {
        return running;
    }

    public synchronized Map<String, Integer> getScores() {
        return new LinkedHashMap<>(scores);
    }

    public synchronized String getWinner() {
        return winner;
    }

    public synchronized int getCurrentIndex() {
        return current;
    }

    /** "alice:250,bob:100" sorted by score, highest first. */
    private String scoreString() {
        List<Map.Entry<String, Integer>> list = new ArrayList<>(scores.entrySet());
        list.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : list) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        return sb.toString();
    }
}
