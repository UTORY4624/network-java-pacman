package pacman.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.GridLayout;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

final class LobbyPanel extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final String LOBBY = "LOBBY";
    private static final String PLAYING = "PLAYING";
    private static final String RESULT = "RESULT";

    private final CardLayout cards = new CardLayout();
    private final JPanel screens = new JPanel(cards);
    private final JLabel lobbyTitle = new JLabel("역할 선택과 준비");
    private final JLabel self = new JLabel("나 · 역할 미선택");
    private final JLabel opponent = new JLabel("상대 · 접속 대기");
    private final JLabel notice = new JLabel("대기실 불러오는 중...");
    private final JLabel gameTitle = new JLabel();
    private final JLabel gameRole = new JLabel();
    private final NetworkGamePanel board;
    private final JPanel actions = ArcadeTheme.plain(new BorderLayout(12, 0));
    private final Consumer<String> play;
    private final JPanel result = ArcadeTheme.plain(new GridBagLayout());
    private final JLabel resultRound = ArcadeTheme.label("", 16, ArcadeTheme.CYAN);
    private final JLabel resultTitle = ArcadeTheme.label("", 48, ArcadeTheme.YELLOW);
    private final JLabel resultReason = ArcadeTheme.label("", 16, ArcadeTheme.TEXT);
    private final JLabel score = ArcadeTheme.label("", 24, ArcadeTheme.TEXT);
    private final JLabel nextRole = ArcadeTheme.label("", 16, ArcadeTheme.MUTED);
    private final JButton pacman = new JButton("팩맨 선택");
    private final JButton ghost = new JButton("유령 선택");
    private final JButton ready = new JButton("준비");
    private final long playerId;
    private Long opponentId;
    private String role;
    private boolean readyConfirmed;
    private String pendingRole;
    private boolean readyPending;
    private boolean firstLobby = true;
    private boolean inLobby;
    private boolean rematch;
    private boolean supportsReady;

    LobbyPanel(long playerId, Consumer<String> send, Runnable disconnect) {
        this(playerId, send, disconnect, name -> {});
    }

    LobbyPanel(long playerId, Consumer<String> send, Runnable disconnect, Consumer<String> play) {
        super(new BorderLayout(0, 14));
        this.play = play;
        setBackground(ArcadeTheme.BG);
        this.playerId = playerId;
        board = new NetworkGamePanel(playerId, send, play);
        setBorder(BorderFactory.createEmptyBorder(14, 24, 14, 24));

        JPanel hero = ArcadeTheme.hero();
        JPanel lobby = new JPanel(new BorderLayout(0, 12)) {
            @Override public void doLayout() {
                hero.setVisible(getHeight() >= 500);
                super.doLayout();
            }
        };
        lobby.setOpaque(false);
        JPanel headingCopy = ArcadeTheme.plain(new BorderLayout(0, 14));
        headingCopy.add(hero, BorderLayout.NORTH);
        lobbyTitle.setFont(new java.awt.Font(java.awt.Font.DIALOG, java.awt.Font.BOLD, 18));
        lobbyTitle.setForeground(ArcadeTheme.TEXT);
        headingCopy.add(lobbyTitle, BorderLayout.SOUTH);
        lobby.add(headingCopy, BorderLayout.NORTH);
        JPanel choices = ArcadeTheme.plain(new GridLayout(1, 2, 18, 0));
        choices.add(ArcadeTheme.roleCard(pacman, false));
        choices.add(ArcadeTheme.roleCard(ghost, true));
        lobby.add(choices, BorderLayout.CENTER);
        JPanel players = ArcadeTheme.plain(new BorderLayout(0, 8));
        self.setForeground(ArcadeTheme.YELLOW);
        opponent.setForeground(ArcadeTheme.CYAN);
        players.add(self, BorderLayout.NORTH);
        players.add(opponent, BorderLayout.CENTER);
        ArcadeTheme.button(ready, ArcadeTheme.CYAN);
        players.add(ready, BorderLayout.SOUTH);
        lobby.add(players, BorderLayout.SOUTH);
        screens.add(lobby, LOBBY);

        JPanel game = new JPanel(new BorderLayout(0, 8));
        JPanel labels = new JPanel(new GridLayout(0, 1, 0, 4));
        labels.add(gameTitle);
        labels.add(gameRole);
        JPanel heading = new JPanel(new BorderLayout(0, 4));
        heading.add(labels, BorderLayout.NORTH);
        heading.add(board.statusPanel(), BorderLayout.CENTER);
        game.add(heading, BorderLayout.NORTH);
        game.add(board, BorderLayout.CENTER);
        screens.add(game, PLAYING);

        JPanel resultLabels = ArcadeTheme.plain(new GridBagLayout());
        GridBagConstraints row = new GridBagConstraints();
        row.gridx = 0;
        row.insets = new Insets(5, 0, 5, 0);
        for (JLabel label : new JLabel[] {resultRound, resultTitle, resultReason, score, nextRole}) {
            resultLabels.add(label, row);
        }
        result.add(resultLabels);
        screens.add(result, RESULT);
        screens.setOpaque(false);
        ArcadeTheme.style(game);
        gameTitle.setFont(new java.awt.Font(java.awt.Font.DIALOG, java.awt.Font.BOLD, 22));
        gameTitle.setForeground(ArcadeTheme.YELLOW);
        add(screens, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.setOpaque(false);
        notice.setForeground(ArcadeTheme.CYAN);
        footer.add(notice, BorderLayout.CENTER);
        JButton leave = new JButton("연결 해제");
        ArcadeTheme.button(leave, ArcadeTheme.MUTED);
        leave.addActionListener(event -> disconnect.run());
        actions.add(leave, BorderLayout.CENTER);
        footer.add(actions, BorderLayout.SOUTH);
        add(footer, BorderLayout.SOUTH);

        pacman.addActionListener(event -> selectRole("PACMAN", send));
        ghost.addActionListener(event -> selectRole("GHOST", send));
        ready.addActionListener(event -> {
            play.accept("click");
            readyPending = true;
            notice.setText("준비 요청 중...");
            updateButtons();
            send.accept("READY");
        });
        updateButtons();
    }

    void addSoundButton(JButton button) {
        actions.add(button, BorderLayout.EAST);
    }

    void receive(Map<String, Object> message) {
        Object type = message.get("type");
        if ("LOBBY".equals(type)) {
            if (!message.containsKey("phase") || LOBBY.equals(message.get("phase"))) {
                updateLobby(message.get("players"));
            }
        } else if ("GAME_START".equals(type)) {
            startGame(message);
        } else if ("GAME_STATE".equals(type)) {
            board.receive(message);
        } else if ("ROUND_RESULT".equals(type)) {
            showResult(message);
        } else if ("PLAYER_LEFT".equals(type)) {
            if (opponentId == null || !opponentId.equals(message.get("playerId"))) return;
            opponentId = null;
            close();
            rematch = false;
            opponent.setText("상대 · 접속 대기");
            Object reason = message.get("reason");
            if ("QUIT".equals(reason)) {
                notice.setText("상대방이 퇴장했습니다.");
            } else if (reason == null) {
                notice.setText("상대방이 연결을 종료했습니다.");
            } else {
                notice.setText("상대방과의 연결이 끊어졌습니다.");
            }
            self.setText(playerLabel("나", role, false));
            cards.show(screens, LOBBY);
            updateButtons();
        } else if ("ERROR".equals(type)) {
            pendingRole = null;
            readyPending = false;
            notice.setText("ROLE_TAKEN".equals(message.get("code"))
                    ? "상대방이 이미 선택한 역할입니다."
                    : "요청을 처리할 수 없습니다.");
            updateButtons();
        }
    }

    void close() {
        board.clear();
        resultTitle.setText("");
        resultReason.setText("");
        readyConfirmed = false;
        pendingRole = null;
        readyPending = false;
        inLobby = false;
        updateButtons();
    }

    private void selectRole(String selected, Consumer<String> send) {
        play.accept("click");
        pendingRole = selected;
        notice.setText("역할 선택 중...");
        updateButtons();
        send.accept("ROLE " + selected);
    }

    private void updateLobby(Object players) {
        if (!(players instanceof List<?>)) return;
        Map<?, ?> me = null;
        Map<?, ?> other = null;
        for (Object item : (List<?>) players) {
            if (!(item instanceof Map<?, ?>)) continue;
            Map<?, ?> player = (Map<?, ?>) item;
            if (Long.valueOf(playerId).equals(player.get("id"))) me = player;
            else other = player;
        }
        if (me == null) return;

        Object otherId = other == null ? null : other.get("id");
        // 첫 접속이나 빈자리에 새 상대가 들어왔을 때만 이전 안내를 지운다.
        boolean joined = opponentId == null && otherId != null;
        if (firstLobby || (joined && pendingRole == null && !readyPending)) {
            notice.setText(" ");
            firstLobby = false;
        }
        opponentId = otherId instanceof Long ? (Long) otherId : null;
        role = roleOf(me);
        supportsReady = me.get("ready") instanceof Boolean;
        readyConfirmed = Boolean.TRUE.equals(me.get("ready"));
        self.setText(playerLabel("나", role, readyConfirmed));
        opponent.setText(other == null ? "상대 · 접속 대기"
                : playerLabel("상대", roleOf(other), Boolean.TRUE.equals(other.get("ready"))));

        if (role != null && role.equals(pendingRole)) {
            pendingRole = null;
            notice.setText(supportsReady ? "준비 대기 중" : "서버에서 준비 기능을 지원하지 않습니다.");
        }
        if (readyConfirmed && readyPending) {
            readyPending = false;
            notice.setText("상대방 준비 대기 중");
        }
        if (result.isVisible()) {
            rematch = true;
            resultTitle.setText("");
            resultReason.setText("");
            notice.setText("역할 교대 완료");
        }
        board.clear();
        inLobby = true;
        cards.show(screens, LOBBY);
        updateButtons();
    }

    private void startGame(Map<String, Object> message) {
        if (!(message.get("roundId") instanceof Long)) return;
        board.start((Long) message.get("roundId"));
        rematch = false;
        inLobby = false;
        pendingRole = null;
        readyPending = false;
        updateButtons();
        gameTitle.setText(message.get("roundId") + "라운드");
        gameRole.setText("내 역할 · " + roleLabel(role));
        notice.setText("조작 방법 · 방향키로 이동");
        cards.show(screens, PLAYING);
    }

    private void showResult(Map<String, Object> message) {
        // 현재 라운드만 한 번 종료하고, 뒤늦은 상태나 입력을 받지 않게 한다.
        if (!board.finish(message.get("roundId"))) return;
        Object winner = message.get("winner");
        if (role == null || (!"PACMAN".equals(winner) && !"GHOST".equals(winner))) return;

        boolean won = role.equals(winner);
        play.accept(won ? "win" : "lose");
        boolean isPacman = "PACMAN".equals(role);
        resultRound.setText(message.get("roundId") + "라운드 결과");
        resultTitle.setText(won ? "승리" : "패배");
        resultTitle.setForeground(won ? ArcadeTheme.YELLOW : ArcadeTheme.PINK);
        Object mine = message.get(isPacman ? "pacmanWins" : "ghostWins");
        Object theirs = message.get(isPacman ? "ghostWins" : "pacmanWins");
        if (mine instanceof Long && theirs instanceof Long) {
            score.setText("나  " + mine + " : " + theirs + "  상대");
        } else {
            score.setText("");
        }
        nextRole.setText("다음 역할 · " + (isPacman ? "유령" : "팩맨"));
        resultReason.setText("종료 사유 · " + resultReasonLabel(message.get("reason")));
        notice.setText("잠시 후 재대결 대기실로 이동합니다.");
        cards.show(screens, RESULT);
    }

    private static String resultReasonLabel(Object reason) {
        if ("ALL_PELLETS".equals(reason)) return "일반 먹이 수집 완료";
        if ("NO_LIVES".equals(reason)) return "팩맨 목숨 소진";
        if ("TIMEOUT".equals(reason)) return "시간 초과";
        return "알 수 없음";
    }

    private void updateButtons() {
        lobbyTitle.setText(rematch ? "재대결 대기실" : "역할 선택과 준비");
        ready.setText(rematch ? "재대결 준비" : "준비");
        pacman.putClientProperty("chosen", "PACMAN".equals(role));
        ghost.putClientProperty("chosen", "GHOST".equals(role));
        pacman.repaint();
        ghost.repaint();
        boolean canAct = inLobby && pendingRole == null && !readyPending;
        pacman.setEnabled(canAct && !rematch && !"PACMAN".equals(role));
        ghost.setEnabled(canAct && !rematch && !"GHOST".equals(role));
        ready.setEnabled(canAct && supportsReady && role != null && !readyConfirmed);
    }

    private static String roleOf(Map<?, ?> player) {
        Object value = player.get("role");
        return "PACMAN".equals(value) ? "PACMAN" : "GHOST".equals(value) ? "GHOST" : null;
    }

    private static String playerLabel(String who, String role, boolean ready) {
        return who + " · " + roleLabel(role) + " · " + (ready ? "준비 완료" : "준비 전");
    }

    private static String roleLabel(String role) {
        if ("PACMAN".equals(role)) return "팩맨";
        if ("GHOST".equals(role)) return "유령";
        return "역할 미선택";
    }
}
