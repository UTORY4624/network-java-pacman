package pacman.server;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

public class DisconnectTests {
    private static int checks;

    public static void main(String[] args) throws Exception {
        for (String phase : new String[] {"LOBBY", "COUNTDOWN", "PLAYING", "RESULT"}) {
            for (String mode : new String[] {"QUIT", "EOF", "RESET"}) scenario(phase, mode);
        }
        timeout();
        queueOverflow();
        shutdown();
        System.out.println("PASS / 종료 단계·QUIT·EOF·RST·timeout·송신 큐·재접속 " + checks + " checks");
    }

    private static void scenario(String phase, String mode) throws Exception {
        try (Fixture f = new Fixture(30000); Peer survivor = f.peer(); Peer leaving = f.peer()) {
            survivor.send("ROLE PACMAN"); survivor.await("\"role\":\"PACMAN\"");
            leaving.send("ROLE GHOST"); leaving.await("\"role\":\"GHOST\"");
            survivor.send("READY"); survivor.await("\"ready\":true");
            if (!"LOBBY".equals(phase)) {
                leaving.send("READY");
                survivor.await("\"type\":\"GAME_START\"");
                leaving.await("\"type\":\"GAME_START\"");
            }
            if ("PLAYING".equals(phase) || "RESULT".equals(phase)) {
                survivor.await("\"phase\":\"PLAYING\"");
                leaving.await("\"phase\":\"PLAYING\"");
            }
            GameState old;
            ClientSession departed;
            synchronized (f.server) {
                old = f.server.getGameState();
                departed = sessions(f.server).get(1);
                if ("RESULT".equals(phase)) old.remainingMs = 1;
            }
            if ("RESULT".equals(phase)) {
                survivor.await("\"type\":\"ROUND_RESULT\"");
                leaving.await("\"type\":\"ROUND_RESULT\"");
            }
            if ("QUIT".equals(mode)) leaving.send("QUIT");
            else if ("EOF".equals(mode)) leaving.socket.shutdownOutput();
            else { leaving.socket.setSoLinger(true, 0); leaving.close(); }

            String event = survivor.await("\"type\":\"PLAYER_LEFT\"");
            check(event.contains("\"playerId\":2"), "종료 사용자 ID");
            check(event.contains("\"reason\":\"" + ("QUIT".equals(mode) ? "QUIT" : "CONNECTION_LOST") + "\""),
                    "종료 사유 " + phase + "/" + mode);
            String lobby = survivor.next();
            check(lobby.contains("\"type\":\"LOBBY\"") && lobby.contains("\"phase\":\"LOBBY\"")
                    && lobby.contains("\"ready\":false") && !lobby.contains("\"id\":2"), "종료 다음 대기 상태");
            int frozenTime;
            synchronized (f.server) {
                check(f.server.getGameState() == null && sessions(f.server).size() == 1, "라운드 및 인원 정리");
                check(sessions(f.server).get(0).wins == 0, "상대가 떠나면 누적 전적 초기화");
                check(departed.role == null && !departed.ready, "종료 역할·준비 해제");
                check(((BlockingQueue<?>) field(departed, "outgoing")).isEmpty(), "종료 송신 큐 비움");
                check(((Socket) field(departed, "socket")).isClosed(), "서버측 소켓 닫힘");
                frozenTime = old == null ? 0 : old.remainingMs;
            }
            departed.close(); // 중복 정리가 이벤트/결과를 다시 보내지 않아야 함
            survivor.quiet("RESULT".equals(phase) ? 5200 : 180);
            synchronized (f.server) {
                check(old == null || old.remainingMs == frozenTime, "이전 라운드 갱신 중지");
                check(f.server.getGameState() == null, "결과 교대 타이머 취소");
            }
            survivor.send("MOVE LEFT"); survivor.await("INVALID_PHASE");
            try (Peer replacement = f.peer()) {
                check(replacement.id == 3, "새 사용자 ID와 빈 자리 재접속");
                replacement.send("ROLE GHOST"); replacement.await("\"role\":\"GHOST\"");
                replacement.send("READY"); replacement.await("\"ready\":true");
                synchronized (f.server) {
                    check(f.server.getGameState() == null, "남은 사용자 준비가 자동 복원되지 않음");
                }
                survivor.send("READY");
                survivor.await("\"type\":\"GAME_START\"");
                replacement.await("\"type\":\"GAME_START\"");
                synchronized (f.server) {
                    GameState next = f.server.getGameState();
                    check(next != null && next != old && next.pacman.id == 1 && next.ghost.id == 3,
                            "새 사용자와 새 라운드 시작");
                }
            }
            System.out.println("PASS / " + phase + " / " + mode);
        }
    }

    private static void timeout() throws Exception {
        try (Fixture f = new Fixture(600); Peer alive = f.peer(); Peer idle = f.peer()) {
            ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor();
            heartbeat.scheduleAtFixedRate(() -> { try { alive.send("PING"); } catch (IOException ignored) { } },
                    0, 100, TimeUnit.MILLISECONDS);
            try {
                String left = alive.await("\"type\":\"PLAYER_LEFT\"");
                check(left.contains("\"playerId\":2") && left.contains("\"reason\":\"TIMEOUT\""), "무응답 시간 초과");
                alive.await("\"type\":\"LOBBY\"");
                synchronized (f.server) { check(sessions(f.server).size() == 1, "활성 연결 유지"); }
            } finally { heartbeat.shutdownNow(); }
        }
    }

    private static void queueOverflow() throws Exception {
        try (Fixture f = new Fixture(30000)) {
            Socket socket = new Socket();
            ClientSession blocked = new ClientSession(99, socket, f.server);
            for (int i = 0; i < 65; i++) blocked.send(Json.object("type", "TEST"));
            check(socket.isClosed() && ((BlockingQueue<?>) field(blocked, "outgoing")).isEmpty(),
                    "송신 큐 초과 시 소켓·큐 정리");
            blocked.send(Json.object("type", "AFTER_CLOSE"));
            check(((BlockingQueue<?>) field(blocked, "outgoing")).isEmpty(), "종료 후 송신 거절");
        }
    }

    private static void shutdown() throws Exception {
        try (Fixture f = new Fixture(30000); Peer a = f.peer(); Peer b = f.peer()) {
            f.server.close();
            check(a.untilEof() && b.untilEof(), "서버 종료 시 모든 연결 EOF");
            synchronized (f.server) { check(sessions(f.server).isEmpty(), "서버 종료 세션 정리"); }
            f.server.close();
        }
    }

    @SuppressWarnings("unchecked")
    private static List<ClientSession> sessions(PacmanServer server) throws Exception {
        return (List<ClientSession>) field(server, "clients");
    }
    private static Object field(Object owner, String name) throws Exception {
        Field f = owner.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(owner);
    }
    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
        checks++;
    }

    private static final class Fixture implements AutoCloseable {
        final PacmanServer server;
        final Thread thread;
        final AtomicReference<Throwable> error = new AtomicReference<>();
        Fixture(int timeout) throws Exception {
            server = new PacmanServer("127.0.0.1", 0, timeout);
            thread = new Thread(() -> { try { server.run(); } catch (Throwable e) { error.set(e); } });
            thread.start();
        }
        Peer peer() throws Exception { return new Peer(server.getPort()); }
        public void close() throws Exception {
            server.close(); thread.join(2000);
            check(!thread.isAlive() && error.get() == null, "서버 스레드 정상 종료");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            boolean alive;
            do {
                alive = Thread.getAllStackTraces().keySet().stream().anyMatch(t -> t.isAlive()
                        && (t.getName().startsWith("client-reader-") || t.getName().startsWith("client-writer-")));
                if (alive) Thread.sleep(10);
            } while (alive && System.nanoTime() < deadline);
            check(!alive, "종료된 세션 수신·송신 스레드 해제");
        }
    }

    private static final class Peer implements AutoCloseable {
        final Socket socket;
        final BufferedReader reader;
        final BufferedWriter writer;
        final long id;
        Peer(int port) throws Exception {
            socket = new Socket("127.0.0.1", port); socket.setSoTimeout(3000);
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            String welcome = next();
            id = Long.parseLong(welcome.replaceAll(".*\"playerId\":([0-9]+).*", "$1"));
            await("\"type\":\"LOBBY\"");
        }
        synchronized void send(String line) throws IOException { writer.write(line); writer.newLine(); writer.flush(); }
        String next() throws IOException {
            String line = reader.readLine();
            if (line == null) throw new EOFException("Unexpected EOF");
            return line;
        }
        String await(String token) throws IOException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
            while (System.nanoTime() < deadline) { String line = next(); if (line.contains(token)) return line; }
            throw new AssertionError("Missing: " + token);
        }
        void quiet(int ms) throws IOException {
            socket.setSoTimeout(ms);
            try { throw new AssertionError("종료 후 불필요한 메시지: " + next()); }
            catch (SocketTimeoutException expected) { checks++; }
            finally { socket.setSoTimeout(3000); }
        }
        boolean untilEof() throws IOException {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.contains("ROUND_RESULT")) throw new AssertionError("종료 시 임의 승패 금지");
            }
            return true;
        }
        public void close() throws IOException { socket.close(); }
    }
}
