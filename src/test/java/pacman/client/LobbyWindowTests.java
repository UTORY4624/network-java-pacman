package pacman.client;

import java.awt.Component;
import java.awt.Container;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import pacman.server.GameUiScenario;
import pacman.server.PacmanServer;

// 준비·시작을 지원하는 #9 서버와 연결하는 Swing 통합 테스트.
public class LobbyWindowTests {
    public static void main(String[] args) throws Exception {
        try (PacmanServer server = new PacmanServer("127.0.0.1", 0)) {
            Thread serverThread = new Thread(() -> {
                try {
                    server.run();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            serverThread.setDaemon(true);
            serverThread.start();

            ConnectionWindow[] windows = new ConnectionWindow[2];
            try {
                SwingUtilities.invokeAndWait(() -> {
                    for (int i = 0; i < windows.length; i++) {
                        ConnectionWindow window = new ConnectionWindow();
                        windows[i] = window;
                        JTextField port = find(window.getContentPane(), JTextField.class,
                                "5555");
                        port.setText(Integer.toString(server.getPort()));
                        button(window, "접속하기").doClick(0);
                    }
                });
                ConnectionWindow first = windows[0];
                ConnectionWindow second = windows[1];
                waitFor(() -> enabled(first, "팩맨 선택") && enabled(second, "팩맨 선택"), "두 대기 화면");
                SwingUtilities.invokeAndWait(() -> {
                    checkLobbySize(first, "준비");
                    check(!button(first, "준비").isEnabled(), "역할 선택 전 준비 버튼");
                    button(first, "팩맨 선택").doClick(0);
                });
                expectLabel(first, "나 · 팩맨 · 준비 전");
                expectLabel(first, "준비 대기 중");
                expectLabel(second, "상대 · 팩맨 · 준비 전");

                click(second, "소리 끄기");
                waitFor(() -> enabled(second, "소리 켜기") && enabled(first, "소리 끄기"), "창별 음소거");
                click(second, "팩맨 선택");
                expectLabel(second, "상대방이 이미 선택한 역할입니다.");
                click(second, "유령 선택");
                expectLabel(second, "나 · 유령 · 준비 전");
                expectLabel(first, "상대 · 유령 · 준비 전");

                SwingUtilities.invokeAndWait(() -> {
                    JButton ready = button(first, "준비");
                    check(ready.isEnabled(), "역할 선택 후 준비 버튼");
                    ready.doClick(0);
                    check(!ready.isEnabled(), "준비 요청 중 중복 클릭 방지");
                });
                expectLabel(first, "나 · 팩맨 · 준비 완료");
                expectLabel(first, "상대방 준비 대기 중");
                expectLabel(second, "상대 · 팩맨 · 준비 완료");
                SwingUtilities.invokeAndWait(() -> {
                    check(label(first, "역할 선택과 준비") != null, "한 명만 준비하면 대기");
                    check(!button(first, "준비").isEnabled(), "준비 완료 후 중복 클릭 방지");
                });

                click(second, "준비");
                expectLabel(first, "1라운드");
                expectLabel(second, "1라운드");
                expectLabel(first, "내 역할 · 팩맨");
                expectLabel(second, "내 역할 · 유령");
                checkStart(first, second);
                click(second, "소리 켜기");
                waitFor(() -> enabled(second, "소리 끄기"), "게임 중 소리 켜기");
                checkGameplay(server, first, second);
                click(second, "소리 끄기");
                checkRoundResults(server, first, second);
                waitFor(() -> enabled(second, "소리 켜기"), "재대결 뒤에도 음소거 유지");

                click(second, "연결 해제");
                expectLabel(second, "연결 해제 완료");
                expectLabel(first, "상대방이 퇴장했습니다.");
                expectLabel(first, "상대 · 접속 대기");
                expectLabel(first, "나 · 팩맨 · 준비 전");
                waitFor(() -> enabled(first, "준비"), "퇴장 후 다시 준비 가능");
                waitFor(() -> enabled(second, "소리 켜기"), "접속 화면 복귀 후에도 음소거 유지");
                reconnectAndStart(first, second, 4);
                click(second, "소리 켜기");
                System.out.println("PASS / 두 창 독립 음소거, 경기 중 전환, 재대결·재접속");
                checkStart(first, second);
                GameUiScenario.finishRound(server, "TIMEOUT");
                expectLabel(first, "나  0 : 1  상대");
                expectLabel(second, "나  1 : 0  상대");
                click(second, "연결 해제");
                expectLabel(first, "상대방이 퇴장했습니다.");
                reconnectAndStart(first, second, 5);
                waitFor(() -> bothShow(first, second, "3"), "시작 카운트다운 도중 연결 단절");
                closeTransport(second);
                expectLabel(first, "상대방과의 연결이 끊어졌습니다.");
                expectLabel(first, "나 · 팩맨 · 준비 전");
                expectLabel(first, "상대 · 접속 대기");
                waitFor(() -> enabled(second, "접속하기"), "연결이 끊긴 창은 접속 화면으로 복귀");
                reconnectAndStart(first, second, 6);
                checkStart(first, second);

                server.close();
                waitFor(() -> bothShow(first, second, "서버 연결이 종료되었습니다."),
                        "게임 도중 서버 종료 시 양쪽 접속 화면 복귀");
                waitFor(() -> enabled(first, "접속하기") && enabled(second, "접속하기"),
                        "서버 종료 후 접속 버튼 재활성화");
                System.out.println("PASS / 정상 종료, 연결 단절, 재접속·재준비, 게임 중 서버 종료");
                System.out.println("PASS / 두 창에서 대기실, 이동, 먹이, 목숨, 파워, 재배치·복귀 및 세 가지 종료 결과");
            } finally {
                SwingUtilities.invokeAndWait(() -> {
                    for (ConnectionWindow window : windows) {
                        if (window != null) window.dispose();
                    }
                });
                server.close();
                serverThread.join(3000);
            }
        }
    }

    private static void reconnectAndStart(ConnectionWindow first, ConnectionWindow second, int round)
            throws Exception {
        click(second, "접속하기");
        waitFor(() -> enabled(second, "유령 선택"), "새 상대 접속");
        click(second, "유령 선택");
        expectLabel(first, "상대 · 유령 · 준비 전");
        click(second, "준비");
        expectLabel(first, "상대 · 유령 · 준비 완료");
        expectLabel(first, "나 · 팩맨 · 준비 전");
        click(first, "준비");
        waitFor(() -> bothShow(first, second, round + "라운드"), "재접속 후 다음 라운드 시작");
    }

    private static void closeTransport(ConnectionWindow window) throws Exception {
        java.lang.reflect.Field field = ConnectionWindow.class.getDeclaredField("connection");
        field.setAccessible(true);
        SwingUtilities.invokeAndWait(() -> {
            try {
                ((ServerConnection) field.get(window)).close();
            } catch (IllegalAccessException e) {
                throw new AssertionError(e);
            }
        });
    }

    private static void checkStart(ConnectionWindow first, ConnectionWindow second) throws Exception {
        for (String digit : new String[] {"3", "2", "1"}) {
            waitFor(() -> bothShow(first, second, digit) && bothShow(first, second, "남은 시간 · 03:00"),
                    "두 창에서 시작 카운트다운 " + digit);
        }
        waitFor(() -> bothHide(first, second, "1"), "시작 대기 종료");
    }

    private static void checkGameplay(PacmanServer server, ConnectionWindow first, ConnectionWindow second) throws Exception {
        GameUiScenario.clearPowerItems(server);
        JComponent[] boards = new JComponent[2];
        int[] colors = new int[2];
        SwingUtilities.invokeAndWait(() -> {
            KeyStroke left = KeyStroke.getKeyStroke("LEFT");
            boards[0] = NetworkGameplayTests.findBinding(first.getContentPane(), left);
            boards[1] = NetworkGameplayTests.findBinding(second.getContentPane(), left);
            for (JComponent board : boards) {
                check(board != null, "each client shows the gameplay board");
                board.setSize(board.getPreferredSize());
            }
        });

        // Center pixels at the original map's spawn tiles (26,45) and (26,21).
        int centerX = 26 * 8 + 16, pacmanY = 45 * 8 + 16, ghostY = 21 * 8 + 16;
        waitFor(() -> {
            colors[0] = NetworkGameplayTests.pixel(boards[0], centerX, pacmanY);
            colors[1] = NetworkGameplayTests.pixel(boards[1], centerX, ghostY);
            return (colors[0] & 0x00ff0000) > 0x00d00000 && (colors[1] & 0x00ff0000) > 0x00d00000
                    && colors[0] != colors[1];
        }, "both clients receive the initial server positions");

        expectLabel(first, "남은 먹이 · 180/180");
        SwingUtilities.invokeAndWait(() -> check(label(second, "남은 먹이 · 180/180") == null, "유령 먹이 개수 숨김"));
        int leftOfPacman = centerX - 18;
        int rightOfGhost = centerX + 18;
        // The leftward route crosses the pellet at (24,46).
        int pelletX = 24 * 8 + 10, pelletY = 46 * 8 + 10;
        int background = boards[0].getBackground().getRGB();
        SwingUtilities.invokeAndWait(() -> {
            int pelletColor = NetworkGameplayTests.pixel(boards[0], pelletX, pelletY);
            check(pelletColor != background && matchesBoth(boards, pelletX, pelletY, pelletColor),
                    "both clients initially see the pellet");
        });
        SwingUtilities.invokeAndWait(() -> NetworkGameplayTests.press(boards[0], "LEFT"));
        waitFor(() -> NetworkGameplayTests.pixel(boards[0], leftOfPacman, pacmanY) == colors[0]
                && NetworkGameplayTests.pixel(boards[1], centerX, ghostY) == colors[1]
                && NetworkGameplayTests.pixel(boards[1], leftOfPacman, pacmanY) != colors[0],
                "self moves while the distant opponent stays hidden");

        SwingUtilities.invokeAndWait(() -> NetworkGameplayTests.press(boards[1], "RIGHT"));
        waitFor(() -> NetworkGameplayTests.pixel(boards[1], rightOfGhost, ghostY) == colors[1]
                && NetworkGameplayTests.pixel(boards[0], rightOfGhost, ghostY) != colors[1], "Ghost moves only in its own distant view");
        waitFor(() -> NetworkGameplayTests.pixel(boards[0], pelletX, pelletY) == background
                && NetworkGameplayTests.pixel(boards[1], pelletX, pelletY) != background,
                "Pacman sees collected food while the distant Ghost retains its last view");

        SwingUtilities.invokeAndWait(() -> check(label(first, "남은 먹이 · 180/180") == null,
                "일반 먹이를 먹은 뒤 남은 개수 감소"));
        GameUiScenario.placeAtDetectionDistance(server, 10);
        waitFor(() -> matchesBoth(boards, centerX + 80, pacmanY, colors[1])
                && matchesBoth(boards, centerX, pacmanY, colors[0]), "both clients reveal opponents at ten tiles");
        GameUiScenario.placeAtDetectionDistance(server, 11);
        waitFor(() -> NetworkGameplayTests.pixel(boards[0], centerX + 80, pacmanY) != colors[1]
                && NetworkGameplayTests.pixel(boards[1], centerX, pacmanY) != colors[0], "leaving range clears previous opponent pixels");

        GameUiScenario.placePlayersInContact(server);
        waitFor(() -> bothShow(first, second, "팩맨 재배치 대기 중") && label(first, "팩맨 목숨 · 1") != null
                && label(second, "팩맨 목숨 · 1") == null
                && NetworkGameplayTests.pixel(boards[0], centerX, pacmanY) == colors[0]
                && NetworkGameplayTests.pixel(boards[1], centerX, ghostY) == colors[1], "respawn preserves self and hides distant Pacman data");
        waitFor(() -> bothShow(first, second, "3"), "두 맵의 카운트다운 3");
        SwingUtilities.invokeAndWait(() -> {
            for (JComponent board : boards) {
                board.doLayout();
                JLabel countdown = find(board, JLabel.class, "3");
                check(countdown != null && Math.abs(countdown.getX() + countdown.getWidth() / 2
                        - board.getWidth() / 2) <= 1 && Math.abs(countdown.getY() + countdown.getHeight() / 2
                        - board.getHeight() / 2) <= 1, "숫자는 게임 보드 중앙에 표시");
            }
        });
        SwingUtilities.invokeAndWait(() -> {
            NetworkGameplayTests.press(boards[0], "LEFT");
            NetworkGameplayTests.press(boards[1], "RIGHT");
        });
        waitFor(() -> bothShow(first, second, "2"), "두 맵의 카운트다운 2");
        waitFor(() -> bothShow(first, second, "1"), "두 맵의 카운트다운 1");
        SwingUtilities.invokeAndWait(() -> check(
                NetworkGameplayTests.pixel(boards[0], centerX, pacmanY) == colors[0]
                        && NetworkGameplayTests.pixel(boards[1], centerX, ghostY) == colors[1],
                "대기 중 누른 방향키로 움직이지 않음"));
        waitFor(() -> bothHide(first, second, "1")
                && bothHide(first, second, "팩맨 재배치 대기 중"), "재배치 종료와 함께 두 카운트다운 사라짐");
        SwingUtilities.invokeAndWait(() -> {
            NetworkGameplayTests.press(boards[0], "LEFT");
            NetworkGameplayTests.press(boards[1], "RIGHT");
        });
        waitFor(() -> NetworkGameplayTests.pixel(boards[0], leftOfPacman, pacmanY) == colors[0]
                && NetworkGameplayTests.pixel(boards[1], rightOfGhost, ghostY) == colors[1],
                "카운트다운이 끝나면 두 클라이언트 모두 새 방향 입력으로 이동");
        System.out.println("PASS / 두 창에서 재배치 3 → 2 → 1 표시, 대기 중 입력 차단, 이동 재개");

        GameUiScenario.placePacmanByPowerItem(server);
        waitFor(() -> label(first, "파워 · 5초") != null && label(second, "파워 · 5초") == null, "only visible Pacman data includes power");
        GameUiScenario.placePlayersInContact(server);
        waitFor(() -> label(second, "유령 복귀 대기 중") != null && label(first, "유령 복귀 대기 중") == null
                && label(first, "팩맨 목숨 · 1") != null
                && NetworkGameplayTests.pixel(boards[1], centerX, ghostY) == colors[1], "only Ghost sees its distant return state");
        SwingUtilities.invokeAndWait(() -> check(bothHide(first, second, "3")
                && bothHide(first, second, "2") && bothHide(first, second, "1"),
                "유령만 복귀할 때 양측 재배치 카운트다운을 띄우지 않음"));
        waitFor(() -> bothHide(first, second, "유령 복귀 대기 중"), "both clients clear the return notice");
        waitFor(() -> label(first, "파워 · 없음") != null && label(second, "파워 · 없음") == null, "hidden Pacman data remains absent after power expires");
    }

    private static void checkRoundResults(PacmanServer server, ConnectionWindow first, ConnectionWindow second)
            throws Exception {
        String[] reasons = {"ALL_PELLETS", "NO_LIVES", "TIMEOUT"};
        String[] labels = {"일반 먹이 수집 완료", "팩맨 목숨 소진", "시간 초과"};
        String[] firstScores = {"나  1 : 0  상대", "나  2 : 0  상대", "나  2 : 1  상대"};
        String[] secondScores = {"나  0 : 1  상대", "나  0 : 2  상대", "나  1 : 2  상대"};
        for (int i = 0; i < reasons.length; i++) {
            long round = i + 1;
            String firstResult = i < 2 ? "승리" : "패배";
            String secondResult = i < 2 ? "패배" : "승리";
            String reasonLabel = "종료 사유 · " + labels[i];
            JComponent[] boards = new JComponent[2];
            KeyStroke up = KeyStroke.getKeyStroke("UP");
            SwingUtilities.invokeAndWait(() -> {
                boards[0] = NetworkGameplayTests.findBinding(first.getContentPane(), up);
                boards[1] = NetworkGameplayTests.findBinding(second.getContentPane(), up);
                check(boards[0] != null && boards[1] != null, "두 게임 화면이 열림");
            });

            String firstScore = firstScores[i];
            String secondScore = secondScores[i];
            GameUiScenario.finishRound(server, reasons[i]);
            waitFor(() -> bothShow(first, second, reasonLabel), "양쪽에 동일한 종료 사유 표시");
            SwingUtilities.invokeAndWait(() -> {
                check(label(first, firstResult) != null && label(second, secondResult) != null, "역할별 승리와 패배");
                check(NetworkGameplayTests.findBinding(first.getContentPane(), up) == null
                        && NetworkGameplayTests.findBinding(second.getContentPane(), up) == null, "결과 화면에서 방향키 비활성화");
                String repeated = "{\"type\":\"ROUND_RESULT\",\"roundId\":" + round
                        + ",\"winner\":\"GHOST\",\"reason\":\"DUPLICATE\"}";
                for (JComponent board : boards) {
                    LobbyPanel lobby = (LobbyPanel) SwingUtilities.getAncestorOfClass(LobbyPanel.class, board);
                    lobby.receive(ServerJson.parse(repeated));
                }
                check(label(first, firstScore) != null && label(second, secondScore) != null,
                        "중복 결과에도 양쪽 전적이 한 번만 누적됨");
                check(label(first, round % 2 == 1 ? "다음 역할 · 유령" : "다음 역할 · 팩맨") != null,
                        "결과 화면에서 다음 역할 안내");
                check(bothShow(first, second, reasonLabel)
                        && label(first, firstResult) != null && label(second, secondResult) != null, "중복 결과가 화면을 바꾸지 않음");
            });

            if (i < reasons.length - 1) {
                checkRematch(first, second, round + 1, boards);
            }
        }
        System.out.println("PASS / 두 Swing 창에서 먹이 완료·목숨 소진·시간 초과, 승패, 입력 차단, 중복 결과");
    }

    private static void checkRematch(ConnectionWindow first, ConnectionWindow second, long round,
            JComponent[] boards) throws Exception {
        String firstRole = round % 2 == 0 ? "유령" : "팩맨";
        String secondRole = round % 2 == 0 ? "팩맨" : "유령";
        waitFor(() -> bothShow(first, second, "재대결 대기실")
                && enabled(first, "재대결 준비") && enabled(second, "재대결 준비"), "재대결 대기실 전환");
        expectLabel(first, "나 · " + firstRole + " · 준비 전");
        expectLabel(first, "상대 · " + secondRole + " · 준비 전");
        expectLabel(second, "나 · " + secondRole + " · 준비 전");
        expectLabel(second, "상대 · " + firstRole + " · 준비 전");

        SwingUtilities.invokeAndWait(() -> {
            check(label(first, "역할 교대 완료") != null, "역할 교대 안내");
            checkLobbySize(first, "재대결 준비");
            JButton ready = button(first, "재대결 준비");
            check(ready.getActionListeners().length == 1, "재대결 준비 이벤트 한 번 등록");
            ready.doClick(0);
            ready.doClick(0);
            check(!ready.isEnabled(), "응답 전 중복 준비 클릭 차단");
        });
        expectLabel(first, "나 · " + firstRole + " · 준비 완료");
        expectLabel(second, "상대 · " + firstRole + " · 준비 완료");
        SwingUtilities.invokeAndWait(() -> {
            check(bothShow(first, second, "재대결 대기실"), "한 명만 준비하면 두 창 모두 대기");
            check(!button(first, "재대결 준비").isEnabled(), "준비 완료 후 클릭 차단");
        });

        click(second, "재대결 준비");
        waitFor(() -> bothShow(first, second, round + "라운드"), "서버가 안내한 다음 라운드 시작");
        expectLabel(first, "내 역할 · " + firstRole);
        expectLabel(second, "내 역할 · " + secondRole);
        ConnectionWindow pacman = round % 2 == 0 ? second : first;
        checkStart(first, second);
        expectLabel(pacman, "남은 먹이 · 180/180");
        waitFor(() -> label(pacman, "팩맨 목숨 · 2") != null
                && bothShow(first, second, "남은 시간 · 03:00"), "목숨과 시간 초기화");
        SwingUtilities.invokeAndWait(() -> {
            KeyStroke up = KeyStroke.getKeyStroke("UP");
            check(NetworkGameplayTests.findBinding(first.getContentPane(), up) == boards[0]
                    && NetworkGameplayTests.findBinding(second.getContentPane(), up) == boards[1],
                    "기존 게임 보드와 방향키 바인딩 재사용");
            for (JComponent board : boards) {
                board.setSize(board.getPreferredSize());
                check(board.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).size() == 4
                        && board.getActionMap().size() == 4, "방향키별 입력 이벤트 한 번 등록");
            }
            int x = 26 * 8 + 16;
            int firstY = (round % 2 == 0 ? 21 : 45) * 8 + 16;
            int secondY = (round % 2 == 0 ? 45 : 21) * 8 + 16;
            check((NetworkGameplayTests.pixel(boards[0], x, firstY) & 0x00ff0000) > 0x00d00000
                    && (NetworkGameplayTests.pixel(boards[1], x, secondY) & 0x00ff0000) > 0x00d00000,
                    "양쪽 캐릭터를 교대된 시작 위치에 표시");
            int pelletX = 24 * 8 + 10, pelletY = 46 * 8 + 10;
            int pelletColor = NetworkGameplayTests.pixel(boards[0], pelletX, pelletY);
            check(pelletColor != boards[0].getBackground().getRGB()
                    && matchesBoth(boards, pelletX, pelletY, pelletColor), "양쪽 먹이 초기화");
            check(bothHide(first, second, (round - 1) + "라운드 결과"), "이전 결과 화면 숨김");
        });
        System.out.println("PASS / " + round + "라운드 재대결: 역할 교대, 양측 준비, 이벤트, 위치·먹이·목숨·시간 초기화");
    }

    private static boolean bothShow(ConnectionWindow first, ConnectionWindow second, String text) {
        return label(first, text) != null && label(second, text) != null;
    }

    private static boolean bothHide(ConnectionWindow first, ConnectionWindow second, String text) {
        return label(first, text) == null && label(second, text) == null;
    }

    private static boolean matchesBoth(JComponent[] boards, int x, int y, int color) {
        return NetworkGameplayTests.pixel(boards[0], x, y) == color
                && NetworkGameplayTests.pixel(boards[1], x, y) == color;
    }

    private static void checkLobbySize(ConnectionWindow window, String readyText) {
        java.awt.Dimension original = window.getSize();
        for (int[] size : new int[][] {{480, 400}, {640, 480}, {720, 820}}) {
            window.setSize(size[0], size[1]);
            window.validate();
            for (String text : new String[] {"팩맨 선택", "유령 선택", readyText, "연결 해제", "소리 끄기"}) {
                JButton control = button(window, text);
                check(control != null && control.getVisibleRect().height >= control.getPreferredSize().height
                        && control.getVisibleRect().width >= control.getPreferredSize().width,
                        size[0] + "x" + size[1] + " 버튼 잘림 / " + text);
            }
        }
        window.setSize(original);
        window.validate();
    }

    private static void click(ConnectionWindow window, String text) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JButton button = button(window, text);
            check(button != null && button.isEnabled(), "클릭 가능한 버튼: " + text);
            button.doClick(0);
        });
    }

    private static void expectLabel(ConnectionWindow window, String text) throws Exception {
        waitFor(() -> label(window, text) != null, text);
    }

    private static void waitFor(BooleanSupplier condition, String description) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        AtomicBoolean found = new AtomicBoolean();
        while (System.nanoTime() < deadline) {
            SwingUtilities.invokeAndWait(() -> found.set(condition.getAsBoolean()));
            if (found.get()) return;
            Thread.sleep(20);
        }
        throw new AssertionError("화면 확인 실패: " + description);
    }

    private static boolean enabled(ConnectionWindow window, String text) {
        JButton button = button(window, text);
        return button != null && button.isEnabled();
    }

    private static JButton button(ConnectionWindow window, String text) {
        return find(window.getContentPane(), JButton.class, text);
    }

    private static String label(ConnectionWindow window, String text) {
        JLabel label = find(window.getContentPane(), JLabel.class, text);
        return label == null ? null : label.getText();
    }

    private static <T extends Component> T find(Container parent, Class<T> type, String text) {
        for (Component component : parent.getComponents()) {
            if (!component.isVisible()) continue;
            if (type.isInstance(component)) {
                String value;
                if (component instanceof JButton) value = ((JButton) component).getText();
                else if (component instanceof JLabel) value = ((JLabel) component).getText();
                else value = ((JTextField) component).getText();
                if (text.equals(value)) return type.cast(component);
            }
            if (component instanceof Container) {
                T match = find((Container) component, type, text);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
