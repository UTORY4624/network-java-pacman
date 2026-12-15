package pacman.client;

import java.io.IOException;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.UnsupportedAudioFileException;

// 창마다 하나씩 사용한다. 소리를 읽거나 재생하는 동안 게임 화면이 멈추지 않도록 한다.
final class SoundManager {
    private static final String[] NAMES = {
        "click", "countdown", "start", "eat1", "eat2", "power", "power_end",
        "pacman_caught", "ghost_caught", "win", "lose"
    };

    private final Map<String, Clip> clips = new HashMap<>();
    private final ExecutorService audio = Executors.newSingleThreadExecutor();
    private boolean enabled = true;

    SoundManager() {
        audio.execute(() -> {
            for (String name : NAMES) load(name);
        });
    }

    private void load(String name) {
        URL file = getClass().getResource("/sound/" + name + ".wav");
        if (file == null) return;

        Clip clip = null;
        try (AudioInputStream stream = AudioSystem.getAudioInputStream(file)) {
            clip = AudioSystem.getClip();
            clip.open(stream);
            clips.put(name, clip);
        } catch (IOException | UnsupportedAudioFileException | LineUnavailableException
                | IllegalArgumentException | SecurityException e) {
            // 오디오 장치나 파일이 없어도 접속과 게임은 계속할 수 있다.
            if (clip != null) clip.close();
        }
    }

    boolean isEnabled() {
        return enabled;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) stopAll();
    }

    void play(String name) {
        if (!enabled || audio.isShutdown()) return;
        audio.execute(() -> {
            Clip clip = clips.get(name);
            if (clip == null) return;
            if (clip.isRunning()) clip.stop();
            clip.setFramePosition(0);
            clip.start();
        });
    }

    void stopAll() {
        if (audio.isShutdown()) return;
        audio.execute(() -> {
            for (Clip clip : clips.values()) {
                if (clip.isRunning()) clip.stop();
            }
        });
    }

    void close() {
        if (audio.isShutdown()) return;
        audio.execute(() -> {
            for (Clip clip : clips.values()) clip.close();
            clips.clear();
        });
        audio.shutdown();
    }
}
