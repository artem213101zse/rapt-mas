package ru.kurokawa.mas.bios;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.google.android.material.button.MaterialButton;

import org.renpy.android.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Установка официального архива DDLC: SAF, проводник или скачивание (ddlc.moe / itch.io).
 */
public class BiosDdlcActivity extends AppCompatActivity {

    private static final int REQ_PICK = 7101;
    private static final int REQ_EXPLORER = 7102;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private TextView statusView;
    private TextView logView;
    private TextView progressLine;
    private ProgressBar progressBar;
    private MaterialButton btnPick;
    private MaterialButton btnExplorer;
    private MaterialButton btnDownload;
    private MaterialButton btnCancel;
    private volatile boolean busy;
    private volatile boolean cancelRequested;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bios_ddlc);
        Toolbar toolbar = (Toolbar) findViewById(R.id.bios_toolbar);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            toolbar.setNavigationOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finish();
                }
            });
        }
        statusView = (TextView) findViewById(R.id.ddlc_status);
        logView = (TextView) findViewById(R.id.ddlc_log);
        progressLine = (TextView) findViewById(R.id.ddlc_progress_line);
        progressBar = (ProgressBar) findViewById(R.id.ddlc_progress);
        btnPick = (MaterialButton) findViewById(R.id.btn_ddlc_pick);
        btnExplorer = (MaterialButton) findViewById(R.id.btn_ddlc_explorer);
        btnDownload = (MaterialButton) findViewById(R.id.btn_ddlc_download);
        btnCancel = (MaterialButton) findViewById(R.id.btn_ddlc_cancel);
        if (btnPick != null) {
            btnPick.setAllCaps(false);
            btnPick.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pickArchive();
                }
            });
        }
        if (btnExplorer != null) {
            btnExplorer.setAllCaps(false);
            btnExplorer.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openExplorerPick();
                }
            });
        }
        if (btnDownload != null) {
            btnDownload.setAllCaps(false);
            btnDownload.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    downloadOfficial();
                }
            });
        }
        if (btnCancel != null) {
            btnCancel.setAllCaps(false);
            btnCancel.setVisibility(View.GONE);
            btnCancel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cancelRequested = true;
                    postLog(getString(R.string.mas_bios_ddlc_cancel_requested));
                }
            });
        }
        refreshStatus();
        appendLog("Можно выбрать ddlc-win.zip / .rpa, взять из проводника или скачать официальный архив.");
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    @Override
    protected void onDestroy() {
        cancelRequested = true;
        io.shutdownNow();
        super.onDestroy();
    }

    private void refreshStatus() {
        if (statusView != null) {
            statusView.setText(BiosDdlcInstaller.statusText(this));
        }
    }

    private void openExplorerPick() {
        if (busy) {
            return;
        }
        Intent intent = new Intent(this, FileExplorerActivity.class);
        intent.putExtra(FileExplorerActivity.EXTRA_DDLC_PICK, true);
        intent.putExtra(FileExplorerActivity.EXTRA_START_SUBDIR, "archives");
        startActivityForResult(intent, REQ_EXPLORER);
    }

    private void pickArchive() {
        if (busy) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                    "application/zip",
                    "application/x-zip-compressed",
                    "application/octet-stream",
                    "*/*"
            });
            startActivityForResult(
                    Intent.createChooser(intent, getString(R.string.mas_bios_ddlc_pick)),
                    REQ_PICK);
        } catch (Exception e) {
            Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void downloadOfficial() {
        if (busy) {
            return;
        }
        runJob(new Runnable() {
            @Override
            public void run() {
                File zip = null;
                try {
                    BiosPaths.ensureLayout(BiosDdlcActivity.this);
                    File archives = BiosPaths.archivesDir(BiosDdlcActivity.this);
                    if (!archives.isDirectory() && !archives.mkdirs()) {
                        throw new Exception("нет archives/");
                    }
                    zip = new File(archives, BiosDdlcInstaller.zipName(BiosDdlcActivity.this));
                    if (zip.isFile() && BiosDdlcInstaller.zipLooksLikeDdlc(zip)) {
                        postLog("уже есть " + zip.getName() + ", ставлю его");
                    } else {
                        String url = resolveDownloadUrl();
                        checkCancel();
                        postLog("скачиваю…");
                        downloadTo(url, zip);
                        checkCancel();
                        if (!BiosDdlcInstaller.zipLooksLikeDdlc(zip)) {
                            throw new Exception("скачанный файл не похож на ddlc-win.zip");
                        }
                    }
                    checkCancel();
                    boolean ok = BiosDdlcInstaller.installZip(BiosDdlcActivity.this, zip, listener());
                    postDone(ok);
                } catch (CancelledException e) {
                    postLog(getString(R.string.mas_bios_ddlc_cancelled));
                    if (zip != null && zip.isFile() && !BiosDdlcInstaller.zipLooksLikeDdlc(zip)) {
                        // noinspection ResultOfMethodCallIgnored
                        zip.delete();
                    }
                    postDone(false);
                } catch (Exception e) {
                    postLog("ошибка: " + e.getMessage());
                    postDone(false);
                }
            }
        });
    }

    private String resolveDownloadUrl() throws Exception {
        String[] directs = BiosDdlcInstaller.directUrls(this);
        for (int i = 0; i < directs.length; i++) {
            String u = directs[i];
            checkCancel();
            postLog("проверка " + u);
            if (DdlcItch.urlLooksLikeZip(u)) {
                return u;
            }
        }
        postLog("прямая ссылка недоступна, itch.io…");
        DdlcItch.ensureCookies();
        checkCancel();
        return DdlcItch.resolveZipUrl(
                BiosDdlcInstaller.itchGame(this),
                BiosDdlcInstaller.itchUpload(this));
    }

    private void downloadTo(String url, File dest) throws Exception {
        HttpURLConnection conn = null;
        InputStream in = null;
        OutputStream out = null;
        File partial = new File(dest.getAbsolutePath() + ".part");
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(60000);
            conn.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36");
            int code = conn.getResponseCode();
            if (code >= 400) {
                throw new Exception("HTTP " + code);
            }
            long total = conn.getContentLength();
            in = conn.getInputStream();
            File parent = dest.getParentFile();
            if (parent != null && !parent.isDirectory()) {
                parent.mkdirs();
            }
            out = new FileOutputStream(partial);
            byte[] buf = new byte[64 * 1024];
            long got = 0;
            int n;
            long lastUi = 0;
            while ((n = in.read(buf)) >= 0) {
                checkCancel();
                if (n == 0) {
                    continue;
                }
                out.write(buf, 0, n);
                got += n;
                long now = System.currentTimeMillis();
                if (now - lastUi > 250) {
                    lastUi = now;
                    int pct = total > 0 ? (int) ((got * 100L) / total) : 0;
                    String line = total > 0
                            ? ("скачано " + formatMb(got) + " / " + formatMb(total))
                            : ("скачано " + formatMb(got));
                    postProgress(pct, line);
                }
            }
            out.flush();
            out.close();
            out = null;
            if (dest.isFile()) {
                // noinspection ResultOfMethodCallIgnored
                dest.delete();
            }
            if (!partial.renameTo(dest)) {
                BiosDdlcInstaller.copyFile(partial, dest);
                // noinspection ResultOfMethodCallIgnored
                partial.delete();
            }
            postProgress(100, "скачано " + formatMb(got));
            postLog("файл: " + dest.getName() + " (" + formatMb(got) + ")");
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
            if (conn != null) {
                conn.disconnect();
            }
            if (cancelRequested && partial.isFile()) {
                // noinspection ResultOfMethodCallIgnored
                partial.delete();
            }
        }
    }

    private static String formatMb(long bytes) {
        if (bytes < 1024L * 1024L) {
            return (bytes / 1024L) + " КБ";
        }
        return String.format(java.util.Locale.US, "%.1f МБ", bytes / (1024.0 * 1024.0));
    }

    private void checkCancel() throws CancelledException {
        if (cancelRequested) {
            throw new CancelledException();
        }
    }

    private static final class CancelledException extends Exception {
        CancelledException() {
            super("cancelled");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        if (requestCode == REQ_EXPLORER) {
            final String path = data.getStringExtra(FileExplorerActivity.EXTRA_RESULT_PATH);
            if (path == null || path.length() == 0) {
                return;
            }
            runJob(new Runnable() {
                @Override
                public void run() {
                    try {
                        File dest = new File(path);
                        postLog("проводник: " + dest.getName());
                        boolean ok = BiosDdlcInstaller.installFile(
                                BiosDdlcActivity.this, dest, listener());
                        postDone(ok);
                    } catch (Exception e) {
                        postLog("ошибка: " + e.getMessage());
                        postDone(false);
                    }
                }
            });
            return;
        }
        if (requestCode != REQ_PICK) {
            return;
        }
        final Uri uri = data.getData();
        if (uri == null) {
            return;
        }
        runJob(new Runnable() {
            @Override
            public void run() {
                try {
                    File dest = copyUriToArchives(uri);
                    postLog("файл: " + dest.getName());
                    boolean ok = BiosDdlcInstaller.installFile(
                            BiosDdlcActivity.this, dest, listener());
                    postDone(ok);
                } catch (Exception e) {
                    postLog("ошибка: " + e.getMessage());
                    postDone(false);
                }
            }
        });
    }

    private File copyUriToArchives(Uri uri) throws Exception {
        BiosPaths.ensureLayout(this);
        File archives = BiosPaths.archivesDir(this);
        if (!archives.isDirectory() && !archives.mkdirs()) {
            throw new Exception("нет archives/");
        }
        String name = queryDisplayName(uri);
        name = safeName(name);
        File dest = new File(archives, name);
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new Exception("не открыть выбранный файл");
        }
        try {
            BiosDdlcInstaller.writeStream(in, dest);
        } finally {
            in.close();
        }
        return dest;
    }

    private String queryDisplayName(Uri uri) {
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(
                    uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null);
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
        return last == null ? "ddlc-pick.bin" : last;
    }

    private static String safeName(String name) {
        if (name == null || name.length() == 0) {
            return "ddlc-pick.bin";
        }
        return name.replace('/', '_').replace('\\', '_');
    }

    private BiosDdlcInstaller.Listener listener() {
        return new BiosDdlcInstaller.Listener() {
            @Override
            public void onStatus(String line) {
                postLog(line);
            }

            @Override
            public void onProgress(int done, int total, String name) {
                int pct = total > 0 ? (done * 100) / total : 0;
                postProgress(pct, "архив " + done + " / " + total + "  " + name);
            }
        };
    }

    private void runJob(final Runnable job) {
        busy = true;
        cancelRequested = false;
        setBusyUi(true);
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    job.run();
                } finally {
                    busy = false;
                    cancelRequested = false;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setBusyUi(false);
                            refreshStatus();
                        }
                    });
                }
            }
        });
    }

    private void setBusyUi(boolean on) {
        if (btnPick != null) {
            btnPick.setEnabled(!on);
        }
        if (btnExplorer != null) {
            btnExplorer.setEnabled(!on);
        }
        if (btnDownload != null) {
            btnDownload.setEnabled(!on);
        }
        if (btnCancel != null) {
            btnCancel.setVisibility(on ? View.VISIBLE : View.GONE);
            btnCancel.setEnabled(on);
        }
        if (progressBar != null) {
            progressBar.setVisibility(on ? View.VISIBLE : View.GONE);
            if (on) {
                progressBar.setProgress(0);
            }
        }
        if (progressLine != null) {
            progressLine.setVisibility(on ? View.VISIBLE : View.GONE);
        }
    }

    private void postLog(final String line) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                appendLog(line);
            }
        });
    }

    private void appendLog(String line) {
        if (logView == null) {
            return;
        }
        CharSequence old = logView.getText();
        if (old == null || old.length() == 0) {
            logView.setText(line);
        } else {
            logView.setText(old + "\n" + line);
        }
    }

    private void postProgress(final int pct, final String line) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (progressBar != null) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setIndeterminate(false);
                    progressBar.setMax(100);
                    progressBar.setProgress(pct > 100 ? 100 : Math.max(0, pct));
                }
                if (progressLine != null) {
                    progressLine.setVisibility(View.VISIBLE);
                    progressLine.setText(line);
                }
            }
        });
    }

    private void postDone(final boolean ok) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                refreshStatus();
                Toast.makeText(
                        BiosDdlcActivity.this,
                        getString(ok ? R.string.mas_bios_ddlc_done : R.string.mas_bios_ddlc_failed),
                        Toast.LENGTH_LONG).show();
            }
        });
    }
}