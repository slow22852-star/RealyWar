package com.realwar.audio;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;

import java.util.HashMap;
import java.util.Map;

/** Короткие звуковые эффекты через SoundPool. Если звук не загрузился, игра продолжает работать. */
public final class SoundManager {
    private SoundPool pool;
    private final Map<String, Integer> ids = new HashMap<>();

    public SoundManager(Context ctx) {
        try {
            AudioAttributes aa = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            pool = new SoundPool.Builder().setMaxStreams(12).setAudioAttributes(aa).build();
            String[] names = {"ak_shot", "dry_click", "reload", "hit", "fall", "step"};
            for (String n : names) {
                try {
                    AssetFileDescriptor afd = ctx.getAssets().openFd("sounds/" + n + ".wav");
                    ids.put(n, pool.load(afd, 1));
                    afd.close();
                } catch (Exception e) {
                    // этот звук пропускаем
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

    public void release() {
        if (pool != null) { pool.release(); pool = null; }
    }
}
