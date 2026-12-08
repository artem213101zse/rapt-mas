package ru.kurokawa.mas.bios;

import java.io.File;

/**
 * Элемент списка проводника: файл на диске и/или ресурс из APK.
 */
public final class ExplorerEntry {

    public final String name;
    public final boolean directory;
    public final File diskFile;
    public final String assetPath;
    public final boolean apkOnly;
    public final long size;
    public final long lastModified;

    private ExplorerEntry(String name, boolean directory, File diskFile, String assetPath,
            boolean apkOnly, long size, long lastModified) {
        this.name = name;
        this.directory = directory;
        this.diskFile = diskFile;
        this.assetPath = assetPath;
        this.apkOnly = apkOnly;
        this.size = size;
        this.lastModified = lastModified;
    }

    public static ExplorerEntry fromDisk(File root, File file) {
        boolean dir = file.isDirectory();
        return new ExplorerEntry(file.getName(), dir, file, null, false,
                dir ? 0 : file.length(), file.lastModified());
    }

    public static ExplorerEntry fromAsset(String name, File virtualDisk, String assetPath,
            boolean directory, long size) {
        return new ExplorerEntry(name, directory, virtualDisk, assetPath, true, size, 0);
    }

    public static ExplorerEntry virtualFolder(String name, File disk, String assetPath) {
        return new ExplorerEntry(name, true, disk, assetPath, !disk.isDirectory(), 0, 0);
    }

    public boolean canMutate() {
        return !apkOnly && diskFile != null && diskFile.exists();
    }

    public File fileForPreview() {
        if (apkOnly) {
            return null;
        }
        return diskFile;
    }
}
