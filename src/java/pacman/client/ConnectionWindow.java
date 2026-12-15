package pacman.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public class ConnectionWindow extends JFrame {
    private static final long serialVersionUID = 1L;
    private final JTextField hostField = inputField("127.0.0.1");
    private final JTextField portField = inputField("5555");
    private final JButton connectButton = new JButton("접속하기");
    private final SoundManager sound = new SoundManager();
    private final JButton soundButton = new JButton("소리 끄기");
    private final JPanel connectActions = ArcadeTheme.plain(new BorderLayout(12, 0));
    private final JLabel statusLabel = new JLabel("서버 PC의 IP 주소 입력");
    private final CardLayout cards = new CardLayout();
    private final JPanel screens = new JPanel(cards);
    private ServerConnection connection;
    private LobbyPanel lobby;

    public ConnectionWindow() {
        super("잡아봐 · 2인 대전");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(true);

        JPanel panel = ArcadeTheme.plain(new BorderLayout(0, 18));
        panel.setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));
        panel.add(ArcadeTheme.hero(), BorderLayout.NORTH);

        JPanel center = ArcadeTheme.plain(new BorderLayout(0, 18));
        JPanel fields = new JPanel(new GridBagLayout());
        fields.setBackground(ArcadeTheme.PANEL);
        fields.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        GridBagConstraints layout = new GridBagConstraints();
        layout.insets = new Insets(8, 0, 8, 16);
        layout.anchor = GridBagConstraints.WEST;
        layout.gridx = 0;
        layout.gridy = 0;
        fields.add(ArcadeTheme.label("서버 주소", 14, ArcadeTheme.MUTED), layout);
        layout.gridy = 1;
        fields.add(ArcadeTheme.label("포트", 14, ArcadeTheme.MUTED), layout);
        layout.gridx = 1;
        layout.gridy = 0;
        layout.weightx = 1;
        layout.fill = GridBagConstraints.HORIZONTAL;
        layout.insets = new Insets(8, 0, 8, 0);
        ArcadeTheme.style(hostField);
        ArcadeTheme.style(portField);
        fields.add(hostField, layout);
        layout.gridy = 1;
        fields.add(portField, layout);
        layout.gridy = 2;
        layout.gridx = 0;
        layout.gridwidth = 2;
        layout.insets = new Insets(20, 0, 0, 0);
        ArcadeTheme.button(connectButton, ArcadeTheme.YELLOW);
        ArcadeTheme.button(soundButton, ArcadeTheme.CYAN);
        soundButton.addActionListener(event -> {
            sound.setEnabled(!sound.isEnabled());
            soundButton.setText(sound.isEnabled() ? "소리 끄기" : "소리 켜기");
            if (sound.isEnabled()) sound.play("click");
        });
        connectActions.add(connectButton, BorderLayout.CENTER);
        connectActions.add(soundButton, BorderLayout.EAST);
        fields.add(connectActions, layout);
        center.add(ArcadeTheme.label("01  /  대전 서버에 접속", 18, ArcadeTheme.TEXT), BorderLayout.NORTH);
        center.add(fields, BorderLayout.CENTER);
        panel.add(center, BorderLayout.CENTER);
        JPanel footer = ArcadeTheme.plain(new java.awt.GridLayout(0, 1, 0, 12));
        statusLabel.setForeground(ArcadeTheme.CYAN);
        statusLabel.setFont(new Font(Font.DIALOG, Font.PLAIN, 13));
        footer.add(statusLabel);
        footer.add(ArcadeTheme.label("2 PLAYERS    /    180 SECONDS    /    ONE WINNER", 11, ArcadeTheme.MUTED));
        panel.add(footer, BorderLayout.SOUTH);
        // 창이 커져도 입력란 사이의 간격은 유지하고, 높이가 부족할 때만 스크롤한다.
        JPanel background = ArcadeTheme.backdrop(new GridBagLayout());
        GridBagConstraints form = new GridBagConstraints();
        form.weightx = 1;
        form.fill = GridBagConstraints.HORIZONTAL;
        background.add(panel, form);
        javax.swing.JScrollPane connectScroll = new javax.swing.JScrollPane(new ConnectViewport(background));
        connectScroll.setBorder(BorderFactory.createEmptyBorder());
        connectScroll.getVerticalScrollBar().setUnitIncrement(20);
        connectScroll.setPreferredSize(new java.awt.Dimension(720,
                Math.min(760, panel.getPreferredSize().height + 8)));
        screens.add(connectScroll, "connect");
        setContentPane(screens);
        getRootPane().setDefaultButton(connectButton);

        connectButton.addActionListener(event -> clickConnect());
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                disconnect();
                sound.close();
            }
        });
        pack();
        fitToScreen();
        setLocationRelativeTo(null);
    }

    private static JTextField inputField(String value) {
        return new JTextField(value, 20) {
            @Override public java.awt.Dimension getMinimumSize() {
                return new java.awt.Dimension(80, getPreferredSize().height);
            }
        };
    }

    private static final class ConnectViewport extends JPanel implements javax.swing.Scrollable {
        ConnectViewport(JPanel content) {
            super(new BorderLayout());
            add(content, BorderLayout.CENTER);
        }
        public java.awt.Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(java.awt.Rectangle r, int orientation, int direction) { return 20; }
        public int getScrollableBlockIncrement(java.awt.Rectangle r, int orientation, int direction) { return Math.max(20, r.height - 20); }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() >= getPreferredSize().height;
        }
    }

    private void fitToScreen() {
        java.awt.Rectangle bounds = getGraphicsConfiguration().getBounds();
        Insets edges = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(getGraphicsConfiguration());
        int width = Math.max(1, bounds.width - edges.left - edges.right);
        int height = Math.max(1, bounds.height - edges.top - edges.bottom);
        setMinimumSize(new java.awt.Dimension(Math.min(480, width), Math.min(400, height)));
        setSize(Math.min(getWidth(), width), Math.min(getHeight(), height));
        setLocation(bounds.x + edges.left + (width - getWidth()) / 2,
                bounds.y + edges.top + (height - getHeight()) / 2);
    }

    private void clickConnect() {
        if (connection != null) {
            disconnect();
            return;
        }

        sound.play("click");
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            statusLabel.setText("서버 주소가 필요합니다.");
            hostField.requestFocusInWindow();
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            statusLabel.setText("포트 번호는 1~65535 사이여야 합니다.");
            portField.requestFocusInWindow();
            return;
        }

        ServerConnection attempt = new ServerConnection();
        connection = attempt;
        setFieldsEnabled(false);
        connectButton.setText("접속 취소");
        statusLabel.setText("서버 접속 중...");
        attempt.connect(host, port, new ServerConnection.Listener() {
            @Override
            public void connected() {
                // 화면 변경은 Swing 화면 스레드에서 처리
                SwingUtilities.invokeLater(() -> {
                    if (connection != attempt) return;
                    connectButton.setText("연결 해제");
                    statusLabel.setText("서버 접속 완료");
                });
            }

            @Override
            public void messageReceived(Map<String, Object> message) {
                SwingUtilities.invokeLater(() -> {
                    if (connection != attempt) return;
                    if ("WELCOME".equals(message.get("type"))) {
                        showLobby((Long) message.get("playerId"), attempt);
                    } else if (lobby != null) {
                        if ("PLAYER_LEFT".equals(message.get("type"))) sound.stopAll();
                        lobby.receive(message);
                    }
                });
            }

            @Override
            public void disconnected(String message) {
                SwingUtilities.invokeLater(() -> {
                    // 취소한 접속의 응답이 새 접속 화면을 바꾸지 않게 확인
                    if (connection != attempt) return;
                    showConnect(message);
                });
            }
        });
    }

    private void disconnect() {
        if (connection != null) {
            ServerConnection previous = connection;
            connection = null;
            previous.leave();
        }
        showConnect("연결 해제 완료");
    }

    private void showLobby(long playerId, ServerConnection attempt) {
        lobby = new LobbyPanel(playerId, attempt::send, this::disconnect, sound::play);
        lobby.addSoundButton(soundButton);
        screens.add(lobby, "lobby");
        cards.show(screens, "lobby");
        getRootPane().setDefaultButton(null);
        pack();
        fitToScreen();
    }

    private void showConnect(String message) {
        connection = null;
        sound.stopAll();
        connectActions.add(soundButton, BorderLayout.EAST);
        cards.show(screens, "connect");
        if (lobby != null) {
            lobby.close();
            screens.remove(lobby);
            lobby = null;
        }
        getRootPane().setDefaultButton(connectButton);
        setFieldsEnabled(true);
        connectButton.setText("접속하기");
        statusLabel.setText(message);
    }

    private void setFieldsEnabled(boolean enabled) {
        hostField.setEnabled(enabled);
        portField.setEnabled(enabled);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // 기본 테마로도 실행할 수 있게 하기
            }
            new ConnectionWindow().setVisible(true);
        });
    }
}
