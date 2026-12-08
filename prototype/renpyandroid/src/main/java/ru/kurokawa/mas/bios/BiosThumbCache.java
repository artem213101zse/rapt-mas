package ru.kurokawa.mas.bios;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import org.renpy.android.R;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Кэш и фоновая загрузка миниатюр для проводника и списка подарков.
 * Не декодирует на UI-потоке и не подставляет картинку в переиспользованный вид,
 * если запрос уже сменился.
 */
public final class BiosThumbCache {

    public interface Loader {
        Bitmap load();
    }

    private static final BiosThumbCache INSTANCE = new BiosThumbCache();

    private final LruCache<String, Bitmap> memory;
    private final ExecutorService pool;
    private final Handler main;

    public static BiosThumbCache get() {
        return INSTANCE;
    }

    private BiosThumbCache() {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024L / 8L);
        if (maxKb < 2048) {
            maxKb = 2048;
        }
        memory = new LruCache<String, Bitmap>(maxKb) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                if (value == null) {
                    return 1;
                }
                return Math.max(1, value.getByteCount() / 1024);
            }
        };
        pool = Executors.newFixedThreadPool(2);
        main = new Handler(Looper.getMainLooper());
    }

    public void bind(final ImageView view, final String key, final int fallbackRes,
            final Loader loader) {
        if (view == null) {
            return;
        }
        view.setTag(R.id.mas_bios_tag_thumb, key);
        if (key == null || loader == null) {
            view.setImageResource(fallbackRes);
            return;
        }
        Bitmap cached = memory.get(key);
        if (cached != null && !cached.isRecycled()) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageResource(fallbackRes);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = memory.get(key);
                if (bmp == null || bmp.isRecycled()) {
                    try {
                        bmp = loader.load();
                    } catch (Exception e) {
                        bmp = null;
                    }
                    if (bmp != null) {
                        memory.put(key, bmp);
                    }
                }
                final Bitmap ready = bmp;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        Object tag = view.getTag(R.id.mas_bios_tag_thumb);
                        if (key.equals(tag) && ready != null && !ready.isRecycled()) {
                            view.setImageBitmap(ready);
                        }
                    }
                });
            }
        });
    }

    /**
     * Миниатюра файла с диска или из APK-ассета. Слишком большие файлы пропускаются.
     */
    public void bindImageFile(final ImageView view, final Context context,
            final File disk, final String assetPath, final long sizeBytes,
            final int maxEdge, final int fallbackRes) {
        if (sizeBytes > BiosIo.THUMB_MAX_BYTES) {
            view.setTag(R.id.mas_bios_tag_thumb, null);
            view.setImageResource(fallbackRes);
            return;
        }
        final boolean fromDisk = disk != null && disk.isFile() && disk.length() > 0
                && disk.length() <= BiosIo.THUMB_MAX_BYTES;
        if (!fromDisk && (assetPath == null || assetPath.length() == 0)) {
            view.setTag(R.id.mas_bios_tag_thumb, null);
            view.setImageResource(fallbackRes);
            return;
        }
        String key;
        if (fromDisk) {
            key = "disk:" + disk.getAbsolutePath() + ":" + disk.length() + ":"
                    + disk.lastModified() + ":" + maxEdge;
        } else {
            key = "asset:" + assetPath + ":" + sizeBytes + ":" + maxEdge;
        }
        bind(view, key, fallbackRes, new Loader() {
            @Override
            public Bitmap load() {
                if (fromDisk) {
                    return BiosIo.decodeImage(disk, maxEdge);
                }
                return BiosIo.decodeAssetImage(context, assetPath, maxEdge);
            }
        });
    }
}
