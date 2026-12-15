package pacman.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;

final class NetworkGamePanel extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int TILE_SIZE = 8;
    private static final int PLAYER_SIZE = 4 * TILE_SIZE;
    private static final Color WALL = new Color(41, 70, 157);
    private static final Color DOOR = new Color(214, 151, 194);
    private static final Color PELLET = new Color(255, 217, 178);
    private static final Color POWER_ITEM = new Color(112, 230, 224);
    private static final Color PACMAN = new Color(250, 215, 61);
    private static final Color GHOST = new Color(237, 85, 111);

    private final long playerId;
    private final Consumer<String> play;
    private int lastSeconds;
    private int ghostCaughtCount;
    private int powerPickupCount;
    private boolean secondEat;
    private final List<String[]> map = loadMap();
    private final GameStatusPanel status = new GameStatusPanel();
    private final JLabel countdown = new JLabel();
    private Long roundId;
    private long sequence;
    private boolean canMove;
    private final Motion selfMotion = new Motion();
    private final Motion opponentMotion = new Motion();
    private final javax.swing.Timer animation = new javax.swing.Timer(16, event -> repaint());
    private Player self;
    private Player opponent;
    private List<Point> pellets = Collections.emptyList();
    private List<Point> powerItems = Collections.emptyList();

    NetworkGamePanel(long playerId, Consumer<String> send, Consumer<String> play) {
        this.play = play;
        this.playerId = playerId;
        setBackground(new Color(15, 19, 35));
        setPreferredSize(map.isEmpty() ? new Dimension(448, 496)
                : new Dimension(map.get(0).length * TILE_SIZE, map.size() * TILE_SIZE));
        setLayout(new GridBagLayout());
        countdown.setFont(countdown.getFont().deriveFont(Font.BOLD, 42f));
        countdown.setForeground(PACMAN);
        countdown.setBackground(getBackground());
        countdown.setOpaque(true);
        countdown.setBorder(BorderFactory.createEmptyBorder(4, 24, 4, 24));
        countdown.setVisible(false);
        add(countdown);
        for (String direction : new String[] {"UP", "DOWN", "LEFT", "RIGHT"}) {
            String command = "MOVE " + direction;
            getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(direction), command);
            getActionMap().put(command, new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    if (canMove) send.accept(command);
                }
            });
        }
    }

    @Override public void addNotify() {
        super.addNotify();
        animation.start();
    }

    @Override public void removeNotify() {
        animation.stop();
        super.removeNotify();
    }

    JPanel statusPanel() {
        return status;
    }

    void start(long id) {
        clear();
        roundId = id;
    }

    void clear() {
        roundId = null;
        sequence = 0;
        lastSeconds = 0;
        ghostCaughtCount = 0;
        powerPickupCount = 0;
        secondEat = false;
        canMove = false;
        countdown.setVisible(false);
        selfMotion.clear(); opponentMotion.clear();
        self = null;
        opponent = null;
        pellets = Collections.emptyList();
        powerItems = Collections.emptyList();
        status.clear();
        repaint();
    }

    boolean finish(Object id) {
        if (roundId == null || !roundId.equals(id)) return false;
        roundId = null;
        canMove = false;
        countdown.setVisible(false);
        selfMotion.clear(); opponentMotion.clear();
        return true;
    }

    void receive(Map<String, Object> message) {
        if (roundId == null || !roundId.equals(message.get("roundId"))) return;
        Object receivedSequence = message.get("sequence");
        if (!(receivedSequence instanceof Long) || (Long) receivedSequence <= sequence) return;

        Object receivedSelf = message.get("self");
        if (!(receivedSelf instanceof Map<?, ?>)) return;
        Map<?, ?> selfData = (Map<?, ?>) receivedSelf;
        if (!Long.valueOf(playerId).equals(selfData.get("id"))) return;
        Player nextSelf = Player.from(selfData);
        if (nextSelf == null) return;

        sequence = (Long) receivedSequence;
        Player previousSelf = self;
        self = nextSelf;
        Object receivedOpponent = message.get("opponent");
        Map<?, ?> opponentData = receivedOpponent instanceof Map<?, ?> ? (Map<?, ?>) receivedOpponent : null;
        opponent = opponentData == null ? null : Player.from(opponentData);
        long now = System.nanoTime();
        selfMotion.update(self, now);
        opponentMotion.update(opponent, now);
        Object food = message.get("food");
        Map<?, ?> foodData = food instanceof Map<?, ?> ? (Map<?, ?>) food : Collections.emptyMap();
        int previousFood = pellets.size();
        pellets = foodPositions(foodData.get("pellets"));
        powerItems = foodPositions(foodData.get("powerItems"));
        status.update(message.get("remainingMs"), selfData, opponentData, pellets.size());
        Object seconds = null;
        if ("COUNTDOWN".equals(message.get("phase"))) {
            seconds = message.get("startSeconds");
        } else if ("RESPAWNING".equals(selfData.get("status"))) {
            seconds = message.get("respawnSeconds");
        }
        boolean showCountdown = seconds instanceof Long && (Long) seconds > 0;
        if (showCountdown) countdown.setText(seconds.toString());
        countdown.setVisible(showCountdown);
        playChanges(message, previousSelf, previousFood, showCountdown ? ((Long) seconds).intValue() : 0);
        canMove = "PLAYING".equals(message.get("phase")) && "ACTIVE".equals(selfData.get("status"))
                && !Long.valueOf(0).equals(message.get("remainingMs"))
                && !Long.valueOf(0).equals(selfData.get("lives"))
                && (opponentData == null || !Long.valueOf(0).equals(opponentData.get("lives")));
        repaint();
    }

    // 같은 상태가 여러 번 도착해도 값이 바뀐 순간에만 재생한다.
    private void playChanges(Map<String, Object> message, Player previous, int previousFood, int seconds) {
        if ("RESULT".equals(message.get("phase"))) return; // 마지막 판정은 승패음으로 알린다.

        if (seconds != lastSeconds) {
            if (lastSeconds == 0 && "RESPAWNING".equals(self.status)) play.accept("pacman_caught");
            play.accept(seconds > 0 ? "countdown" : "start");
            lastSeconds = seconds;
        }

        int caught = count(message.get("ghostCaughtCount"));
        if (caught > ghostCaughtCount) play.accept("ghost_caught");
        ghostCaughtCount = caught;

        // 유령 화면의 먹이는 가까워질 때도 줄어든다. 팩맨의 화면에서만 소리를 낸다.
        if (!PACMAN.equals(self.color)) return;
        int pickups = count(message.get("powerPickupCount"));
        if (pickups > powerPickupCount) {
            play.accept("power");
        } else if (previous != null && previous.powered && !self.powered) {
            play.accept("power_end");
        }
        powerPickupCount = pickups;

        if (pellets.size() < previousFood) {
            play.accept(secondEat ? "eat2" : "eat1");
            secondEat = !secondEat;
        }
    }

    private static int count(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (map.isEmpty()) {
            graphics.setColor(Color.WHITE);
            graphics.drawString("맵 파일을 찾을 수 없습니다.", 12, 20);
            return;
        }

        Dimension board = getPreferredSize();
        double scale = Math.min((double) getWidth() / board.width, (double) getHeight() / board.height);
        Graphics2D g = (Graphics2D) graphics.create();
        g.translate((getWidth() - board.width * scale) / 2, (getHeight() - board.height * scale) / 2);
        g.scale(scale, scale);
        for (int y = 0; y < map.size(); y++) {
            String[] row = map.get(y);
            for (int x = 0; x < row.length; x++) {
                if ("x".equals(row[x])) {
                    g.setColor(WALL);
                    g.fillRect(x * TILE_SIZE, y * TILE_SIZE, TILE_SIZE, TILE_SIZE);
                } else if ("-".equals(row[x])) {
                    g.setColor(DOOR);
                    g.fillRect(x * TILE_SIZE, y * TILE_SIZE + 3, TILE_SIZE, 2);
                }
            }
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        drawFood(g, pellets, TILE_SIZE, 4, PELLET);

        drawPlayer(g, opponent, opponentMotion, false);
        drawPlayer(g, self, selfMotion, true);
        g.dispose();
    }

    private void drawPlayer(Graphics2D g, Player current, Motion motion, boolean isSelf) {
        if (current == null) return;
        Graphics2D p = (Graphics2D) g.create();
        if (isShowing()) {
            long now = System.nanoTime();
            p.translate(motion.x(now) - current.x, motion.y(now) - current.y);
        }
        current.draw(p, isSelf);
        p.dispose();
    }

    // Retarget from the displayed position, not the previous destination.
    // Duplicate snapshots must not restart an in-flight animation.
    private static final class Motion {
        private Player target;
        private double shownX, shownY;
        private long lastTime;
        private final java.util.ArrayDeque<Point> route = new java.util.ArrayDeque<>();
        void clear() { target = null; route.clear(); }
        double x(long now) { advance(now); return shownX; }
        double y(long now) { advance(now); return shownY; }

        private void advance(long now) {
            if (target == null) return;
            double budget = Math.max(0, now - lastTime) / 1000000000.0
                    * (GHOST.equals(target.color) ? 92.0 : 80.0);
            lastTime = Math.max(lastTime, now);
            while (!route.isEmpty()) {
                Point p = route.peek();
                double dx = p.x - shownX, dy = p.y - shownY;
                double distance = Math.abs(dx) + Math.abs(dy);
                if (distance <= budget) {
                    shownX = p.x; shownY = p.y;
                    budget -= distance;
                    route.remove();
                } else {
                    if (distance > 0) {
                        shownX += dx / distance * budget;
                        shownY += dy / distance * budget;
                    }
                    break;
                }
            }
        }

        void update(Player next, long now) {
            if (next == null) { clear(); return; }
            advance(now);
            boolean active = target != null && "ACTIVE".equals(next.status)
                    && "ACTIVE".equals(target.status);
            int dx = target == null ? 0 : next.x - target.x;
            int dy = target == null ? 0 : next.y - target.y;
            if (active && dx == 0 && dy == 0) { target = next; return; }
            // Two cells can arrive in a 100ms snapshot at the Ghost's 11.5 cells/sec.
            // Preserve prior corner waypoints; never interpolate an unknown diagonal.
            boolean continuous = active && (dx == 0 || dy == 0)
                    && Math.abs(dx) + Math.abs(dy) <= 2 * TILE_SIZE;
            if (continuous && route.size() < 4) {
                route.add(new Point(next.x, next.y));
            } else {
                route.clear();
                shownX = next.x; shownY = next.y;
            }
            target = next;
            lastTime = now;
        }
    }

    private List<Point> foodPositions(Object value) {
        if (!(value instanceof List<?>) || map.isEmpty()) return Collections.emptyList();
        List<Point> positions = new ArrayList<>();
        for (Object entry : (List<?>) value) {
            if (!(entry instanceof List<?>)) continue;
            List<?> pair = (List<?>) entry;
            if (pair.size() != 2 || !(pair.get(0) instanceof Long) || !(pair.get(1) instanceof Long)) continue;
            long x = (Long) pair.get(0), y = (Long) pair.get(1);
            if (y >= 0 && y < map.size() && x >= 0 && x < map.get((int) y).length) {
                positions.add(new Point((int) x * TILE_SIZE, (int) y * TILE_SIZE));
            }
        }
        return positions;
    }

    private static void drawFood(Graphics2D graphics, List<Point> positions, int offset, int size, Color color) {
        graphics.setColor(color);
        for (Point position : positions) {
            graphics.fillOval(position.x + offset, position.y + offset, size, size);
        }
    }

    private static List<String[]> loadMap() {
        InputStream input = NetworkGamePanel.class.getResourceAsStream("/level/level.csv");
        if (input == null) return Collections.emptyList();
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) rows.add(line.split(";"));
            return rows;
        } catch (IOException e) {
            return Collections.emptyList();
        }
    }

    private static final class Player {
        private final int x;
        private final int y;
        private final Color color;
        private final Object direction;
        private Object status;
        private boolean powered;

        private Player(int x, int y, Color color, Object direction) {
            this.x = x;
            this.y = y;
            this.color = color;
            this.direction = direction;
        }

        static Player from(Map<?, ?> data) {
            Object x = data.get("x"), y = data.get("y"), role = data.get("role");
            if (!(x instanceof Long) || !(y instanceof Long)) return null;
            if (!"PACMAN".equals(role) && !"GHOST".equals(role)) return null;
            Player player = new Player(((Long) x).intValue() * TILE_SIZE, ((Long) y).intValue() * TILE_SIZE,
                    "PACMAN".equals(role) ? PACMAN : GHOST, data.get("direction"));
            player.status = data.get("status");
            player.powered = "PACMAN".equals(role) && data.get("powerRemainingMs") instanceof Number
                    && ((Number) data.get("powerRemainingMs")).longValue() > 0;
            return player;
        }

        void draw(Graphics2D g, boolean isSelf) {
            g.setColor(color);
            g.fillOval(x + 2, y + 2, PLAYER_SIZE - 4, PLAYER_SIZE - 4);
            if (powered) {
                g.setColor(Color.getHSBColor((System.nanoTime() / 10000000L % 360) / 360f, .8f, 1f));
                g.setStroke(new java.awt.BasicStroke(3f));
                g.drawOval(x, y, PLAYER_SIZE, PLAYER_SIZE);
                g.setStroke(new java.awt.BasicStroke(1f));
            }
            if (isSelf) {
                g.setColor(Color.WHITE);
                g.drawOval(x + 2, y + 2, PLAYER_SIZE - 4, PLAYER_SIZE - 4);
            }
            int centerX = x + PLAYER_SIZE / 2, centerY = y + PLAYER_SIZE / 2;
            int dx = "RIGHT".equals(direction) ? 8 : "LEFT".equals(direction) ? -8 : 0;
            int dy = "DOWN".equals(direction) ? 8 : "UP".equals(direction) ? -8 : 0;
            g.setColor(Color.BLACK);
            g.fillOval(centerX + dx - 2, centerY + dy - 2, 5, 5);
        }
    }
}
