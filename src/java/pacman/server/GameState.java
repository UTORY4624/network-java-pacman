package pacman.server;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

// 이 데이터는 서버가 관리하고, 클라이언트는 전달받은 값으로 화면만 그리기
final class GameState {
    static final int INITIAL_LIVES = 2;
    private static final int POWER_START_EXCLUSION_RADIUS = 5;
    static final int ROUND_TIME_MS = 180000;
    static final int DETECTION_RADIUS = 10;
    private static final int FOOD_RADIUS = 5;
    private int startRemainingMs;
    final GameMap map;
    final int bodySize;
    final int roundId;
    final PlayerState pacman;
    final PlayerState ghost;
    final boolean[][] pellets;
    final boolean[][] powerItems;
    private final boolean[][] ghostPellets;
    int lives = INITIAL_LIVES;
    int remainingMs = ROUND_TIME_MS;
    int powerRemainingMs;
    private int ghostCaughtCount;
    private int powerPickupCount;
    long sequence;
    String phase = "PLAYING";
    private RoundResult result;

    RoundResult result() { return result; }

    GameState(GameMap map, int roundId, long pacmanId, long ghostId) {
        this(map, roundId, pacmanId, ghostId, 4);
        reducePellets();
        randomizePowerItems();
    }

    // 작은 테스트 맵에서도 같은 갱신 흐름을 검증할 수 있게 충돌 크기를 지정한다.
    GameState(GameMap map, int roundId, long pacmanId, long ghostId, int bodySize) {
        if (roundId < 1 || pacmanId <= 0 || ghostId <= 0 || pacmanId == ghostId) {
            throw new IllegalArgumentException("라운드 번호와 두 사용자 번호를 확인해주세요.");
        }
        this.map = map;
        if (bodySize < 1) throw new IllegalArgumentException("Invalid body size");
        this.bodySize = bodySize;
        this.roundId = roundId;
        pacman = new PlayerState(pacmanId, "PACMAN", map.pacmanX, map.pacmanY);
        ghost = new PlayerState(ghostId, "GHOST", map.ghostX, map.ghostY);
        pellets = new boolean[map.height][map.width];
        powerItems = new boolean[map.height][map.width];
        ghostPellets = new boolean[map.height][map.width];
        // 매 라운드 새 배열을 만들어서 이전 판에서 먹은 내용이 남지 않게 하기
        for (int y = 0; y < map.height; y++) {
            for (int x = 0; x < map.width; x++) {
                pellets[y][x] = map.tileAt(x, y) == '.';
                ghostPellets[y][x] = pellets[y][x];
                powerItems[y][x] = map.tileAt(x, y) == 'o';
            }
        }
    }

    void startCountdown() {
        phase = "COUNTDOWN";
        startRemainingMs = 3000;
    }

    PlayerState player(long id) {
        if (pacman.id == id) return pacman;
        if (ghost.id == id) return ghost;
        return null;
    }

    static boolean validDirection(String direction) {
        return "UP".equals(direction) || "DOWN".equals(direction)
                || "LEFT".equals(direction) || "RIGHT".equals(direction);
    }

    boolean move(long id, String direction) {
        PlayerState player = player(id);
        if (!validDirection(direction) || player == null || !"PLAYING".equals(phase)
                || lives <= 0 || remainingMs <= 0 || !"ACTIVE".equals(player.status)) return false;
        player.requestedDirection = direction;
        return true;
    }

    // 1ms 단위로 나눠 처리해 큰 갱신에서도 먹이·접촉 칸을 건너뛰지 않는다.
    // 반환값은 수집·접촉·대기 종료 등 즉시 전송할 변화가 있었는지 나타낸다.
    boolean advance(int elapsedMs) {
        boolean changed = false;
        // 카운트다운에 사용한 시간은 경기 시간에서 빼지 않는다.
        if (startRemainingMs > 0) {
            if (elapsedMs < startRemainingMs) {
                startRemainingMs -= elapsedMs;
                return false;
            }
            elapsedMs -= startRemainingMs;
            startRemainingMs = 0;
            phase = "PLAYING";
            changed = true;
        }
        for (int i = 0; i < elapsedMs && "PLAYING".equals(phase)
                && lives > 0 && remainingMs > 0; i++) {
            if ("RESPAWNING".equals(pacman.status)) {
                pacman.waitRemainingMs--;
                ghost.waitRemainingMs = pacman.waitRemainingMs;
                if (pacman.waitRemainingMs == 0) {
                    pacman.status = ghost.status = "ACTIVE";
                    changed = true;
                }
                continue; // 재배치 중 제한 시간과 효과 시간도 정지
            }
            remainingMs--;
            if (powerRemainingMs > 0 && --powerRemainingMs == 0) changed = true;
            boolean ghostWasWaiting = "RETURNING".equals(ghost.status);
            if (ghostWasWaiting && --ghost.waitRemainingMs == 0) {
                ghost.status = "ACTIVE";
                changed = true;
            }
            int px = pacman.x, py = pacman.y, gx = ghost.x, gy = ghost.y;
            step(pacman, 40);
            if (!ghostWasWaiting) step(ghost, 46);
            // 원본 먹이 렌더링: 일반 먹이는 CSV 좌표 + (8px,8px), 파워는 16px.
            int centerX = pacman.x + bodySize / 2, centerY = pacman.y + bodySize / 2;
            int pelletX = centerX - (bodySize == 1 ? 0 : 1);
            int pelletY = centerY - (bodySize == 1 ? 0 : 1);
            if (map.contains(pelletX, pelletY) && pellets[pelletY][pelletX]) {
                pellets[pelletY][pelletX] = false;
                changed = true;
            }
            for (int y = centerY - (bodySize == 1 ? 0 : 1); y <= centerY; y++) {
                for (int x = centerX - (bodySize == 1 ? 0 : 1); x <= centerX; x++) {
                    if (map.contains(x, y) && powerItems[y][x]) {
                        powerItems[y][x] = false;
                        powerRemainingMs = 5000;
                        powerPickupCount++;
                        changed = true;
                    }
                }
            }
            // 원본처럼 팩맨 중심점이 유령 사각형 안에 들어오면 접촉한다.
            boolean sameCell = centerX >= ghost.x && centerX < ghost.x + bodySize
                    && centerY >= ghost.y && centerY < ghost.y + bodySize;
            boolean crossed = px == ghost.x && py == ghost.y && gx == pacman.x && gy == pacman.y;
            if (!ghostWasWaiting && "ACTIVE".equals(ghost.status) && (sameCell || crossed)) {
                changed = true;
                if (powerRemainingMs > 0) {
                    ghostCaughtCount++;
                    reset(ghost, "RETURNING", 3000);
                } else {
                    lives--;
                    if (lives > 0) {
                        reset(pacman, "RESPAWNING", 3000);
                        reset(ghost, "RESPAWNING", 3000);
                    } else {
                        pacman.requestedDirection = ghost.requestedDirection = null;
                    }
                }
            }
            // 접촉까지 반영한 같은 1ms 갱신의 결과로 승패를 확정한다.
            RoundResult outcome = RoundResult.evaluate(this);
            if (outcome != null) {
                result = outcome;
                phase = "RESULT";
                pacman.requestedDirection = ghost.requestedDirection = null;
                pacman.movementCredit = ghost.movementCredit = 0;
                pacman.waitRemainingMs = ghost.waitRemainingMs = 0;
                changed = true;
            }
        }
        return changed;
    }

    private void step(PlayerState player, int speed) {
        if (player.requestedDirection == null) return;
        player.movementCredit += speed;
        if (player.movementCredit < 4000) return;
        player.movementCredit -= 4000;
        String direction = canStep(player, player.requestedDirection)
                ? player.requestedDirection : player.hasMoved ? player.direction : null;
        if (direction == null) return;
        if (!canStep(player, direction)) return;
        player.x += "LEFT".equals(direction) ? -1 : "RIGHT".equals(direction) ? 1 : 0;
        player.y += "UP".equals(direction) ? -1 : "DOWN".equals(direction) ? 1 : 0;
        player.direction = direction;
        player.hasMoved = true;
    }

    private boolean canStep(PlayerState player, String direction) {
        int x = player.x + ("LEFT".equals(direction) ? -1 : "RIGHT".equals(direction) ? 1 : 0);
        int y = player.y + ("UP".equals(direction) ? -1 : "DOWN".equals(direction) ? 1 : 0);
        for (int yy = y; yy < y + bodySize; yy++) for (int xx = x; xx < x + bodySize; xx++) {
            if (map.isWall(xx, yy) || (player == pacman && map.isGhostDoor(xx, yy))) return false;
        }
        return true;
    }

    private void reducePellets() {
        // Keep the distribution stable across rounds; remove every fourth original pellet.
        int index = 0;
        for (int y = 0; y < map.height; y++) for (int x = 0; x < map.width; x++) {
            if (pellets[y][x] && ++index % 4 == 0) pellets[y][x] = false;
            ghostPellets[y][x] = pellets[y][x];
        }
    }

    private void randomizePowerItems() {
        int count = 0;
        for (boolean[] row : powerItems) for (boolean item : row) if (item) count++;
        for (boolean[] row : powerItems) Arrays.fill(row, false);
        // Flood fill valid Pacman top-left positions, so items cannot land in sealed passages.
        boolean[][] visited = new boolean[map.height][map.width];
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
        List<int[]> candidates = new ArrayList<>();
        queue.add(new int[] {map.pacmanX, map.pacmanY});
        while (!queue.isEmpty()) {
            int[] p = queue.remove();
            int x = p[0], y = p[1];
            if (!map.contains(x, y) || visited[y][x]) continue;
            visited[y][x] = true;
            boolean valid = true;
            for (int yy = y; yy < y + bodySize; yy++) for (int xx = x; xx < x + bodySize; xx++)
                if (map.isWall(xx, yy) || map.isGhostDoor(xx, yy)) valid = false;
            if (!valid) continue;
            int dx = x - map.pacmanX, dy = y - map.pacmanY;
            if (dx * dx + dy * dy > POWER_START_EXCLUSION_RADIUS * POWER_START_EXCLUSION_RADIUS) {
                candidates.add(new int[] {x + bodySize / 2, y + bodySize / 2});
            }
            queue.add(new int[] {x - 1, y}); queue.add(new int[] {x + 1, y});
            queue.add(new int[] {x, y - 1}); queue.add(new int[] {x, y + 1});
        }
        java.util.Collections.shuffle(candidates);
        for (int i = 0; i < Math.min(count, candidates.size()); i++) {
            int[] p = candidates.get(i);
            powerItems[p[1]][p[0]] = true;
        }
    }

    private void reset(PlayerState player, String status, int wait) {
        player.x = player.startX;
        player.y = player.startY;
        player.direction = "LEFT";
        player.hasMoved = false;
        player.requestedDirection = null;
        player.movementCredit = 0;
        player.status = status;
        player.waitRemainingMs = wait;
    }

    Map<String, Object> snapshot(long id) {
        PlayerState self = player(id);
        if (self == null) throw new IllegalArgumentException("Unknown player");
        PlayerState opponent = self == pacman ? ghost : pacman;
        // 같은 크기의 캐릭터이므로 왼쪽 위 좌표 차이는 중심 좌표 차이와 같다.
        long dx = (long) self.x - opponent.x;
        long dy = (long) self.y - opponent.y;
        boolean visible = dx * dx + dy * dy <= DETECTION_RADIUS * DETECTION_RADIUS;
        if (self == ghost) {
            int offset = bodySize == 1 ? 0 : 1;
            for (int y = 0; y < map.height; y++) for (int x = 0; x < map.width; x++) {
                long fx = x + offset - (ghost.x + bodySize / 2);
                long fy = y + offset - (ghost.y + bodySize / 2);
                if (fx * fx + fy * fy <= FOOD_RADIUS * FOOD_RADIUS)
                    ghostPellets[y][x] = pellets[y][x];
            }
        }
        int respawnSeconds = "RESPAWNING".equals(pacman.status) ? (pacman.waitRemainingMs + 999) / 1000 : 0;
        Map<String, Object> state = Json.object("type", "GAME_STATE", "roundId", roundId, "sequence", sequence,
                // 포획 직후 유령이 탐지 범위 밖으로 돌아가도 두 사용자 모두 포획 사실을 안다.
                "ghostCaughtCount", ghostCaughtCount,
                "startSeconds", (startRemainingMs + 999) / 1000,
                "respawnSeconds", respawnSeconds,
                "phase", phase, "remainingMs", remainingMs, "self", playerData(self),
                "opponent", visible ? playerData(opponent) : null,
                "food", Json.object("pellets", coordinates(self == ghost ? ghostPellets : pellets),
                        "powerItems", java.util.Collections.emptyList()));
        // 유령에게는 멀리 있는 팩맨의 아이템 획득을 알리지 않는다.
        if (self == pacman) state.put("powerPickupCount", powerPickupCount);
        return state;
    }

    private Map<String, Object> playerData(PlayerState player) {
        Map<String, Object> data = Json.object("id", player.id, "role", player.role,
                "x", player.x, "y", player.y, "direction", player.direction, "status", player.status);
        if (player == pacman) {
            data.put("lives", lives);
            data.put("powerRemainingMs", powerRemainingMs);
        }
        return data;
    }

    private List<List<Integer>> coordinates(boolean[][] cells) {
        List<List<Integer>> result = new ArrayList<>();
        for (int y = 0; y < map.height; y++) for (int x = 0; x < map.width; x++) {
            if (cells[y][x]) result.add(Arrays.asList(x, y));
        }
        return result;
    }
}
