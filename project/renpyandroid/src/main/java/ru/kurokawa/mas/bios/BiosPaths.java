package ru.kurokawa.mas.bios;

import android.content.Context;

import java.io.File;

/** Пути данных BIOS / игры в private storage. */
public final class BiosPaths {

    private BiosPaths() {
    }

    public static File dataRoot(Context context) {
        return context.getFilesDir();
    }

    public static File gameDir(Context context) {
        return new File(dataRoot(context), "game");
    }

    /** Временные zip до копирования .rpa в game/. */
    public static File archivesDir(Context context) {
        return new File(dataRoot(context), "archives");
    }

    public static void ensureLayout(Context context) {
        File root = dataRoot(context);
        if (root != null && !root.isDirectory()) {
            root.mkdirs();
        }
        File game = gameDir(context);
        if (!game.isDirectory()) {
            game.mkdirs();
        }
        File archives = archivesDir(context);
        if (!archives.isDirectory()) {
            archives.mkdirs();
        }
    }
}
