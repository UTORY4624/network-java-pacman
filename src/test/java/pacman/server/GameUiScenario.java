package pacman.server;

import java.util.Arrays;

public final class GameUiScenario {
    private GameUiScenario() {
    }

    public static void clearPowerItems(PacmanServer server) {
        synchronized (server) {
            GameState game = server.getGameState();
            for (boolean[] row : game.powerItems) Arrays.fill(row, false);
            game.powerRemainingMs = 0;
        }
    }

    public static void placePlayersInContact(PacmanServer server) {
        synchronized (server) {
            GameState game = server.getGameState();
            game.pacman.requestedDirection = null;
            game.pacman.x = game.pacman.startX;
            game.pacman.y = game.pacman.startY;
            game.ghost.requestedDirection = null;
            game.ghost.x = game.pacman.x + 1;
            game.ghost.y = game.pacman.y;
        }
    }

    public static void placePacmanByPowerItem(PacmanServer server) {
        synchronized (server) {
            GameState game = server.getGameState();
            // Fix this item's position for the UI scenario; production placement is random.
            game.powerItems[6][2] = true;
            game.pacman.requestedDirection = null;
            game.pacman.x = 1;
            game.pacman.y = 5;
        }
    }

    public static void finishRound(PacmanServer server, String reason) {
        synchronized (server) {
            GameState game = server.getGameState();
            switch (reason) {
                case "ALL_PELLETS":
                    for (boolean[] row : game.pellets) Arrays.fill(row, false);
                    break;
                case "NO_LIVES":
                    game.lives = 1;
                    placePlayersInContact(server);
                    break;
                case "TIMEOUT":
                    game.remainingMs = 1;
                    break;
                default:
                    throw new IllegalArgumentException(reason);
            }
        }
    }

    public static void placeAtDetectionDistance(PacmanServer server, int distance) {
        synchronized (server) {
            GameState game = server.getGameState();
            game.pacman.requestedDirection = game.ghost.requestedDirection = null;
            game.pacman.x = game.pacman.startX;
            game.pacman.y = game.pacman.startY;
            game.ghost.x = game.pacman.x + distance;
            game.ghost.y = game.pacman.y;
        }
    }
}
