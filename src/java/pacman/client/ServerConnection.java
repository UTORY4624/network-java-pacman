package pacman.client;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class ServerConnection implements AutoCloseable {
    public interface Listener {
        void connected();
        void disconnected(String message);
        default void messageReceived(Map<String, Object> message) { }
    }

    private final Socket socket = new Socket();
    private final ScheduledExecutorService outgoing = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "client-write");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean closed;
    private volatile boolean leaving;
    private BufferedWriter output;

    public void connect(String host, int port, Listener listener) {
        // 접속을 기다리는 동안에도 버튼이 눌리게 별도 스레드로 실행
        Thread thread = new Thread(() -> receive(host, port, listener), "client-connection");
        thread.setDaemon(true);
        thread.start();
    }

    private void receive(String host, int port, Listener listener) {
        String message = "서버 연결이 종료되었습니다.";
        try {
            socket.connect(new InetSocketAddress(host, port), 3000);
            socket.setSoTimeout(15000);
            socket.setTcpNoDelay(true);
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                    socket.getOutputStream(), StandardCharsets.UTF_8));

            // 서버에서 접속을 허용했다는 응답을 받아야 성공으로 표시
            String firstMessage = reader.readLine();
            Map<String, Object> welcome = firstMessage == null ? null : ServerJson.parse(firstMessage);
            Object type = welcome == null ? null : welcome.get("type");
            if ("ERROR".equals(type) && "SERVER_FULL".equals(welcome.get("code"))) {
                message = "접속 인원이 가득 찼습니다. (2/2)";
                return;
            }
            if (!"WELCOME".equals(type) || !(welcome.get("playerId") instanceof Long)) {
                message = "서버의 접속 응답을 확인할 수 없습니다.";
                return;
            }

            synchronized (this) {
                if (closed) return;
                // 아무 버튼도 안 눌러도 접속이 유지되도록 10초마다 연락 보내기
                output = writer;
                outgoing.scheduleAtFixedRate(() -> write(writer, "PING"), 10, 10, TimeUnit.SECONDS);
            }
            listener.connected();
            listener.messageReceived(welcome);

            String line;
            while (!closed && (line = reader.readLine()) != null) {
                Map<String, Object> response = ServerJson.parse(line);
                if (!"PONG".equals(response.get("type"))) listener.messageReceived(response);
            }
        } catch (IllegalArgumentException e) {
            message = "서버의 접속 응답을 확인할 수 없습니다.";
        } catch (UnknownHostException e) {
            message = "서버 주소를 찾을 수 없습니다.";
        } catch (ConnectException e) {
            message = "접속 실패. 서버 실행 상태와 포트 번호를 확인하십시오.";
        } catch (SocketTimeoutException e) {
            message = "서버 응답 시간이 초과되었습니다.";
        } catch (IOException e) {
            message = "연결이 끊어졌습니다. 네트워크 상태를 확인하십시오.";
        } finally {
            close();
            listener.disconnected(message);
        }
    }

    synchronized void send(String command) {
        if (closed || leaving || output == null) return;
        BufferedWriter writer = output;
        outgoing.execute(() -> write(writer, command));
    }

    synchronized void leave() {
        if (closed || leaving) return;
        if (output == null) {
            close();
            return;
        }
        leaving = true;
        BufferedWriter writer = output;
        outgoing.execute(() -> {
            try {
                write(writer, "QUIT");
            } finally {
                close();
            }
        });
    }

    private void write(BufferedWriter writer, String command) {
        if (closed || (leaving && !"QUIT".equals(command))) return;
        try {
            writer.write(command);
            writer.write('\n');
            writer.flush();
        } catch (IOException e) {
            close();
        }
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        output = null;
        outgoing.shutdownNow();
        try {
            socket.close();
        } catch (IOException ignored) {
            // 이미 연결이 끊긴 경우에도 종료하기
        }
    }
}
