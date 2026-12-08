package ru.kurokawa.mas.bios;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Установка базы DDLC: из zip копируем images.rpa / audio.rpa / scripts.rpa
 * в getFilesDir()/game/ как архивы. Не разворачиваем scripts в loose .rpy —
 * иначе ваниль из scripts.rpa перебьёт оверлей poemgame MAS.
 * fonts.rpa не ставим.
 */
public final class BiosDdlcInstaller {

    public interface Listener {
        void onStatus(String line);

        void onProgress(int done, int total, String name);
    }

    /** Официальные архивы, которые кладём в game/. */
    private static final String[] INSTALL_RPAS = new String[] {
            "images.rpa", "audio.rpa", "scripts.rpa"
    };

    private BiosDdlcInstaller() {
    }

    public static boolean hasImages(Context context) {
        return new File(BiosPaths.gameDir(context), "images.rpa").isFile();
    }

    public static boolean hasAudio(Context context) {
        return new File(BiosPaths.gameDir(context), "audio.rpa").isFile();
    }

    public static boolean hasScripts(Context context) {
        return new File(BiosPaths.gameDir(context), "scripts.rpa").isFile();
    }

    public static boolean isBaseReady(Context context) {
        return hasImages(context) && hasAudio(context) && hasScripts(context);
    }

    public static String statusText(Context context) {
        StringBuilder sb = new StringBuilder();
        sb.append("images.rpa: ").append(hasImages(context) ? "да" : "нет");
        sb.append('\n');
        sb.append("audio.rpa: ").append(hasAudio(context) ? "да" : "нет");
        sb.append('\n');
        sb.append("scripts.rpa: ").append(hasScripts(context) ? "да" : "нет");
        if (isBaseReady(context)) {
            sb.append("\nбаза DDLC готова (архивы в game/)");
        } else {
            sb.append("\nнужен ddlc-win.zip (images + audio + scripts .rpa)");
        }
        return sb.toString();
    }


    /** Имя zip в archives/ после скачивания. */
    public static String zipName(Context context) {
        return "ddlc-win.zip";
    }

    /**
     * Прямые URL zip. ddlc.moe/ddlc-win.zip сейчас отдаёт HTML-страницу,
     * поэтому клиент обычно уходит на itch.io через DdlcItch.
     */
    public static String[] directUrls(Context context) {
        return new String[] { "https://ddlc.moe/ddlc-win.zip" };
    }

    public static String itchGame(Context context) {
        return DdlcItch.DEFAULT_ITCH;
    }

    public static String itchUpload(Context context) {
        return DdlcItch.DEFAULT_UPLOAD;
    }

    public static boolean installFile(Context context, File file, Listener listener) throws IOException {
        if (file == null || !file.isFile()) {
            status(listener, "Нет файла.");
            return false;
        }
        BiosPaths.ensureLayout(context);
        String lower = file.getName().toLowerCase(Locale.US);
        if (lower.endsWith(".zip")) {
            return installZip(context, file, listener);
        }
        if (lower.endsWith(".rpa")) {
            return installSingleRpa(context, file, listener);
        }
        status(listener, "Нужен ddlc-win.zip или images/audio/scripts .rpa");
        return false;
    }

    public static boolean installZip(Context context, File zip, Listener listener) throws IOException {
        if (!zipLooksLikeDdlc(zip)) {
            status(listener, zip.getName() + " не похож на ddlc-win.zip (нет нужных .rpa)");
            return false;
        }
        File game = BiosPaths.gameDir(context);
        if (!game.isDirectory() && !game.mkdirs()) {
            status(listener, "Не создана папка game/");
            return false;
        }
        status(listener, "достаю .rpa из " + zip.getName());
        int ready = 0;
        ZipFile zipFile = null;
        try {
            zipFile = new ZipFile(zip);
            for (int i = 0; i < INSTALL_RPAS.length; i++) {
                String want = INSTALL_RPAS[i];
                ZipEntry entry = findRpaEntry(zipFile, want);
                if (entry == null) {
                    status(listener, "в zip нет " + want);
                    continue;
                }
                if (apkHasGameFile(context, want)) {
                    status(listener, want + " уже в APK — не перезаписываем");
                    ready++;
                    continue;
                }
                File out = new File(game, want);
                status(listener, "в game/: " + want);
                copyEntry(zipFile, entry, out);
                if (listener != null) {
                    listener.onProgress(i + 1, INSTALL_RPAS.length, want);
                }
                ready++;
            }
        } finally {
            if (zipFile != null) {
                try {
                    zipFile.close();
                } catch (IOException ignored) {
                }
            }
        }
        File fontsProbe = new File(game, "fonts.rpa");
        if (fontsProbe.isFile()) {
            // noinspection ResultOfMethodCallIgnored
            fontsProbe.delete();
            status(listener, "fonts.rpa убран из game/ — шрифты MAS из APK");
        }
        syncMasScriptsFromApk(context, listener);
        status(listener, "готово архивов: " + ready + " / " + INSTALL_RPAS.length);
        return ready >= 3;
    }

    private static boolean installSingleRpa(Context context, File rpa, Listener listener) throws IOException {
        String base = rpa.getName();
        String lower = base.toLowerCase(Locale.US);
        if (lower.equals("fonts.rpa")) {
            status(listener, "fonts.rpa пропускаем");
            return false;
        }
        if (!isInstallRpaName(base)) {
            status(listener, base + " не из списка images/audio/scripts");
            return false;
        }
        if (apkHasGameFile(context, base)) {
            status(listener, base + " уже в APK — не перезаписываем");
            return true;
        }
        File game = BiosPaths.gameDir(context);
        if (!game.isDirectory() && !game.mkdirs()) {
            status(listener, "Не создана папка game/");
            return false;
        }
        File dest = new File(game, base.toLowerCase(Locale.US).endsWith(".rpa")
                ? canonicalRpaName(base) : base);
        status(listener, "копирую " + dest.getName());
        copyFile(rpa, dest);
        return true;
    }

    public static boolean zipLooksLikeDdlc(File zip) {
        if (zip == null || !zip.isFile() || zip.length() < 1024L * 1024L) {
            return false;
        }
        ZipFile zf = null;
        try {
            zf = new ZipFile(zip);
            boolean images = findRpaEntry(zf, "images.rpa") != null;
            boolean audio = findRpaEntry(zf, "audio.rpa") != null;
            return images && audio;
        } catch (Exception e) {
            return false;
        } finally {
            if (zf != null) {
                try {
                    zf.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static ZipEntry findRpaEntry(ZipFile zipFile, String wantName) {
        String want = wantName.toLowerCase(Locale.US);
        Enumeration<? extends ZipEntry> en = zipFile.entries();
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            if (e == null || e.isDirectory()) {
                continue;
            }
            String name = e.getName().replace('\\', '/');
            if (name.contains("..")) {
                continue;
            }
            String base = name;
            int slash = base.lastIndexOf('/');
            if (slash >= 0) {
                base = base.substring(slash + 1);
            }
            if (base.toLowerCase(Locale.US).equals(want)) {
                return e;
            }
        }
        return null;
    }

    private static boolean isInstallRpaName(String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.US);
        for (int i = 0; i < INSTALL_RPAS.length; i++) {
            if (lower.equals(INSTALL_RPAS[i])) {
                return true;
            }
        }
        return false;
    }

    private static String canonicalRpaName(String name) {
        String lower = name.toLowerCase(Locale.US);
        for (int i = 0; i < INSTALL_RPAS.length; i++) {
            if (lower.equals(INSTALL_RPAS[i])) {
                return INSTALL_RPAS[i];
            }
        }
        return name;
    }

    /**
     * Есть ли уже этот файл в APK (assets/x-game/...). Не перезаписываем
     * то, что MAS положила в пакет.
     */
    static boolean apkHasGameFile(Context context, String relative) {
        if (relative == null || relative.length() == 0) {
            return false;
        }
        StringBuilder asset = new StringBuilder("x-game");
        String[] bits = relative.replace('\\', '/').split("/");
        for (int i = 0; i < bits.length; i++) {
            if (bits[i].length() == 0) {
                continue;
            }
            asset.append("/x-").append(bits[i]);
        }
        try {
            AssetManager am = context.getAssets();
            InputStream in = am.open(asset.toString());
            in.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void copyEntry(ZipFile zip, ZipEntry entry, File out) throws IOException {
        InputStream in = zip.getInputStream(entry);
        try {
            writeStream(in, out);
        } finally {
            in.close();
        }
    }

    public static void writeStream(InputStream in, File out) throws IOException {
        File parent = out.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("не создана папка " + parent);
        }
        OutputStream fos = new FileOutputStream(out);
        try {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) {
                    fos.write(buf, 0, n);
                }
            }
            fos.flush();
        } finally {
            fos.close();
        }
    }

    public static void copyFile(File src, File dest) throws IOException {
        FileInputStream in = new FileInputStream(src);
        try {
            writeStream(in, dest);
        } finally {
            in.close();
        }
    }

    private static void status(Listener listener, String line) {
        if (listener != null) {
            listener.onStatus(line);
        }
    }

    /**
     * Копирует скрипты MAS из APK в game/ как обычные файлы.
     * На Android Ren'Py открывает .rpa раньше, чем APK, поэтому ванильный
     * definitions.rpyc из scripts.rpa иначе перекрывает мод. На ПК то же
     * самое решается loose-файлами в папке game.
     */
    public static int syncMasScriptsFromApk(Context context) {
        return syncMasScriptsFromApk(context, null);
    }

    public static int syncMasScriptsFromApk(Context context, Listener listener) {
        BiosPaths.ensureLayout(context);
        File game = BiosPaths.gameDir(context);
        int copied = 0;
        try {
            copied = copyScriptAssets(context.getAssets(), "x-game", game);
        } catch (IOException e) {
            status(listener, "не удалось наложить скрипты MAS: " + e.getMessage());
            return copied;
        }
        status(listener, "скрипты MAS поверх scripts.rpa: " + copied);
        return copied;
    }

    private static int copyScriptAssets(AssetManager am, String assetDir, File destDir) throws IOException {
        String[] kids = am.list(assetDir);
        if (kids == null || kids.length == 0) {
            return 0;
        }
        int copied = 0;
        for (int i = 0; i < kids.length; i++) {
            String name = kids[i];
            if (name == null || name.length() == 0) {
                continue;
            }
            // dev из APK в game/ не кладём
            if ("x-dev".equals(name) || "dev".equals(name)) {
                continue;
            }
            String assetPath = assetDir + "/" + name;
            String destName = stripAssetPrefix(name);
            File dest = new File(destDir, destName);
            String[] sub = am.list(assetPath);
            if (sub != null && sub.length > 0) {
                copied += copyScriptAssets(am, assetPath, dest);
                continue;
            }
            if (!isScriptFile(destName)) {
                continue;
            }
            InputStream in = am.open(assetPath);
            try {
                writeStream(in, dest);
            } finally {
                in.close();
            }
            copied++;
        }
        return copied;
    }

    private static String stripAssetPrefix(String name) {
        if (name != null && name.length() > 2 && name.startsWith("x-")) {
            return name.substring(2);
        }
        return name;
    }

    private static boolean isScriptFile(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".rpyc")
                || lower.endsWith(".rpymc")
                || lower.endsWith(".rpy")
                || lower.endsWith(".rpym")
                || lower.endsWith("_ren.py");
    }

}
