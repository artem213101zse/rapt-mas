package ru.kurokawa.mas.bios;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Смешанный просмотр game/: файлы на диске плюс ресурсы из APK
 * (assets/x-game/..., каждый сегмент с префиксом x-).
 * Дисковый файл с тем же именем перекрывает APK. APK целиком на диск не распаковываем.
 */
public final class BiosAssetOverlay {

    public static final String GAME_DIR = "game";
    public static final String ASSET_ROOT = "x-game";
    public static final String ASSET_PREFIX = "x-";

    private BiosAssetOverlay() {
    }

    /** Относительный путь внутри game/ или пусто, если это не game. */
    public static String gameRelative(File root, File dir) {
        if (root == null || dir == null) {
            return null;
        }
        File game = BiosPaths.childInsideRoot(root, new File(root, GAME_DIR));
        File have = BiosPaths.childInsideRoot(root, dir);
        if (game == null) {
            // даже если папки game на диске нет, сравниваем по пути
            try {
                String rs = root.getCanonicalPath();
                String ps = dir.getCanonicalPath();
                String want = new File(root, GAME_DIR).getCanonicalPath();
                if (ps.equals(want)) {
                    return "";
                }
                if (ps.startsWith(want + File.separator)) {
                    return ps.substring(want.length() + 1).replace("\\", "/");
                }
            } catch (Exception ignored) {
            }
            return null;
        }
        if (have == null) {
            return null;
        }
        if (have.getAbsolutePath().equals(game.getAbsolutePath())) {
            return "";
        }
        String rel = BiosPaths.relativeTo(game, have);
        if (rel == null || "/".equals(rel)) {
            return have.getAbsolutePath().equals(game.getAbsolutePath()) ? "" : null;
        }
        if (rel.startsWith("/")) {
            rel = rel.substring(1);
        }
        return rel;
    }

    public static boolean isGamePath(File root, File dir) {
        return gameRelative(root, dir) != null;
    }

    public static boolean isVirtualGameFolder(File root, File dir) {
        if (root == null || dir == null) {
            return false;
        }
        try {
            File want = new File(root, GAME_DIR);
            return dir.getCanonicalPath().equals(want.getCanonicalPath());
        } catch (Exception e) {
            return GAME_DIR.equals(dir.getName());
        }
    }

    public static String toAssetPath(String gameRelative) {
        StringBuilder sb = new StringBuilder(ASSET_ROOT);
        if (gameRelative == null || gameRelative.length() == 0) {
            return sb.toString();
        }
        String[] parts = gameRelative.replace("\\", "/").split("/");
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].length() == 0) {
                continue;
            }
            sb.append('/').append(ASSET_PREFIX).append(parts[i]);
        }
        return sb.toString();
    }

    /** asset "x-game/x-docs/x-help.html" -> "docs/help.html". */
    public static String fromAssetPath(String assetPath) {
        if (assetPath == null || assetPath.length() == 0) {
            return "";
        }
        String pth = assetPath.replace("\\", "/");
        if (pth.equals(ASSET_ROOT)) {
            return "";
        }
        String prefix = ASSET_ROOT + "/";
        if (pth.startsWith(prefix)) {
            pth = pth.substring(prefix.length());
        }
        StringBuilder sb = new StringBuilder();
        String[] parts = pth.split("/");
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].length() == 0) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('/');
            }
            sb.append(stripAssetName(parts[i]));
        }
        return sb.toString();
    }

    public static String stripAssetName(String assetName) {
        if (assetName == null) {
            return "";
        }
        if (assetName.startsWith(ASSET_PREFIX)) {
            return assetName.substring(ASSET_PREFIX.length());
        }
        return assetName;
    }

    public static List<ExplorerEntry> listMerged(Context context, File root, File currentDir) {
        ArrayList<ExplorerEntry> result = new ArrayList<ExplorerEntry>();
        Set<String> seen = new HashSet<String>();
        File[] kids = currentDir != null && currentDir.isDirectory() ? currentDir.listFiles() : null;
        if (kids != null) {
            for (int i = 0; i < kids.length; i++) {
                File f = kids[i];
                if (f == null) {
                    continue;
                }
                ExplorerEntry e = ExplorerEntry.fromDisk(root, f);
                result.add(e);
                seen.add(f.getName());
            }
        }
        // Виртуальная папка game/ в корне, если на диске её ещё нет
        if (currentDir != null && root != null
                && currentDir.getAbsolutePath().equals(root.getAbsolutePath())
                && !seen.contains(GAME_DIR)) {
            if (assetDirExists(context, ASSET_ROOT)) {
                result.add(ExplorerEntry.virtualFolder(GAME_DIR, new File(root, GAME_DIR), ASSET_ROOT));
                seen.add(GAME_DIR);
            }
        }
        String gameRel = gameRelative(root, currentDir);
        if (gameRel != null) {
            String assetDir = toAssetPath(gameRel);
            String[] names = listAssets(context, assetDir);
            for (int i = 0; i < names.length; i++) {
                String raw = names[i];
                String display = stripAssetName(raw);
                if (display.length() == 0 || seen.contains(display)) {
                    continue;
                }
                String childAsset = assetDir + "/" + raw;
                File disk = new File(currentDir, display);
                boolean isDir = assetLooksLikeDirectory(context, childAsset);
                result.add(ExplorerEntry.fromAsset(display, disk, childAsset, isDir, sizeOfAsset(context, childAsset, isDir)));
                seen.add(display);
            }
        }
        Collections.sort(result, new Comparator<ExplorerEntry>() {
            @Override
            public int compare(ExplorerEntry a, ExplorerEntry b) {
                if (a.directory != b.directory) {
                    return a.directory ? -1 : 1;
                }
                return a.name.toLowerCase(Locale.US).compareTo(b.name.toLowerCase(Locale.US));
            }
        });
        return result;
    }

    public static InputStream openAsset(Context context, String assetPath) throws Exception {
        return context.getAssets().open(assetPath);
    }

    /** Копия ресурса APK во временный файл (для предпросмотра картинок). */
    public static File copyAssetToCache(Context context, String assetPath, String displayName) {
        File dir = new File(context.getCacheDir(), "bios-preview");
        if (!dir.isDirectory()) {
            dir.mkdirs();
        }
        String safe = BiosIo.safeName(displayName);
        if (safe.length() == 0) {
            safe = "asset.bin";
        }
        File out = new File(dir, safe);
        InputStream in = null;
        OutputStream os = null;
        try {
            in = openAsset(context, assetPath);
            os = new FileOutputStream(out);
            BiosIo.copyStream(in, os);
            return out;
        } catch (Exception e) {
            return null;
        } finally {
            BiosIo.closeQuietly(in);
            BiosIo.closeQuietly(os);
        }
    }

    private static String[] listAssets(Context context, String path) {
        try {
            String[] names = context.getAssets().list(path);
            return names == null ? new String[0] : names;
        } catch (Exception e) {
            return new String[0];
        }
    }

    private static boolean assetDirExists(Context context, String path) {
        String[] names = listAssets(context, path);
        return names.length > 0;
    }

    private static boolean assetLooksLikeDirectory(Context context, String path) {
        try {
            AssetFileDescriptor fd = context.getAssets().openFd(path);
            fd.close();
            return false; // удалось открыть как файл
        } catch (Exception ignored) {
        }
        String[] kids = listAssets(context, path);
        if (kids.length > 0) {
            return true;
        }
        // пустая папка или сжатый ассет без openFd: пробуем open()
        try {
            InputStream in = context.getAssets().open(path);
            in.close();
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    private static long sizeOfAsset(Context context, String path, boolean dir) {
        if (dir) {
            return 0;
        }
        try {
            AssetFileDescriptor fd = context.getAssets().openFd(path);
            long len = fd.getLength();
            fd.close();
            return len;
        } catch (Exception e) {
            return 0;
        }
    }
}
