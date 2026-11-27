# REPD Chat

![Java](https://img.shields.io/badge/Java-17-orange?logo=openjdk&logoColor=white)
![UI](https://img.shields.io/badge/UI-Swing-6C4D9D?logo=java&logoColor=white)
![Tests](https://img.shields.io/badge/tests-5%20passing-brightgreen)
![License](https://img.shields.io/badge/license-MIT-blue)

A client–server chat written in **Java 17 + Swing** with a small serialized protocol of our own. It is a clean reimplementation of an earlier REPD student project: same idea (connect, send a message, see it on every client), rewritten with one `ServerSocket`, safe concurrency and proper resource handling.

> [!NOTE]
> This is a localhost portfolio project: no authentication, no encryption. It is meant to show networking, threading and Swing EDT discipline, not to be deployed on a public network.

---

## At a glance

| | |
|---|---|
| **Language** | Java 17 |
| **Transport** | TCP sockets + Java object serialization |
| **Concurrency** | One daemon thread per client, `CopyOnWriteArrayList` |
| **UI thread** | Reader thread publishes to Swing via `SwingUtilities.invokeLater` |
| **Tests** | 5 JUnit 5 tests with ephemeral ports and timeouts |
| **Default port** | `1234` (`0` picks a free port) |

## Message flow

```mermaid
sequenceDiagram
    participant A as Client A
    participant S as ChatServer
    participant B as Client B
    A->>S: ChatMessage (user text)
    S->>A: broadcast
    S->>B: broadcast
    S-->>A: SYSTEM notice on connect
    B--xS: disconnect
    S-->>A: SYSTEM notice
```

### Protocol

`ChatMessage` is immutable and `Serializable` (`serialVersionUID = 1L`). It carries:

| Field | Type | Meaning |
|---|---|---|
| `type` | enum | user text or server-generated system notice |
| `user` | `String` | sender nickname (`null` for system notices) |
| `text` | `String` | payload |
| `timestamp` | `Instant` | UTC time of creation |

Stream creation order matters: the client creates the `ObjectOutputStream` first, the server creates the `ObjectInputStream` first. That avoids the `ObjectOutputStream` handshake deadlock.

## Before → after

| Original issue | Fix here |
|---|---|
| `Sockets.Recibir` opened a new `ServerSocket` on every loop iteration and never closed it | One `ServerSocket` owned by `ChatServer`, one handler thread per client |
| Swing touched from network threads | Reader thread hands messages to the EDT with `invokeLater` |
| `Sockets.Enviar` leaked sockets | `try-with-resources` and idempotent `close()` |
| Tutorial server used `Observable`/`Observer` and commented-out log4j | Rewritten with `CopyOnWriteArrayList`, `broadcast()` and controlled shutdown |

## Architecture

```text
com.rolandoepdw.repdchat
├── Main                  entry point: server [port] | client [host] [port] [nick]
├── protocol/ChatMessage  immutable Serializable DTO
├── server/ChatServer     ServerSocket + client threads + broadcast + close()
├── client/ChatClient     Socket + object streams + reader thread + Listener
└── ui/ChatFrame          host, port, nickname, history, input, send
```

The client is Swing-independent: it exposes a `Listener`, and the UI decides how to publish messages. `reconnect()` reuses the last host and port. Port `0` lets the OS choose a free port, which is what the integration tests use.

## Quick start

Requirements: **JDK 17** and Maven 3.9+.

```bash
mvn test
mvn package
```

### With Maven exec

Terminal 1 — server:

```bash
mvn exec:java -Dexec.args="server 1234"
```

Terminals 2 and 3 — two clients with different nicknames:

```bash
mvn exec:java -Dexec.args="client localhost 1234 alice"
mvn exec:java -Dexec.args="client localhost 1234 bob"
```

### With the JAR

```bash
java -jar target/repd-chat-1.0.0.jar server 1234
java -jar target/repd-chat-1.0.0.jar client localhost 1234 alice
java -jar target/repd-chat-1.0.0.jar client localhost 1234 bob
```

Without arguments the program prints usage. Defaults: port `1234`, host `localhost`, nickname `Rolando`. Type `quit` and press Enter (or Ctrl+C) to stop the server. The client window has **Connect**, **Reconnect** and **Disconnect** buttons; Enter in the input field also sends.

## Tests

`src/test/java` contains real JUnit Jupiter tests with no external network:

| Test | Verifies |
|---|---|
| `ChatMessageTest` | Round-trip serialization of user and system messages |
| `ChatServerTest` | Broadcast to two clients on an ephemeral port, with timeouts |
| `ChatServerTest` | Clean shutdown: clients closed, new connections rejected, `close()` idempotent |
| `ChatServerTest` | Disconnecting one client does not affect the other |

> [!WARNING]
> The protocol has no authentication or TLS. Do not expose the server outside localhost.

## License

MIT — Copyright (c) 2026 Rolandoepdw. See [LICENSE](LICENSE).
