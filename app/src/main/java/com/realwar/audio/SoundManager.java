package com.realwar.audio;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;

import java.util.HashMap;
import java.util.Map;

/** Звуковые эффекты через SoundPool, включая зацикленные с изменением скорости. */
public final class SoundManager {
    private SoundPool pool;
    private final Map<String, Integer> ids = new HashMap<>();

    public SoundManager(Context ctx) {
        try {
            AudioAttributes aa = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            pool = new SoundPool.Builder().setMaxStreams(14).setAudioAttributes(aa).build();
            String[] names = {"ak_shot", "dry_click", "reload", "hit", "fall", "step1", "step2", "step3", "step4",
                    "explosion", "drone_loop", "nosignal", "beep"};
            for (String n : names) {
                try {
                    AssetFileDescriptor afd = ctx.getAssets().openFd("sounds/" + n + ".wav");
                    ids.put(n, pool.load(afd, 1));
                    afd.close();
                } catch (Exception e) {
                    // пропускаем звук, игра работает дальше
                }
            }
        } catch (Exception e) {
            pool = null;
        }
    }

    public void play(String name, float volume, float rate) {
        if (pool == null) return;
        Integer id = ids.get(name);
        if (id == null) return;
        pool.play(id, volume, volume, 1, 0, rate);
    }

    /** Запускает петлю, возвращает идентификатор потока (0 если не вышло). */
    public int playLoop(String name, float volume, float rate) {
        if (pool == null) return 0;
        Integer id = ids.get(name);
        if (id == null) return 0;
        return pool.play(id, volume, volume, 2, -1, rate);
    }

    public void setLoop(int stream, float volume, float rate) {
        if (pool == null || stream == 0) return;
        pool.setVolume(stream, volume, volume);
        pool.setRate(stream, Math.max(0.5f, Math.min(2.0f, rate)));
    }

    public void stop(int stream) {
        if (pool != null && stream != 0) pool.stop(stream);
    }

    public void release() {
        if (pool != null) { pool.release(); pool = null; }
    }
}
