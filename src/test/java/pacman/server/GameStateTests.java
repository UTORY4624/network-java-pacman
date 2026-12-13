package pacman.server;

import java.io.IOException;
import java.io.StringReader;

public class GameStateTests {
    private static int checks;

    public static void main(String[] args) throws Exception {
        GameMap map = GameMap.load();
        check(map.width == 56 && map.height == 62, "원본 맵 크기");
        check(map.pacmanX == 26 && map.pacmanY == 45, "팩맨 시작 위치");
        check(map.ghostX == 26 && map.ghostY == 21, "빨간 유령 시작 위치");
        check(map.isWall(0, 0) && !map.isWall(26, 45), "벽과 시작 칸 구분");
        check(map.isWall(-1, 0) && map.isWall(map.width, 0)
                && map.isWall(0, -1) && map.isWall(0, map.height), "맵 밖 좌표 구분");
        check(map.isGhostDoor(26, 25) && !map.isWall(26, 25), "유령 출입문 구분");
        GameState first = new GameState(map, 1, 7, 3);
        check(first.player(7) == first.pacman && first.player(3) == first.ghost
                && first.player(999) == null, "접속 번호로 사용자 찾기");
        check(first.pacman.x == 26 && first.pacman.y == 45
                && first.ghost.x == 26 && first.ghost.y == 21, "두 캐릭터 위치 초기화");
        check(first.lives == 2 && first.remainingMs == 180000
                && first.powerRemainingMs == 0, "목숨과 시간 초기화");
        check("PLAYING".equals(first.phase) && first.sequence == 0, "새 라운드 상태");
        check(count(first.pellets) == 180 && count(first.powerItems) == 4, "먹이 개수");
        check(first.pacman.requestedDirection == null && first.ghost.requestedDirection == null,
                "새 판에 이동 입력 없음");

        // 이전 판에서 바뀐 값이 다음 판에 남지 않는지 확인
        first.pellets[2][2] = false;
        for (boolean[] row : first.powerItems) java.util.Arrays.fill(row, false);
        first.pacman.x = 12;
        first.pacman.requestedDirection = "UP";
        first.ghost.status = "RETURNING";
        first.ghost.waitRemainingMs = 3000;
        first.lives = 1;
        first.remainingMs = 5000;
        first.powerRemainingMs = 2000;
        GameState next = new GameState(map, 2, 3, 7);
        check(next.roundId == 2 && next.pacman.id == 3 && next.ghost.id == 7, "역할 바꾼 새 판");
        check(next.pacman.x == map.pacmanX && next.ghost.x == map.ghostX
                && next.pacman.requestedDirection == null && next.ghost.waitRemainingMs == 0
                && "ACTIVE".equals(next.ghost.status), "위치와 입력 및 대기 초기화");
        check(next.lives == 2 && next.remainingMs == 180000 && next.powerRemainingMs == 0,
                "새 판 목숨과 효과 시간 초기화");
        check(count(next.pellets) == 180 && count(next.powerItems) == 4
                && count(first.pellets) == 179 && count(first.powerItems) == 0, "라운드별 먹이 배열 분리");
        check(map.tileAt(2, 2) == '.' && map.tileAt(2, 6) == 'o', "원본 맵 보존");
        checkStartCountdown(map);
        checkHiddenFood();
        checkBufferedTurn();
        for (int trial = 0; trial < 20; trial++) {
            GameState random = new GameState(map, trial + 1, 7, 3);
            check(count(random.pellets) == 180, "매 라운드 일반 먹이 25% 감소");
            check(count(random.powerItems) == 4, "무작위 파워 개수 유지");
            for (int y = 0; y < map.height; y++) for (int x = 0; x < map.width; x++) {
                if (!random.powerItems[y][x]) continue;
                for (int yy = y - 2; yy < y + 2; yy++) for (int xx = x - 2; xx < x + 2; xx++)
                    check(!map.isWall(xx, yy) && !map.isGhostDoor(xx, yy), "아이템 획득 위치는 통행 가능");
            }
        }
        badMap("");
        badMap("P; ;b;\nx;x;\n");
        badMap("P;?;b;\n");
        badMap("P;P;b;\n");
        badMap("P;b;b;\n");
        badMap("P; ; ;\n");
        try {
            new GameState(map, 1, 7, 7);
            throw new AssertionError("같은 사용자가 두 역할을 맡으면 안 됨");
        } catch (IllegalArgumentException expected) { checks++; }
        System.out.println("PASS / 서버 게임 상태 테스트 " + checks + "개 통과");
    }

    private static void checkStartCountdown(GameMap map) {
        GameState game = new GameState(map, 1, 7, 9);
        game.startCountdown();
        for (int seconds = 3; seconds > 0; seconds--) {
            check(Integer.valueOf(seconds).equals(game.snapshot(7).get("startSeconds"))
                    && Integer.valueOf(seconds).equals(game.snapshot(9).get("startSeconds")), "두 사용자 시작 시간 일치");
            check(!game.move(7, "LEFT") && !game.move(9, "RIGHT"), "시작 대기 중 이동 거절");
            game.advance(1000);
        }
        check(game.remainingMs == 180000 && game.pacman.requestedDirection == null
                && game.ghost.requestedDirection == null, "시작 전 시간과 입력 유지");
        check("PLAYING".equals(game.phase) && game.move(7, "LEFT"), "카운트다운 종료 후 새 입력 허용");
        game.advance(100);
        check(game.remainingMs == 179900 && game.pacman.x == map.pacmanX - 1, "출발 후 시간 차감과 이동");
    }

    private static void checkHiddenFood() throws Exception {
        GameState s = new GameState(GameMap.read(new StringReader("P;.; ; ; ; ; ; ; ; ; ; ;b\n")), 1, 1, 2, 1);
        String initial = Json.encode(s.snapshot(2).get("food"));
        s.pellets[0][1] = false;
        check(initial.equals(Json.encode(s.snapshot(2).get("food"))), "먼 곳에서 먹어도 유령 정보 불변");
        s.ghost.x = 7;
        check(initial.equals(Json.encode(s.snapshot(2).get("food"))), "먹이 변화는 6칸에서 숨김");
        s.ghost.x = 6;
        String near = Json.encode(s.snapshot(2).get("food"));
        check(!initial.equals(near), "접근한 뒤 먹이 변화 확인");
        s.ghost.x = 12;
        check(near.equals(Json.encode(s.snapshot(2).get("food"))), "떠나도 확인한 흔적 유지");
        check(Json.encode(s.snapshot(1)).contains("\"powerItems\":[]"), "숨은 아이템 좌표 미전송");
    }

    private static void checkBufferedTurn() throws Exception {
        GameState s = new GameState(GameMap.read(new StringReader("x;x; ;x;x\nP; ; ; ;b\n.;x;x;x;x\n")), 1, 1, 2, 1);
        s.move(1, "RIGHT"); s.advance(100);
        check(s.pacman.x == 1, "2배 속도 100ms 한 칸");
        s.move(1, "UP"); s.advance(100);
        check(s.pacman.x == 2 && s.pacman.y == 1, "막힌 예약 회전은 기존 방향 유지");
        s.advance(100);
        check(s.pacman.x == 2 && s.pacman.y == 0, "열린 코너에서 예약 방향 회전");
    }

    private static int count(boolean[][] cells) {
        int total = 0;
        for (boolean[] row : cells) for (boolean value : row) if (value) total++;
        return total;
    }

    private static void badMap(String text) throws Exception {
        try {
            GameMap.read(new StringReader(text));
            throw new AssertionError("잘못된 맵을 허용하면 안 됨");
        } catch (IOException expected) { checks++; }
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
        checks++;
    }
}
