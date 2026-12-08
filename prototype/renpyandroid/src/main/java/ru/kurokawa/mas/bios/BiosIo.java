package ru.kurokawa.mas.bios;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Общие операции проводника: копирование, zip, удаление, типы файлов.
 */
public final class BiosIo {

    public static final int TEXT_PREVIEW_LIMIT = 2 * 1024 * 1024;

    private static final String[] TEXT_EXT = new String[] {
            "txt", "log", "json", "rpy", "rpym", "xml", "md", "csv", "gift",
            "py", "ini", "cfg", "conf", "yml", "yaml", "toml", "css", "js",
            "properties", "nfo", "tsv", "lst", "srt", "vtt", "htm", "html",
            "sh", "bat", "cmd", "gitignore", "rtf"
    };

    private static final String[] IMAGE_EXT = new String[] {
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "jfif"
    };

    private static final String[] HTML_EXT = new String[] { "html", "htm" };

    private static final String[] AUDIO_EXT = new String[] {
            "ogg", "mp3", "opus", "flac", "wav", "m4a"
    };

    private static final String[] VIDEO_EXT = new String[] {
            "mp4", "webm", "mkv", "avi", "ogv", "mpg", "mpeg", "mov"
    };

    private static final String[] ZIP_EXT = new String[] {
            "zip", "rpa", "7z", "rar"
    };

    /** Больше этого размера превью не декодируем, только иконка типа. */
    public static final long THUMB_MAX_BYTES = 12L * 1024L * 1024L;

    private static final String[] JUNK_NAMES = new String[] {
            ".ds_store", "thumbs.db", "desktop.ini", "__macosx"
    };

    private BiosIo() {
    }

    public static String extensionOf(String name) {
        if (name == null) {
            return "";
        }
        String n = name.replace("\\", "/");
        int slash = n.lastIndexOf('/');
        if (slash >= 0) {
            n = n.substring(slash + 1);
        }
        int dot = n.lastIndexOf('.');
        if (dot <= 0 || dot == n.length() - 1) {
            return "";
        }
        return n.substring(dot + 1).toLowerCase(Locale.US);
    }

    public static boolean isHtmlFile(File file) {
        return file != null && file.isFile() && isIn(extensionOf(file.getName()), HTML_EXT);
    }

    public static boolean isImageFile(File file) {
        return file != null && file.isFile() && isIn(extensionOf(file.getName()), IMAGE_EXT);
    }

    /** Проверка по имени, если файл временный и расширение может не совпасть. */
    public static boolean isImageName(String name) {
        return name != null && isIn(extensionOf(name), IMAGE_EXT);
    }

    public static boolean isAudioFile(File file) {
        return file != null && isAudioName(file.getName());
    }

    public static boolean isAudioName(String name) {
        return name != null && isIn(extensionOf(name), AUDIO_EXT);
    }

    public static boolean isVideoName(String name) {
        return name != null && isIn(extensionOf(name), VIDEO_EXT);
    }

    public static boolean isZipName(String name) {
        return name != null && isIn(extensionOf(name), ZIP_EXT);
    }

    public static boolean isGiftName(String name) {
        return name != null && "gift".equals(extensionOf(name));
    }

    public static boolean isSaveLike(File file) {
        return file != null && file.isFile() && isSaveName(file.getName());
    }

    public static boolean isSaveName(String name) {
        if (name == null) {
            return false;
        }
        if ("persistent".equals(name) || name.endsWith(".save")) {
            return true;
        }
        return "sav".equals(extensionOf(name));
    }

    public static boolean isTextName(String name) {
        if (name == null) {
            return false;
        }
        return isIn(extensionOf(name), TEXT_EXT) || isIn(extensionOf(name), HTML_EXT);
    }

    public static boolean isTextFile(File file) {
        if (file == null || !file.isFile()) {
            return false;
        }
        if (isHtmlFile(file)) {
            return true;
        }
        String ext = extensionOf(file.getName());
        if (isIn(ext, TEXT_EXT)) {
            return true;
        }
        if (ext.length() > 0) {
            return false;
        }
        // Безымянное расширение: пробуем угадать простой текст, но не persistent.
        if ("persistent".equals(file.getName())) {
            return false;
        }
        return file.length() <= 256 * 1024 && looksLikeText(file);
    }

    public static boolean looksLikeText(File file) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            byte[] buf = new byte[8192];
            int n = in.read(buf);
            if (n <= 0) {
                return true;
            }
            int textish = 0;
            for (int i = 0; i < n; i++) {
                int b = buf[i] & 0xff;
                if (b == 0) {
                    return false;
                }
                if (b == 9 || b == 10 || b == 13 || (b >= 32 && b != 127)) {
                    textish++;
                }
            }
            return textish * 20 >= n * 19;
        } catch (IOException e) {
            return false;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (IOException ignored) {
            }
        }
    }

    public static String formatSize(long n) {
        if (n < 1024) {
            return n + " Б";
        }
        if (n < 1024 * 1024) {
            return String.format(Locale.US, "%.1f КБ", n / 1024.0);
        }
        return String.format(Locale.US, "%.1f МБ", n / (1024.0 * 1024.0));
    }

    public static String formatDate(long millis) {
        if (millis <= 0) {
            return "";
        }
        return new SimpleDateFormat("dd.MM.yyyy HH:mm", new Locale("ru")).format(new Date(millis));
    }

    public static String safeName(String name) {
        if (name == null) {
            return "";
        }
        String n = name.replace("\\", "/");
        int slash = n.lastIndexOf('/');
        if (slash >= 0) {
            n = n.substring(slash + 1);
        }
        if (".".equals(n) || "..".equals(n)) {
            return "";
        }
        return n;
    }

    public static boolean isJunkName(String name) {
        if (name == null) {
            return true;
        }
        String n = name.replace("\\", "/");
        if (n.endsWith("/")) {
            n = n.substring(0, n.length() - 1);
        }
        int slash = n.lastIndexOf('/');
        String last = slash >= 0 ? n.substring(slash + 1) : n;
        String first = slash >= 0 ? n.substring(0, indexOfSlash(n)) : n;
        String lowerLast = last.toLowerCase(Locale.US);
        String lowerFirst = first.toLowerCase(Locale.US);
        for (int i = 0; i < JUNK_NAMES.length; i++) {
            if (JUNK_NAMES[i].equals(lowerLast) || JUNK_NAMES[i].equals(lowerFirst)) {
                return true;
            }
        }
        return false;
    }

    private static int indexOfSlash(String n) {
        int i = n.indexOf('/');
        return i < 0 ? n.length() : i;
    }

    public static String queryDisplayName(ContentResolver cr, Uri uri) {
        if (cr == null || uri == null) {
            return "import.bin";
        }
        Cursor cursor = null;
        try {
            cursor = cr.query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && name.length() > 0) {
                    return name;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        String last = uri.getLastPathSegment();
        return last == null ? "import.bin" : last;
    }

    public static boolean copyUriToFile(ContentResolver cr, Uri uri, File dest) {
        if (cr == null || uri == null || dest == null) {
            return false;
        }
        InputStream in = null;
        FileOutputStream out = null;
        try {
            File parent = dest.getParentFile();
            if (parent != null && !parent.isDirectory()) {
                parent.mkdirs();
            }
            in = cr.openInputStream(uri);
            if (in == null) {
                return false;
            }
            out = new FileOutputStream(dest);
            copyStream(in, out);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
        }
    }

    public static boolean copyFileToUri(ContentResolver cr, File src, Uri dest) {
        if (cr == null || src == null || dest == null) {
            return false;
        }
        FileInputStream in = null;
        OutputStream out = null;
        try {
            in = new FileInputStream(src);
            out = cr.openOutputStream(dest);
            if (out == null) {
                return false;
            }
            copyStream(in, out);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
        }
    }

    public static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        out.flush();
    }

    public static boolean deleteRecursive(File file) {
        if (file == null) {
            return false;
        }
        if (file.isDirectory()) {
            File[] kids = file.listFiles();
            if (kids != null) {
                for (int i = 0; i < kids.length; i++) {
                    if (!deleteRecursive(kids[i])) {
                        return false;
                    }
                }
            }
        }
        return file.delete() || !file.exists();
    }

    /**
     * Распаковка zip в destDir. Если destDir — папка saves и в архиве
     * корневая папка saves/, её содержимое кладётся прямо сюда,
     * без вложенного saves/saves.
     */
    public static int extractZip(Context context, ContentResolver cr, Uri uri, File rootDir, File destDir) {
        if (context == null || cr == null || uri == null || destDir == null) {
            return 0;
        }
        File cache = context.getCacheDir();
        if (cache == null) {
            cache = destDir;
        }
        File tmp = null;
        int count = 0;
        try {
            tmp = File.createTempFile("mas-import-", ".zip", cache);
            if (!copyUriToFile(cr, uri, tmp)) {
                return 0;
            }
            count = extractZipFile(tmp, rootDir, destDir, BiosPaths.isSavesDirectory(rootDir, destDir));
        } catch (Exception e) {
            count = 0;
        } finally {
            if (tmp != null && tmp.exists()) {
                tmp.delete();
            }
        }
        return count;
    }

    public static int extractZipFile(File zipFile, File rootDir, File destDir, boolean flattenSavesRoot) {
        int count = 0;
        ZipFile zip = null;
        try {
            zip = new ZipFile(zipFile);
            // Если кладём в saves/, убираем корневой префикс saves/, чтобы не вышло saves/saves.
            boolean strip = flattenSavesRoot;
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String rawName = entry.getName();
                if (rawName == null) {
                    continue;
                }
                String name = rawName.replace("\\", "/");
                if (name.contains("..") || name.startsWith("/") || isJunkName(name)) {
                    continue;
                }
                if (strip) {
                    name = stripSavesPrefix(name);
                    if (name == null) {
                        continue;
                    }
                }
                if (name.length() == 0) {
                    continue;
                }
                File out = BiosPaths.childInsideRoot(rootDir, new File(destDir, name));
                if (out == null) {
                    continue;
                }
                if (entry.isDirectory() || name.endsWith("/")) {
                    out.mkdirs();
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.isDirectory()) {
                    parent.mkdirs();
                }
                InputStream in = zip.getInputStream(entry);
                FileOutputStream fos = null;
                try {
                    fos = new FileOutputStream(out);
                    copyStream(in, fos);
                } finally {
                    closeQuietly(in);
                    closeQuietly(fos);
                }
                count++;
            }
        } catch (Exception e) {
            return count;
        } finally {
            if (zip != null) {
                try {
                    zip.close();
                } catch (IOException ignored) {
                }
            }
        }
        return count;
    }

    /**
     * true, если все полезные записи лежат внутри корневой папки saves/.
     */
    public static boolean zipHasSavesRoot(ZipFile zip) {
        boolean sawSaves = false;
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = entry.getName();
            if (name == null) {
                continue;
            }
            name = name.replace("\\", "/");
            if (name.startsWith("/")) {
                name = name.substring(1);
            }
            if (name.length() == 0 || isJunkName(name)) {
                continue;
            }
            String first = name;
            int slash = name.indexOf('/');
            if (slash >= 0) {
                first = name.substring(0, slash);
            }
            if ("saves".equalsIgnoreCase(first)) {
                sawSaves = true;
            } else {
                return false;
            }
        }
        return sawSaves;
    }

    static String stripSavesPrefix(String name) {
        String n = name.replace("\\", "/");
        if (n.startsWith("/")) {
            n = n.substring(1);
        }
        if (n.equalsIgnoreCase("saves") || n.equalsIgnoreCase("saves/")) {
            return "";
        }
        if (n.length() >= 6 && n.substring(0, 6).equalsIgnoreCase("saves/")) {
            return n.substring(6);
        }
        return n;
    }

    public static int zipDirectory(File srcDir, OutputStream out) throws IOException {
        ZipOutputStream zip = null;
        int count = 0;
        try {
            zip = new ZipOutputStream(out);
            count = addDirToZip(zip, srcDir, "");
            zip.finish();
            zip.flush();
        } finally {
            closeQuietly(zip);
        }
        return count;
    }

    private static int addDirToZip(ZipOutputStream zip, File dir, String prefix) throws IOException {
        int count = 0;
        File[] kids = dir.listFiles();
        if (kids == null) {
            return 0;
        }
        byte[] buf = new byte[64 * 1024];
        for (int i = 0; i < kids.length; i++) {
            File child = kids[i];
            String name = prefix.length() == 0 ? child.getName() : prefix + "/" + child.getName();
            if (isJunkName(child.getName())) {
                continue;
            }
            if (child.isDirectory()) {
                ZipEntry dirEntry = new ZipEntry(name + "/");
                zip.putNextEntry(dirEntry);
                zip.closeEntry();
                count += addDirToZip(zip, child, name);
            } else if (child.isFile()) {
                ZipEntry entry = new ZipEntry(name);
                entry.setTime(child.lastModified());
                zip.putNextEntry(entry);
                FileInputStream in = new FileInputStream(child);
                try {
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        zip.write(buf, 0, n);
                    }
                } finally {
                    in.close();
                }
                zip.closeEntry();
                count++;
            }
        }
        return count;
    }

    /**
     * Импорт дерева SAF в destDir. Если dest — saves и выбранная папка
     * содержит корневой каталог saves/, содержимое расплющивается.
     */
    public static int importTree(ContentResolver cr, Uri tree, File rootDir, File destDir, boolean flattenSavesRoot) {
        if (Build.VERSION.SDK_INT < 21 || cr == null || tree == null || destDir == null) {
            return 0;
        }
        String rootId;
        try {
            rootId = DocumentsContract.getTreeDocumentId(tree);
        } catch (Exception e) {
            return 0;
        }
        if (flattenSavesRoot && BiosPaths.isSavesDirectory(rootDir, destDir)) {
            return importTreeFlattenSaves(cr, tree, rootId, rootDir, destDir);
        }
        return importTreeRecursive(cr, tree, rootId, rootDir, destDir);
    }

    private static int importTreeFlattenSaves(ContentResolver cr, Uri tree, String docId, File rootDir, File destDir) {
        List<TreeChild> kids = listChildren(cr, tree, docId);
        if (kids.isEmpty()) {
            return 0;
        }
        TreeChild savesChild = null;
        int useful = 0;
        for (int i = 0; i < kids.size(); i++) {
            TreeChild child = kids.get(i);
            if (isJunkName(child.name)) {
                continue;
            }
            useful++;
            if (child.dir && "saves".equalsIgnoreCase(child.name)) {
                savesChild = child;
            }
        }
        if (savesChild != null && useful == 1) {
            return importTreeRecursive(cr, tree, savesChild.id, rootDir, destDir);
        }
        int count = 0;
        for (int i = 0; i < kids.size(); i++) {
            TreeChild child = kids.get(i);
            if (isJunkName(child.name) || child.name.length() == 0) {
                continue;
            }
            if (child.dir && "saves".equalsIgnoreCase(child.name)) {
                count += importTreeRecursive(cr, tree, child.id, rootDir, destDir);
            } else if (child.dir) {
                File sub = BiosPaths.childInsideRoot(rootDir, new File(destDir, child.name));
                if (sub == null) {
                    continue;
                }
                if (!sub.isDirectory()) {
                    sub.mkdirs();
                }
                count += importTreeRecursive(cr, tree, child.id, rootDir, sub);
            } else {
                Uri childUri = DocumentsContract.buildDocumentUriUsingTree(tree, child.id);
                File out = BiosPaths.childInsideRoot(rootDir, new File(destDir, child.name));
                if (out != null && copyUriToFile(cr, childUri, out)) {
                    count++;
                }
            }
        }
        return count;
    }

    static int importTreeRecursive(ContentResolver cr, Uri tree, String docId, File rootDir, File destDir) {
        int count = 0;
        List<TreeChild> kids = listChildren(cr, tree, docId);
        for (int i = 0; i < kids.size(); i++) {
            TreeChild child = kids.get(i);
            if (child.name.length() == 0 || isJunkName(child.name)) {
                continue;
            }
            if (child.dir) {
                File sub = BiosPaths.childInsideRoot(rootDir, new File(destDir, child.name));
                if (sub == null) {
                    continue;
                }
                if (!sub.isDirectory()) {
                    sub.mkdirs();
                }
                count += importTreeRecursive(cr, tree, child.id, rootDir, sub);
            } else {
                Uri childUri = DocumentsContract.buildDocumentUriUsingTree(tree, child.id);
                File out = BiosPaths.childInsideRoot(rootDir, new File(destDir, child.name));
                if (out != null && copyUriToFile(cr, childUri, out)) {
                    count++;
                }
            }
        }
        return count;
    }

    private static List<TreeChild> listChildren(ContentResolver cr, Uri tree, String docId) {
        ArrayList<TreeChild> result = new ArrayList<TreeChild>();
        Uri children;
        try {
            children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        } catch (Exception e) {
            return result;
        }
        Cursor cursor = null;
        try {
            cursor = cr.query(children, new String[] {
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
            }, null, null, null);
            if (cursor == null) {
                return result;
            }
            while (cursor.moveToNext()) {
                TreeChild child = new TreeChild();
                child.id = cursor.getString(0);
                child.name = safeName(cursor.getString(1));
                String mime = cursor.getString(2);
                child.dir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                result.add(child);
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return result;
    }

    /**
     * Читает текст файла (до TEXT_PREVIEW_LIMIT) в UTF-8,
     * при большом числе «битых» символов пробует windows-1251.
     */
    public static String readTextLimited(File file) throws IOException {
        FileInputStream in = null;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            in = new FileInputStream(file);
            byte[] buf = new byte[16 * 1024];
            int total = 0;
            int n;
            boolean truncated = false;
            while ((n = in.read(buf)) != -1) {
                int allow = TEXT_PREVIEW_LIMIT - total;
                if (allow <= 0) {
                    truncated = true;
                    break;
                }
                int w = n < allow ? n : allow;
                out.write(buf, 0, w);
                total += w;
                if (w < n) {
                    truncated = true;
                    break;
                }
            }
            byte[] data = out.toByteArray();
            String utf = decode(data, "UTF-8");
            if (shouldPrefer1251(data, utf)) {
                utf = decode(data, "windows-1251");
            }
            if (truncated) {
                utf = utf + "\n\n… файл обрезан для предпросмотра (" + formatSize(file.length()) + ")";
            }
            return utf;
        } finally {
            closeQuietly(in);
            try {
                out.close();
            } catch (IOException ignored) {
            }
        }
    }

    public static Bitmap decodeImage(File file, int maxEdge) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        int w = bounds.outWidth;
        int h = bounds.outHeight;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = 1;
        if (w > 0 && h > 0 && maxEdge > 0) {
            int edge = Math.max(w, h);
            int sample = 1;
            while (edge / (sample * 2) >= maxEdge) {
                sample *= 2;
            }
            opts.inSampleSize = sample;
        }
        return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
    }

    /**
     * Декодирует картинку из APK-ассета, двумя проходами для inSampleSize.
     * Поток открывается заново, чтобы не зависеть от mark/reset.
     */
    public static Bitmap decodeAssetImage(android.content.Context context, String assetPath, int maxEdge) {
        if (context == null || assetPath == null || assetPath.length() == 0) {
            return null;
        }
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        java.io.InputStream in = null;
        try {
            in = BiosAssetOverlay.openAsset(context, assetPath);
            if (in == null) {
                return null;
            }
            android.graphics.BitmapFactory.decodeStream(in, null, bounds);
        } catch (Exception e) {
            return null;
        } finally {
            closeQuietly(in);
        }
        android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
        opts.inSampleSize = sampleFor(bounds.outWidth, bounds.outHeight, maxEdge);
        try {
            in = BiosAssetOverlay.openAsset(context, assetPath);
            if (in == null) {
                return null;
            }
            return android.graphics.BitmapFactory.decodeStream(in, null, opts);
        } catch (Exception e) {
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    public static int sampleFor(int w, int h, int maxEdge) {
        int sample = 1;
        if (w > 0 && h > 0 && maxEdge > 0) {
            int edge = Math.max(w, h);
            while (edge / (sample * 2) >= maxEdge) {
                sample *= 2;
            }
        }
        return sample;
    }

    public static String mimeForName(String name) {
        String ext = extensionOf(name);
        if (ext.length() == 0) {
            return "application/octet-stream";
        }
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (mime != null) {
            return mime;
        }
        if ("gift".equals(ext)) {
            return "text/plain";
        }
        return "application/octet-stream";
    }

    public static boolean nameLooksLikePersistent(String name) {
        String n = safeName(name);
        return "persistent".equals(n);
    }

    private static String decode(byte[] data, String charset) {
        try {
            return new String(data, Charset.forName(charset));
        } catch (Exception e) {
            return new String(data);
        }
    }

    private static boolean shouldPrefer1251(byte[] data, String utf) {
        if (data == null || data.length == 0 || utf == null) {
            return false;
        }
        // BOM UTF-8
        if (data.length >= 3 && (data[0] & 0xff) == 0xef && (data[1] & 0xff) == 0xbb && (data[2] & 0xff) == 0xbf) {
            return false;
        }
        int replacements = 0;
        for (int i = 0; i < utf.length(); i++) {
            if (utf.charAt(i) == '\uFFFD') {
                replacements++;
            }
        }
        if (replacements < 3) {
            return false;
        }
        int high = 0;
        for (int i = 0; i < data.length; i++) {
            if ((data[i] & 0xff) >= 0x80) {
                high++;
            }
        }
        return high > 0 && replacements * 8 >= high;
    }

    private static boolean isIn(String value, String[] set) {
        if (value == null) {
            return false;
        }
        for (int i = 0; i < set.length; i++) {
            if (set[i].equals(value)) {
                return true;
            }
        }
        return false;
    }

    static void closeQuietly(InputStream in) {
        if (in != null) {
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
    }

    static void closeQuietly(OutputStream out) {
        if (out != null) {
            try {
                out.close();
            } catch (Exception ignored) {
            }
        }
    }

    /** Копирует файл или дерево папки в dest (полный путь назначения). */
    public static boolean copyRecursive(File src, File dest) {
        if (src == null || dest == null || !src.exists()) {
            return false;
        }
        try {
            if (isSelfOrDescendant(src, dest)) {
                return false;
            }
            if (src.isDirectory()) {
                if (!dest.exists() && !dest.mkdirs()) {
                    return false;
                }
                if (!dest.isDirectory()) {
                    return false;
                }
                File[] kids = src.listFiles();
                if (kids == null) {
                    return true;
                }
                boolean ok = true;
                for (int i = 0; i < kids.length; i++) {
                    File child = kids[i];
                    if (child == null) {
                        continue;
                    }
                    if (!copyRecursive(child, new File(dest, child.getName()))) {
                        ok = false;
                    }
                }
                return ok;
            }
            File parent = dest.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                return false;
            }
            InputStream in = null;
            OutputStream out = null;
            try {
                in = new FileInputStream(src);
                out = new FileOutputStream(dest);
                copyStream(in, out);
                return true;
            } finally {
                closeQuietly(in);
                closeQuietly(out);
            }
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isSelfOrDescendant(File ancestor, File file) {
        if (ancestor == null || file == null) {
            return false;
        }
        try {
            String a = ancestor.getCanonicalPath();
            String b = file.getCanonicalPath();
            return b.equals(a) || b.startsWith(a + File.separator);
        } catch (Exception e) {
            return false;
        }
    }

    /** Если dest уже есть, возвращает «имя (1).ext», иначе dest. */
    public static File uniqueName(File dest) {
        if (dest == null || !dest.exists()) {
            return dest;
        }
        File parent = dest.getParentFile();
        String name = dest.getName();
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (!dest.isDirectory() && dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        for (int i = 1; i < 1000; i++) {
            File cand = new File(parent, base + " (" + i + ")" + ext);
            if (!cand.exists()) {
                return cand;
            }
        }
        return dest;
    }

    private static final class TreeChild {
        String id;
        String name;
        boolean dir;
    }
}
