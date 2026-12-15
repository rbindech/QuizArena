# QuizArena — multiplayer quiz & chat (client–server, Java)

EF234302 Object-Oriented Programming — Final Exam (Team Project), ITS 2025/2026 (1)

QuizArena is a GUI- and socket-based client–server application. Players create an account, chat in a
lobby, open game rooms and play real-time multiple-choice quizzes against each other. Scores are
stored in a database and shown in a leaderboard.

* **Server**: multithreaded TCP server (one thread per client, scheduler for game timers and heartbeats),
  embedded Apache Derby database, optional monitor window.
* **Client**: Java Swing GUI (login, rooms, quiz, chat, leaderboard).
* **Protocol**: line-based text protocol, documented in [`docs/PROTOCOL.md`](docs/PROTOCOL.md).
* **Tests**: 37 automated JUnit tests (unit, stub-based, multithreaded, failure detection, load).

Source code: https://github.com/rbindech/QuizArena

## 1. Requirements

* JDK **17 or newer** (tested with OpenJDK 21). Check with `java -version`.
* Nothing else: the database (Apache Derby) is embedded and its driver is in `lib/`.
* Maven is optional (`pom.xml` is provided for IDEs / Maven users).

## 2. Build

| OS | Command | Result |
|----|---------|--------|
| Linux / macOS | `./build.sh` | `QuizArena.jar` |
| Windows | `build.bat` | `QuizArena.jar` |
| Maven | `mvn package` | `target/QuizArena.jar` |

## 3. Run

Start the server first, then one client per player (on the same PC or on other PCs of the same network).

```
java -jar QuizArena.jar server              # port 5555, with monitor window
java -jar QuizArena.jar server 6000 --nogui # other port, console only
java -jar QuizArena.jar client              # connects to localhost:5555 by default
java -jar QuizArena.jar client 192.168.1.20 5555
```

Shortcuts: `run-server.sh` / `run-server.bat` and `run-client.sh` / `run-client.bat`.
Double-clicking `QuizArena.jar` also starts a client.

The server creates the folder `quizarena-db/` (database) next to where it is started. Delete that folder to
reset all accounts and scores.

## 4. How to play (user guide)

1. In the login window, type the server address and port, choose a username (3–16 letters, digits or `_`)
   and a password (4+ characters). Click **Create account** the first time, then **Log in**.
2. You arrive in the **Lobby**: chat on the right, rooms and online players on the left.
3. Click **New** to create a game room (you become its host), or double-click a room to join it (max 6 players).
4. The host clicks **Start game**. Each game has 5 questions, 15 seconds each.
5. Click an answer. A correct answer gives **100 points + up to 50 speed bonus**. The correct answer is shown in
   green after each round; the final ranking is shown at the end and saved in the leaderboard.
6. **Leaderboard** shows the top 10 players (total score, games played, best game).

## 5. Tests

```
./test.sh        # Linux / macOS
test.bat         # Windows
mvn test         # Maven
```

Load / distributed test (run the server on one machine and the bots on another one):

```
java -jar QuizArena.jar loadtest <serverHost> 5555 <clients> <seconds>
```

## 6. Troubleshooting

| Symptom | Cause / solution |
|---------|------------------|
| `Cannot reach the server at host:port - is it running?` | Start the server first; check the address and port; allow Java in the firewall of the server PC. |
| `Port 5555 is already in use` | Another server is running. Stop it or start with another port: `server 6000` (and use the same port in the client). |
| `Cannot open the database 'quizarena-db'` | Another server process uses the same folder. Stop it, or use `--db otherFolder`. |
| `This account is already connected elsewhere` | The same account is logged in on another client. Log out there (a crashed client is removed automatically after ≈15 s). |
| Client shows "Connection lost" | The server stopped or the network was cut. You are taken back to the login screen to reconnect. |
| `UnsupportedClassVersionError` | Your Java is older than 17. Install JDK 17+. |
| Clients on other PCs cannot connect | Use the server's LAN IP (not `localhost`), same Wi-Fi/LAN, and open TCP port 5555 in the firewall. |

## 7. Project structure

```
src/main/java/quizarena/
  Main.java                  single entry point (client | server | loadtest)
  common/                    Protocol, Message, Question, Validation (shared by client and server)
  server/                    QuizServer, ClientHandler, Room, RoomManager, GameSession, ServerMonitorFrame
  server/db/                 Database (Derby), Repositories (interfaces), JdbcRepositories, PasswordHasher
  client/                    ClientApp, ServerConnection (socket + heartbeat watchdog)
  client/gui/                LoginFrame, MainFrame, GamePanel, ChatPanel, LeaderboardDialog, ...
  tools/LoadTest.java        headless bots for load and distributed testing
src/main/resources/questions.txt   question bank (loaded into the DB on first start)
src/test/java/...          JUnit tests, stubs and the raw-socket TestClient
lib/                       derby-10.14.2.0.jar, junit-4.13.2.jar, hamcrest-core-1.3.jar
docs/PROTOCOL.md           communication protocol
```

## 8. Third-party libraries

* Apache Derby 10.14.2.0 — Apache License 2.0
* JUnit 4.13.2 — Eclipse Public License 1.0; Hamcrest 1.3 — BSD

## 9. Use of AI

Most of the source code and documentation of this project was generated with the AI assistant Claude
(Anthropic), with the lecturer's permission. See the "AI usage" section of `Report.pdf` and `Declaration.pdf`.
