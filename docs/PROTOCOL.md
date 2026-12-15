# QuizArena protocol, version 1.0

Transport: TCP, default port **5555**, UTF-8 text. One message per line (`\n`).

```
COMMAND|arg1|arg2|...
```

Inside arguments `\` → `\\`, `|` → `\p`, LF → `\n`, CR → `\r` (so chat messages can contain any character).
Commands are case-insensitive. Unknown commands get `ERROR|BAD_REQUEST|...`; the connection stays open.

## Client → Server

| Message | Meaning | Answer |
|---------|---------|--------|
| `HELLO\|version` | handshake | `WELCOME\|1.0\|serverName` or `ERROR\|VERSION_MISMATCH` |
| `REGISTER\|user\|password` | create account | `OK\|REGISTER\|..` / `ERROR\|USER_EXISTS` / `ERROR\|INVALID_INPUT` |
| `LOGIN\|user\|password` | log in, enter the lobby | `OK\|LOGIN\|user` then `ROOM_STATE`, history, `ROOMS`, `USERS` |
| `CHAT\|text` | message to the current room | `CHAT_MSG` broadcast to the room |
| `LIST_ROOMS` | room list | `ROOMS\|...` |
| `CREATE_ROOM\|name` | create a room and enter it as host | `OK\|CREATE_ROOM\|id`, `ROOM_STATE` |
| `JOIN_ROOM\|id` | enter a room (0 = lobby) | `ROOM_STATE` or `ERROR\|NO_SUCH_ROOM / ROOM_FULL / GAME_RUNNING` |
| `LEAVE_ROOM` | back to the lobby | `ROOM_STATE` of the lobby |
| `START_GAME` | host starts the quiz | `GAME_START` to the room, or `ERROR\|NOT_HOST` |
| `ANSWER\|index\|A-D` | answer the current question | `ANSWER_ACK\|index` or `ERROR\|INVALID_INPUT` |
| `LEADERBOARD` | top 10 | `LEADERBOARD_DATA\|user:total:games:best\|...` |
| `PING` / `PONG` | liveness | `PONG` / – |
| `QUIT` | leave | `BYE`, server closes the socket |

All commands except `HELLO`, `REGISTER`, `LOGIN`, `PING`, `PONG`, `QUIT` require a login
(`ERROR|NOT_LOGGED_IN`).

## Server → Client (pushed)

| Message | Meaning |
|---------|---------|
| `CHAT_MSG\|room\|user\|text\|HH:mm:ss` | chat line (also used for the last 10 stored lines when entering a room) |
| `SYSTEM\|text` | info line (x joined / left) |
| `USERS\|u1\|u2\|...` | online users (sent to everybody on every login/logout) |
| `ROOMS\|id:name:count:max:state\|...` | room list (sent to everybody on every change) |
| `ROOM_STATE\|id\|name\|host\|WAITING/PLAYING\|u1,u2` | state of the room you are in |
| `GAME_START\|questions\|secondsPerQuestion` | game begins |
| `QUESTION\|index\|total\|text\|A\|B\|C\|D\|seconds` | new question |
| `ROUND_END\|index\|correctLetter\|u1:score,u2:score` | round result, sorted by score |
| `GAME_OVER\|winner\|u1:score,...` | final ranking (already saved in the DB) |
| `PING` | heartbeat every 5 s, the client must answer `PONG` |
| `SERVER_SHUTDOWN\|reason` | the server is stopping |

## Failure detection

* **Client down → server knows**: end of stream / socket exception in `ClientHandler`, or no line at all
  (not even `PONG`) for 15 s (heartbeat). The user is removed from the room, the game and the online list,
  and all clients get updated `USERS` / `ROOM_STATE`.
* **Server down → client knows**: `SERVER_SHUTDOWN`, end of stream, socket exception, or no data for 15 s
  (watchdog in `ServerConnection`). The GUI shows "Connection lost" and returns to the login window.

## Example session (knock-knock style)

```
C: HELLO|1.0                      S: WELCOME|1.0|QuizArena Server
C: LOGIN|rida|pass1234            S: OK|LOGIN|rida
                                  S: SYSTEM|rida joined Lobby
                                  S: ROOM_STATE|0|Lobby||WAITING|rida
C: CREATE_ROOM|OOP Final          S: OK|CREATE_ROOM|1
                                  S: ROOM_STATE|1|OOP Final|rida|WAITING|rida
   (cecilia joins with JOIN_ROOM|1)
C: START_GAME                     S: GAME_START|5|15
                                  S: QUESTION|0|5|127.0.0.1 refers to...|The router|The local machine|...|15
C: ANSWER|0|B                     S: ANSWER_ACK|0
                                  S: ROUND_END|0|B|rida:146,cecilia:0
   ... 4 more rounds ...
                                  S: GAME_OVER|rida|rida:612,cecilia:388
```
