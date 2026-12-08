package ru.kurokawa.mas.bios;

import android.graphics.Bitmap;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;

import org.renpy.android.R;

import java.io.File;

/**
 * Предпросмотр текста и картинок. HTML открывается в HtmlPreviewActivity.
 */
public class FilePreviewActivity extends AppCompatActivity {

    public static final String EXTRA_PATH = "path";
    public static final String EXTRA_ASSET_PATH = "asset_path";
    public static final String EXTRA_DISPLAY_NAME = "display_name";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_file_preview);

        MaterialToolbar toolbar = (MaterialToolbar) findViewById(R.id.bios_toolbar);
        setSupportActionBar(toolbar);
        toolbar.setNavigationOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        BiosSectionWindow.install(this, toolbar, findViewById(R.id.preview_body));

        String asset = getIntent() != null ? getIntent().getStringExtra(EXTRA_ASSET_PATH) : null;
        String display = getIntent() != null ? getIntent().getStringExtra(EXTRA_DISPLAY_NAME) : null;
        String path = getIntent() != null ? getIntent().getStringExtra(EXTRA_PATH) : null;
        File file = null;
        if (path != null && path.length() > 0) {
            file = BiosPaths.childInsideRoot(BiosPaths.dataRoot(this), new File(path));
        }
        if (file != null && file.isFile()) {
            toolbar.setTitle(file.getName());
            if (BiosIo.isImageFile(file)) {
                showImage(file);
            } else {
                showText(file);
            }
            return;
        }
        if (asset != null && asset.length() > 0) {
            if (display == null || display.length() == 0) {
                display = asset;
                int slash = display.lastIndexOf('/');
                if (slash >= 0) {
                    display = display.substring(slash + 1);
                }
                display = BiosAssetOverlay.stripAssetName(display);
            }
            toolbar.setTitle(display);
            File tmp = BiosAssetOverlay.copyAssetToCache(this, asset, display);
            if (tmp == null) {
                showError("Не удалось открыть ресурс из APK");
                return;
            }
            if (BiosIo.isImageFile(tmp) || BiosIo.isImageName(display)) {
                showImage(tmp);
            } else {
                showText(tmp);
            }
            return;
        }
        showError("Файл не указан");
    }

    private void showImage(File file) {
        findViewById(R.id.preview_text_scroll).setVisibility(View.GONE);
        TextView error = (TextView) findViewById(R.id.preview_error);
        ImageView image = (ImageView) findViewById(R.id.preview_image);
        Bitmap bitmap = BiosIo.decodeImage(file, 2048);
        if (bitmap == null) {
            showError("Не удалось открыть изображение");
            return;
        }
        error.setVisibility(View.GONE);
        image.setVisibility(View.VISIBLE);
        image.setImageBitmap(bitmap);
    }

    private void showText(final File file) {
        findViewById(R.id.preview_image).setVisibility(View.GONE);
        final TextView text = (TextView) findViewById(R.id.preview_text);
        final TextView error = (TextView) findViewById(R.id.preview_error);
        final View scroll = findViewById(R.id.preview_text_scroll);
        text.setText("Читаю файл…");
        scroll.setVisibility(View.VISIBLE);
        error.setVisibility(View.GONE);
        new Thread(new Runnable() {
            @Override
            public void run() {
                String content;
                try {
                    content = BiosIo.readTextLimited(file);
                } catch (Exception e) {
                    content = null;
                    final String msg = e.getMessage();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            showError("Не удалось прочитать файл" + (msg == null ? "" : ": " + msg));
                        }
                    });
                    return;
                }
                final String shown = content;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        error.setVisibility(View.GONE);
                        scroll.setVisibility(View.VISIBLE);
                        text.setText(shown == null || shown.length() == 0 ? "(пустой файл)" : shown);
                    }
                });
            }
        }, "bios-preview-text").start();
    }

    private void showError(String message) {
        findViewById(R.id.preview_text_scroll).setVisibility(View.GONE);
        findViewById(R.id.preview_image).setVisibility(View.GONE);
        TextView error = (TextView) findViewById(R.id.preview_error);
        error.setVisibility(View.VISIBLE);
        error.setText(message);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        BiosSectionWindow.install(this,
                findViewById(R.id.bios_toolbar),
                findViewById(R.id.preview_body));
    }
}
