package pacman.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class PacmanServer implements AutoCloseable {
    private final ServerSocket serverSocket;
    private final GameMap map;
    private final int readTimeoutMs;
    private final List<ClientSession> clients = new ArrayList<>();
    private volatile boolean closed;
    private int nextPlayerId = 1;
    private int connectionVersion;
    // 몇 번째 판인지 세려고 만든 변수
    private int roundId;
    // 게임 시작하면 역할을 다시 못 고르게 확인
    private boolean gameRunning;
    private GameState gameState;
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "game-ticker");
        thread.setDaemon(true);
        return thread;
    });
    private int stateElapsedMs;
    private int resultElapsedMs;
    private static final int RESULT_DISPLAY_MS = 5000;

    public PacmanServer(String address, int port) throws IOException {
        this(address, port, 30000);
    }

    PacmanServer(String address, int port, int readTimeoutMs) throws IOException {
        if (readTimeoutMs <= 0) throw new IllegalArgumentException("Invalid timeout");
        this.readTimeoutMs = readTimeoutMs;
        map = GameMap.load();
        serverSocket = new ServerSocket();
        try {
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(address, port));
        } catch (IOException | RuntimeException e) {
            serverSocket.close();
            throw e;
        }
        ticker.scheduleAtFixedRate(this::tick, 10, 10, TimeUnit.MILLISECONDS);
    }

    public int getPort() {
        return serverSocket.getLocalPort();
    }

    // 상태를 읽거나 수정할 때는 서버의 synchronized 안에서 사용하기
    synchronized GameState getGameState() {
        return gameState;
    }

    public void run() throws IOException {
        System.out.println("서버 시작 / 포트 " + getPort());
        try {
            while (!closed) {
                // 누가 접속할 때까지 여기서 기다리기
                Socket socket = serverSocket.accept();
                try {
                    socket.setTcpNoDelay(true);
                    socket.setSoTimeout(readTimeoutMs);
                    if (!connect(socket)) {
                        String message = Json.encode(error("SERVER_FULL")) + "\n";
                        socket.getOutputStream().write(message.getBytes(StandardCharsets.UTF_8));
                        socket.close();
                    }
                } catch (IOException e) {
                    socket.close();
                }
            }
        } catch (SocketException e) {
            if (!closed) throw e;
        } finally {
            close();
        }
    }

    private synchronized boolean connect(Socket socket) {
        // 두 명까지만 접속할 수 있게 하기
        if (closed || clients.size() >= 2) return false;

        ClientSession client = new ClientSession(nextPlayerId++, socket, this);
        clients.add(client);
        connectionVersion++;
        client.send(Json.object("type", "WELCOME", "protocol", 1,
                "playerId", client.id, "heartbeatMs", 10000));
        client.start();
        sendLobby();
        System.out.println(client.id + "번 접속 / 현재 " + clients.size() + "명");
        return true;
    }

    synchronized void command(ClientSession client, String message) {
        if (closed || !clients.contains(client)) return;
        String[] parts = message.trim().split("\\s+");

        if (parts[0].equals("ROLE")) {
            if (parts.length != 2) {
                client.send(error("BAD_COMMAND"));
                return;
            }
            selectRole(client, parts[1]);
        } else if (parts[0].equals("MOVE")) {
            if (parts.length != 2 || !GameState.validDirection(parts[1])) {
                client.send(error("BAD_COMMAND"));
            } else if (gameState == null || !gameState.move(client.id, parts[1])) {
                client.send(error("INVALID_PHASE"));
            }
        } else if (parts.length == 1 && parts[0].equals("READY")) {
            // 준비 버튼 눌렀을 때
            selectReady(client);
        } else if (parts.length == 1 && parts[0].equals("PING")) {
            client.send(Json.object("type", "PONG"));
        } else if (parts.length == 1 && parts[0].equals("QUIT")) {
            client.close("QUIT");
        } else {
            client.send(error("BAD_COMMAND"));
        }
    }

    private void selectRole(ClientSession client, String role) {
        if (gameRunning) {
            // 게임 중에는 역할 바꾸면 안 되게 하기
            client.send(error("INVALID_PHASE"));
            return;
        }
        if (!role.equals("PACMAN") && !role.equals("GHOST")) {
            client.send(error("INVALID_ROLE"));
            return;
        }

        // 동시에 선택해도 같은 역할이 겹치지 않게 확인
        for (ClientSession other : clients) {
            if (other != client && role.equals(other.role)) {
                client.send(error("ROLE_TAKEN"));
                return;
            }
        }

        client.role = role;
        // 역할을 다시 고르면 준비부터 다시 누르게 하기
        client.ready = false;
        sendLobby();
        System.out.println(client.id + "번 역할 선택 / " + role);
    }

    private void selectReady(ClientSession client) {
        if (gameRunning || client.role == null) {
            // 역할 안 고른 상태에서는 준비 못 하게 하기
            client.send(error("INVALID_PHASE"));
            return;
        }

        client.ready = true;
        // 준비 상태가 바뀌면 상대 화면에도 바로 보내기
        sendLobby();
        startWhenReady();
    }

    private void startWhenReady() {
        // 두 명이 다른 역할을 고르고 준비했을 때만 게임 시작 알림 보내기
        if (gameRunning || clients.size() != 2) return;

        ClientSession first = clients.get(0);
        ClientSession second = clients.get(1);
        if (first.role == null || second.role == null || first.role.equals(second.role)
                || !first.ready || !second.ready) return;

        gameRunning = true;
        roundId++; // 몇 번째 판인지 1씩 늘리기
        long pacmanId = "PACMAN".equals(first.role) ? first.id : second.id;
        long ghostId = "GHOST".equals(first.role) ? first.id : second.id;
        gameState = new GameState(map, roundId, pacmanId, ghostId);
        gameState.startCountdown();
        stateElapsedMs = 0;
        resultElapsedMs = 0;
        broadcast(Json.object("type", "GAME_START", "roundId", roundId,
                "phase", gameState.phase, "remainingMs", gameState.remainingMs, "players", players()));
        sendGameState();
        System.out.println("게임 시작 / " + roundId + "라운드");
    }

    private synchronized void tick() {
        if (closed || gameState == null) return;
        GameState state = gameState;
        if (state.result() != null) {
            resultElapsedMs += 10;
            if (resultElapsedMs >= RESULT_DISPLAY_MS) prepareRematch();
            return;
        }
        boolean changed = state.advance(10);
        stateElapsedMs += 10;
        if (changed || stateElapsedMs >= 100) {
            stateElapsedMs = 0;
            sendGameState();
        }
        // sendGameState 중 송신 실패/퇴장으로 라운드가 중단될 수 있다.
        if (gameState == state && state.result() != null) {
            resultElapsedMs = 0;
            sendResult(state);
        }
    }

    private void sendResult(GameState state) {
        // 승수는 접속한 사용자에게 쌓고, 결과에는 이번 판의 역할 기준으로 담는다.
        RoundResult result = state.result();
        Map<String, Object> message = result.message(state.roundId);
        for (ClientSession client : clients) {
            if (result.winner.equals(client.role)) client.wins++;
            String key = "PACMAN".equals(client.role) ? "pacmanWins" : "ghostWins";
            message.put(key, client.wins);
        }
        broadcast(message);
    }

    private void prepareRematch() {
        if (clients.size() != 2) return; // 퇴장 시 disconnected가 결과 대기를 취소한다.
        for (ClientSession client : clients) {
            client.role = "PACMAN".equals(client.role) ? "GHOST" : "PACMAN";
            client.ready = false;
        }
        gameRunning = false;
        gameState = null; // 양측이 다시 준비한 순간 새 상태를 만든다.
        stateElapsedMs = resultElapsedMs = 0;
        sendLobby();
    }

    private void sendGameState() {
        GameState state = gameState;
        if (state == null) return;
        state.sequence++;
        for (ClientSession client : new ArrayList<>(clients)) {
            // 송신 큐 초과로 연결이 정리되면 이전 라운드 상태를 더 보내지 않는다.
            if (gameState != state) return;
            client.send(state.snapshot(client.id));
        }
    }

    private void sendLobby() {
        broadcast(Json.object("type", "LOBBY", "phase", gameState != null ? gameState.phase : "LOBBY",
                "players", players()));
    }

    private List<Map<String, Object>> players() {
        // 시작할 때도 서로 역할을 확인할 수 있게 정리
        List<Map<String, Object>> result = new ArrayList<>();
        for (ClientSession client : clients) {
            result.add(Json.object("id", client.id, "role", client.role, "ready", client.ready));
        }
        return result;
    }

    private void broadcast(Object message) {
        int version = connectionVersion;
        for (ClientSession client : new ArrayList<>(clients)) {
            // 보내는 중에 누가 나갔으면 새로 보낸 접속 목록을 쓰기
            if (version != connectionVersion) return;
            client.send(message);
        }
    }

    synchronized void disconnected(ClientSession client, String reason) {
        // 수신이랑 송신 쪽에서 동시에 종료돼도 한 번만 목록에서 빼기
        if (!clients.remove(client)) return;
        client.role = null;
        client.ready = false;
        client.wins = 0;
        connectionVersion++;
        gameRunning = false;
        gameState = null;
        stateElapsedMs = resultElapsedMs = 0;
        for (ClientSession remaining : clients) {
            // 상대가 나가면 새 상대와 다시 준비하도록 하기
            remaining.ready = false;
            remaining.wins = 0;
        }
        if (!closed) {
            broadcast(Json.object("type", "PLAYER_LEFT", "playerId", client.id, "reason", reason));
            sendLobby();
        }
        System.out.println(client.id + "번 종료 / 현재 " + clients.size() + "명");
    }

    private Map<String, Object> error(String code) {
        return Json.object("type", "ERROR", "code", code);
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        ticker.shutdownNow();
        gameRunning = false;
        gameState = null;
        stateElapsedMs = resultElapsedMs = 0;
        try {
            serverSocket.close();
        } catch (IOException e) {
            System.err.println("서버 소켓 종료 오류 / " + e.getMessage());
        }
        for (ClientSession client : new ArrayList<>(clients)) {
            client.close("SERVER_SHUTDOWN");
        }
    }

    public static void main(String[] args) {
        try {
            if (args.length > 1) throw new IllegalArgumentException("사용법: java -jar pacman-server.jar [포트]");
            int port = args.length == 0 ? 5555 : Integer.parseInt(args[0]);
            if (port < 1 || port > 65535) throw new IllegalArgumentException("포트 범위는 1~65535입니다.");

            try (PacmanServer server = new PacmanServer("0.0.0.0", port)) {
                Runtime.getRuntime().addShutdownHook(new Thread(server::close));
                server.run();
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("서버 실행 오류 / " + e.getMessage());
            System.exit(1);
        }
    }
}
