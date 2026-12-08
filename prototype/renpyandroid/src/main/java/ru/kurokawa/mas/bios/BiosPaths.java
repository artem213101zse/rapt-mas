package ru.kurokawa.mas.bios;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Корни данных MAS на Android.
 *
 * Игра (Ren'Py 8.5.3) ставит config.basedir = getFilesDir() (ANDROID_PRIVATE).
 * Папки characters, custom_bgm, chess_games, piano_songs и лог MAS
 * считаются от basedir. Создаём здесь же saves/, чтобы path_to_saves
 * выбрал ANDROID_PRIVATE/saves (он проверяется раньше PUBLIC).
 *
 * Если в предыдущей сборке сейвы уже лежали в ANDROID_PUBLIC/saves,
 * копируем недостающие файлы сюда, чтобы ничего не потерять.
 */
public final class BiosPaths {

    public static final String[] USER_FOLDERS = new String[] {
            "saves",
            "custom_bgm",
            "characters",
            "chess_games",
            "piano_songs",
            "log",
            "archives",
            "game"
    };

    private static final String INVALID_NAME_CHARS = "<>:\"/\\|?*";

    private BiosPaths() {
    }

    /** Корень, который видит игра как config.basedir. */
    public static File dataRoot(Context context) {
        return context.getFilesDir();
    }

    public static File publicRoot(Context context) {
        return context.getExternalFilesDir(null);
    }

    public static File savesDir(Context context) {
        return new File(dataRoot(context), "saves");
    }

    /** Оверлей ресурсов игры: getFilesDir()/game перекрывает одноимённые файлы APK. */
    public static File gameDir(Context context) {
        return new File(dataRoot(context), "game");
    }

    public static File charactersDir(Context context) {
        return new File(dataRoot(context), "characters");
    }

    /** Служебные копии BIOS (текстбокс, шрифты, persistent). Не сейвы игры. */
    public static File biosBackupsDir(Context context) {
        return new File(dataRoot(context), "bios_backups");
    }

    /** Заявки и результаты служебного проекта Ren'Py. Не папка пользователя проводника. */
    public static File jobsDir(Context context) {
        File dir = new File(dataRoot(context), "bios_jobs");
        if (!dir.isDirectory()) {
            dir.mkdirs();
        }
        return dir;
    }

    /** Распакованный служебный проект (basedir отдельного запуска Ren'Py). */
    public static File toolsDir(Context context) {
        return new File(dataRoot(context), "bios_tools");
    }

    /** Временные zip/rpa DDLC до распаковки в game/. */
    public static File archivesDir(Context context) {
        return new File(dataRoot(context), "archives");
    }

    public static void ensureLayout(Context context) {
        File root = dataRoot(context);
        if (root != null && !root.isDirectory()) {
            root.mkdirs();
        }
        if (root == null) {
            return;
        }
        for (int i = 0; i < USER_FOLDERS.length; i++) {
            File dir = new File(root, USER_FOLDERS[i]);
            if (!dir.isDirectory()) {
                dir.mkdirs();
            }
        }
        migrateOldSaves(context, new File(root, "saves"));
        writeReadme(new File(root, "README_BIOS.txt"));
    }

    /**
     * path_to_saves на Android перебирает OLD_PUBLIC/game/saves,
     * PRIVATE/saves, PUBLIC/saves. После создания PRIVATE/saves
     * игра будет писать туда — переносим уже существующие сейвы.
     */
    static void migrateOldSaves(Context context, File dest) {
        if (dest == null) {
            return;
        }
        if (!dest.isDirectory()) {
            dest.mkdirs();
        }
        File pub = publicRoot(context);
        if (pub != null) {
            copyMissing(new File(pub, "saves"), dest);
        }
        try {
            File oldBase = new File(Environment.getExternalStorageDirectory(), context.getPackageName());
            copyMissing(new File(oldBase, "game/saves"), dest);
        } catch (Exception ignored) {
        }
    }

    static void copyMissing(File src, File dest) {
        if (src == null || dest == null || !src.isDirectory() || src.getAbsolutePath().equals(dest.getAbsolutePath())) {
            return;
        }
        File[] kids = src.listFiles();
        if (kids == null) {
            return;
        }
        if (!dest.isDirectory()) {
            dest.mkdirs();
        }
        for (int i = 0; i < kids.length; i++) {
            File child = kids[i];
            File out = new File(dest, child.getName());
            if (child.isDirectory()) {
                copyMissing(child, out);
            } else if (!out.exists()) {
                copyFile(child, out);
            }
        }
    }

    static boolean copyFile(File src, File dest) {
        FileInputStream in = null;
        FileOutputStream out = null;
        try {
            File parent = dest.getParentFile();
            if (parent != null && !parent.isDirectory()) {
                parent.mkdirs();
            }
            in = new FileInputStream(src);
            out = new FileOutputStream(dest);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (IOException ignored) {
            }
            try {
                if (out != null) {
                    out.close();
                }
            } catch (IOException ignored) {
            }
        }
    }

    /** Канонический путь внутри корня или null, если пытались выйти наружу. */
    public static File childInsideRoot(File root, File candidate) {
        try {
            File realRoot = root.getCanonicalFile();
            File real = candidate.getCanonicalFile();
            String rs = realRoot.getAbsolutePath();
            String ps = real.getAbsolutePath();
            if (ps.equals(rs) || ps.startsWith(rs + File.separator)) {
                return real;
            }
        } catch (IOException e) {
            return null;
        }
        return null;
    }

    public static String relativeTo(File root, File file) {
        try {
            String rs = root.getCanonicalPath();
            String ps = file.getCanonicalPath();
            if (ps.equals(rs)) {
                return "/";
            }
            if (ps.startsWith(rs + File.separator)) {
                return ps.substring(rs.length()).replace("\\", "/");
            }
        } catch (IOException ignored) {
        }
        return file.getAbsolutePath();
    }

    /**
     * Корень данных приложения и рабочие папки (saves, custom_bgm и т.д.)
     * удалять нельзя. Пути вне корня тоже считаются защищёнными.
     */
    public static boolean isProtectedPath(File root, File file) {
        if (root == null || file == null) {
            return true;
        }
        File inside = childInsideRoot(root, file);
        if (inside == null) {
            return true;
        }
        try {
            if (inside.getCanonicalFile().equals(root.getCanonicalFile())) {
                return true;
            }
        } catch (IOException e) {
            return true;
        }
        return isNamedUserFolder(root, inside);
    }

    /** Рабочая папка первого уровня: saves, custom_bgm, characters… */
    public static boolean isNamedUserFolder(File root, File file) {
        if (root == null || file == null) {
            return false;
        }
        File inside = childInsideRoot(root, file);
        if (inside == null) {
            return false;
        }
        try {
            File realRoot = root.getCanonicalFile();
            File parent = inside.getParentFile();
            if (parent == null || !parent.getCanonicalFile().equals(realRoot)) {
                return false;
            }
        } catch (IOException e) {
            return false;
        }
        String name = inside.getName();
        for (int i = 0; i < USER_FOLDERS.length; i++) {
            if (USER_FOLDERS[i].equals(name)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isSavesDirectory(File root, File dir) {
        return isNamedDirectory(root, dir, "saves");
    }

    public static boolean isCharactersDirectory(File root, File dir) {
        return isNamedDirectory(root, dir, "characters");
    }

    private static boolean isNamedDirectory(File root, File dir, String name) {
        if (root == null || dir == null || name == null) {
            return false;
        }
        File want = childInsideRoot(root, new File(root, name));
        File have = childInsideRoot(root, dir);
        if (want == null || have == null) {
            return false;
        }
        return want.getAbsolutePath().equals(have.getAbsolutePath());
    }

    /**
     * Собирает имя файла из поля имени и расширения.
     * Можно ввести «monika.gift» целиком в имени или «monika» + «gift».
     * Возвращает null, если имя недопустимо; error[0] — причина.
     */
    public static String composeFileName(String rawName, String rawExt, String[] error) {
        String name = rawName == null ? "" : rawName.trim();
        String ext = rawExt == null ? "" : rawExt.trim();
        if (name.length() == 0) {
            setError(error, "Введи имя файла");
            return null;
        }
        String full;
        if (ext.length() == 0) {
            full = name;
        } else {
            if (!ext.startsWith(".")) {
                ext = "." + ext;
            }
            if (name.toLowerCase().endsWith(ext.toLowerCase())) {
                full = name;
            } else {
                full = name + ext;
            }
        }
        String reason = validateFileName(full);
        if (reason != null) {
            setError(error, reason);
            return null;
        }
        return full;
    }

    /** null, если имя допустимо, иначе текст ошибки. */
    public static String validateFileName(String name) {
        if (name == null) {
            return "Пустое имя";
        }
        String n = name.trim();
        if (n.length() == 0) {
            return "Пустое имя";
        }
        if (n.equals(".") || n.equals("..")) {
            return "Недопустимое имя";
        }
        if (n.contains("..")) {
            return "Имя не должно содержать ..";
        }
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (c < 32) {
                return "В имени есть недопустимые символы";
            }
            if (INVALID_NAME_CHARS.indexOf(c) >= 0) {
                return "Нельзя использовать символы \\ / : * ? \" < > |";
            }
        }
        if (n.endsWith(".") || n.endsWith(" ")) {
            return "Имя не должно заканчиваться точкой или пробелом";
        }
        return null;
    }

    private static void setError(String[] error, String message) {
        if (error != null && error.length > 0) {
            error[0] = message;
        }
    }

    private static void writeReadme(File file) {
        if (file.isFile()) {
            return;
        }
        FileWriter w = null;
        try {
            w = new FileWriter(file);
            w.write("Папки данных MAS (Android)\r\n");
            w.write("==========================\r\n\r\n");
            w.write("Это каталог, который игра видит как корень (config.basedir).\r\n");
            w.write("Сюда же смотрит проводник BIOS.\r\n\r\n");
            w.write("saves/        — сохранения и файл persistent\r\n");
            w.write("custom_bgm/   — своя музыка (ogg, mp3, opus)\r\n");
            w.write("characters/   — подарки .gift и файлы персонажей\r\n");
            w.write("chess_games/  — партии в шахматы\r\n");
            w.write("piano_songs/  — пользовательские json для пианино\r\n");
            w.write("log/          — журналы MAS\r\n\r\n");
            w.write("Импорт и экспорт — через кнопки проводника (системный выбор файла/папки).\r\n");
            w.write("Сохранения можно импортировать и экспортировать отдельно (zip, папка или файлы).\r\n");
            w.write("Просто скопированный с ПК persistent Ren'Py 8 может не принять из-за подписи.\r\n");
            w.write("В проводнике можно удалять файлы, создавать пустые (например monika.gift)\r\n");
            w.write("и открывать предпросмотр текста, картинок и HTML.\r\n");
            w.write("После возврата в игру список custom_bgm обновляется сам.\r\n");
            w.write("Подарки в characters/ Моника обычно замечает в обычном цикле комнаты.\r\n");
        } catch (IOException ignored) {
        } finally {
            if (w != null) {
                try {
                    w.close();
                } catch (IOException ignored) {
                }
            }
        }
    }
}
