package ru.kurokawa.mas.bios;

import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;

import org.renpy.android.R;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Проводник по getFilesDir() плюс ресурсы game/ из APK.
 */
public class FileExplorerActivity extends AppCompatActivity
        implements FileListAdapter.SelectionListener {

    public static final String EXTRA_START_SUBDIR = "start_subdir";
    /** Режим выбора архива DDLC: тап по zip/rpa возвращает путь установщику. */
    public static final String EXTRA_DDLC_PICK = "ddlc_pick";
    public static final String EXTRA_RESULT_PATH = "result_path";

    private static final int REQ_IMPORT_FILE = 6101;
    private static final int REQ_IMPORT_TREE = 6102;
    private static final int REQ_EXPORT = 6103;

    private File rootDir;
    private File currentDir;
    private TextView pathView;
    private TextView statusView;
    private TextView emptyView;
    private ListView listView;
    private GridView gridView;
    private View footer;
    private View barSelect;
    private View barPaste;
    private View btnCopy;
    private View btnCut;
    private View btnDelete;
    private View btnRename;
    private View btnPaste;
    private View btnCancelClip;
    private FileListAdapter adapter;
    private boolean askedRescan;
    private boolean gridMode;
    private SharedPreferences prefs;
    private final List<ExplorerEntry> clipboard = new ArrayList<ExplorerEntry>();
    private boolean clipboardCut;
    private boolean ddlcPick;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        BiosPaths.ensureLayout(this);
        rootDir = BiosPaths.dataRoot(this);
        currentDir = rootDir;
        String sub = getIntent() != null ? getIntent().getStringExtra(EXTRA_START_SUBDIR) : null;
        if (sub != null && sub.length() > 0) {
            File want = new File(rootDir, sub);
            File inside = BiosPaths.childInsideRoot(rootDir, want);
            if (inside != null && (inside.isDirectory() || BiosAssetOverlay.isVirtualGameFolder(rootDir, inside))) {
                currentDir = inside != null ? inside : want;
            } else if (inside != null && inside.isDirectory()) {
                currentDir = inside;
            }
        }
        ddlcPick = getIntent() != null && getIntent().getBooleanExtra(EXTRA_DDLC_PICK, false);
        if (ddlcPick && (sub == null || sub.length() == 0)) {
            File archives = BiosPaths.archivesDir(this);
            if (archives.isDirectory() || archives.mkdirs()) {
                currentDir = archives;
            }
        }

        setContentView(R.layout.activity_file_explorer);
        applyExplorerInsets();

        MaterialToolbar toolbar = (MaterialToolbar) findViewById(R.id.bios_toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(false);
            if (ddlcPick) {
                getSupportActionBar().setTitle(R.string.mas_bios_explorer_pick_ddlc);
            }
        }
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleExplorerBack();
            }
        });
        footer = findViewById(R.id.bios_footer);
        statusView = (TextView) findViewById(R.id.bios_status);
        BiosSectionWindow.install(this, toolbar, footer);

        pathView = (TextView) findViewById(R.id.bios_path);
        emptyView = (TextView) findViewById(R.id.bios_empty);
        listView = (ListView) findViewById(R.id.bios_list);
        gridView = (GridView) findViewById(R.id.bios_grid);
        barSelect = findViewById(R.id.bios_bar_select);
        barPaste = findViewById(R.id.bios_bar_paste);

        prefs = getSharedPreferences("mas_bios", MODE_PRIVATE);
        gridMode = prefs.getBoolean("explorer_grid", false);

        adapter = new FileListAdapter(this);
        adapter.setSelectionListener(this);
        adapter.setGridMode(gridMode);

        AdapterView.OnItemClickListener click = new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                onEntryClick(adapter.getItem(position));
            }
        };
        AdapterView.OnItemLongClickListener longClick = new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                onEntryLongClick(adapter.getItem(position));
                return true;
            }
        };
        listView.setOnItemClickListener(click);
        listView.setOnItemLongClickListener(longClick);
        gridView.setOnItemClickListener(click);
        gridView.setOnItemLongClickListener(longClick);

        btnCopy = bindBarButton(R.id.btn_bar_copy, R.drawable.ic_bios_copy, R.string.mas_bios_copy, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copySelected(false);
            }
        });
        btnCut = bindBarButton(R.id.btn_bar_cut, R.drawable.ic_bios_cut, R.string.mas_bios_cut, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copySelected(true);
            }
        });
        btnDelete = bindBarButton(R.id.btn_bar_delete, R.drawable.ic_bios_delete, R.string.mas_bios_delete, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmDeleteSelected();
            }
        });
        btnRename = bindBarButton(R.id.btn_bar_rename, R.drawable.ic_bios_rename, R.string.mas_bios_rename, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ExplorerEntry one = adapter.firstSelected();
                if (one != null) {
                    showRenameDialog(one);
                }
            }
        });
        btnPaste = bindBarButton(R.id.btn_bar_paste, R.drawable.ic_bios_paste, R.string.mas_bios_paste, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pasteClipboard();
            }
        });
        btnCancelClip = bindBarButton(R.id.btn_bar_cancel, R.drawable.ic_bios_cancel, R.string.mas_bios_clipboard_cancel, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearClipboard();
            }
        });

        refreshList();
        updateActionBars();
    }

    private View bindBarButton(int includeId, int iconRes, int labelRes, View.OnClickListener listener) {
        View v = findViewById(includeId);
        if (v == null) {
            return null;
        }
        ImageView icon = (ImageView) v.findViewById(R.id.bar_icon);
        TextView label = (TextView) v.findViewById(R.id.bar_label);
        if (icon != null) {
            icon.setImageResource(iconRes);
        }
        if (label != null) {
            label.setText(labelRes);
        }
        v.setOnClickListener(listener);
        return v;
    }

    /** Учитываем status/nav bar, чтобы toolbar и нижние кнопки не уходили под системные панели. */
    private void applyExplorerInsets() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        final View root = findViewById(R.id.bios_explorer_root);
        if (root == null) {
            return;
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, new androidx.core.view.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsetsCompat onApplyWindowInsets(View v, WindowInsetsCompat insets) {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            }
        });
        ViewCompat.requestApplyInsets(root);
    }
    private void onEntryClick(ExplorerEntry entry) {
        if (entry == null) {
            return;
        }
        // В режиме выделения нажатие только меняет галочку, не открывает.
        if (adapter.isSelectionMode()) {
            adapter.toggle(entry);
            return;
        }
        if (entry.directory) {
            currentDir = entry.diskFile != null ? entry.diskFile : new File(currentDir, entry.name);
            refreshList();
            return;
        }
        if (ddlcPick && isDdlcCandidate(entry.name)) {
            returnDdlcPath(entry.diskFile);
            return;
        }
        openPreview(entry);
    }

    private static boolean isDdlcCandidate(String name) {
        if (name == null) {
            return false;
        }
        String low = name.toLowerCase(Locale.US);
        return low.endsWith(".zip") || low.endsWith(".rpa");
    }

    private void returnDdlcPath(File file) {
        if (file == null || !file.isFile()) {
            toast("Нет файла");
            return;
        }
        Intent data = new Intent();
        data.putExtra(EXTRA_RESULT_PATH, file.getAbsolutePath());
        setResult(RESULT_OK, data);
        finish();
    }

    private void onEntryLongClick(ExplorerEntry entry) {
        if (entry == null) {
            return;
        }
        if (!adapter.isSelectionMode()) {
            // Режим + первая галочка одним шагом (иначе onSelectionChanged сбросит пустой режим).
            adapter.beginSelection(entry);
        } else {
            adapter.setChecked(entry, true);
        }
    }

    @Override
    public void onSelectionChanged() {
        if (adapter.isSelectionMode() && adapter.getSelectedCount() == 0) {
            adapter.setSelectionMode(false);
        }
        updateActionBars();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_file_explorer, menu);
        // Иконки в выпадающем меню иначе скрываются, даже если они заданы в XML.
        if (menu instanceof androidx.appcompat.view.menu.MenuBuilder) {
            ((androidx.appcompat.view.menu.MenuBuilder) menu).setOptionalIconsVisible(true);
        }
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem view = menu.findItem(R.id.action_view_mode);
        if (view != null) {
            if (gridMode) {
                view.setIcon(R.drawable.ic_bios_view_list);
                view.setTitle(R.string.mas_bios_view_list);
            } else {
                view.setIcon(R.drawable.ic_bios_view_grid);
                view.setTitle(R.string.mas_bios_view_grid);
            }
        }
        MenuItem up = menu.findItem(R.id.action_up);
        if (up != null) {
            boolean canUp = canGoUp();
            up.setVisible(canUp);
            up.setEnabled(canUp);
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home || id == R.id.action_close) {
            // Крестик: сначала выйти из выделения, потом закрыть проводник.
            if (adapter != null && (adapter.isSelectionMode() || adapter.getSelectedCount() > 0)) {
                adapter.setSelectionMode(false);
                return true;
            }
            closeExplorer();
            return true;
        }
        if (id == R.id.action_view_mode) {
            gridMode = !gridMode;
            prefs.edit().putBoolean("explorer_grid", gridMode).apply();
            adapter.setGridMode(gridMode);
            refreshList();
            invalidateOptionsMenu();
            return true;
        }
        if (id == R.id.action_up) {
            goUp();
            return true;
        }
        if (id == R.id.action_create) {
            showCreateFileDialog();
            return true;
        }
        if (id == R.id.action_import_file) {
            pickImportFile();
            return true;
        }
        if (id == R.id.action_import_folder) {
            pickImportTree();
            return true;
        }
        if (id == R.id.action_export) {
            pickExport();
            return true;
        }

        if (id == R.id.action_refresh) {
            refreshList();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        if (!askedRescan) {
            BiosBridge.requestRescan();
            askedRescan = true;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        handleExplorerBack();
    }

    /**
     * Системная кнопка «Назад»: сначала выход из выделения, затем вверх
     * по папкам; в корне данных закрывает проводник.
     */
    private void handleExplorerBack() {
        if (adapter != null && (adapter.isSelectionMode() || adapter.getSelectedCount() > 0)) {
            adapter.setSelectionMode(false);
            return;
        }
        if (canGoUp()) {
            goUp();
            return;
        }
        closeExplorer();
    }

    private boolean canGoUp() {
        if (currentDir == null || rootDir == null) {
            return false;
        }
        try {
            if (currentDir.getCanonicalFile().equals(rootDir.getCanonicalFile())) {
                return false;
            }
        } catch (Exception e) {
            if (currentDir.getAbsolutePath().equals(rootDir.getAbsolutePath())) {
                return false;
            }
        }
        File parent = currentDir.getParentFile();
        return parent != null && BiosPaths.childInsideRoot(rootDir, parent) != null;
    }

    private void goUp() {
        if (!canGoUp()) {
            toast("Это корень данных игры");
            return;
        }
        File parent = currentDir.getParentFile();
        File inside = parent == null ? null : BiosPaths.childInsideRoot(rootDir, parent);
        if (inside == null) {
            toast("Нельзя выйти выше корня");
            return;
        }
        currentDir = inside;
        if (adapter != null) {
            adapter.setSelectionMode(false);
        }
        refreshList();
    }

    private void closeExplorer() {
        if (!askedRescan) {
            BiosBridge.requestRescan();
            askedRescan = true;
        }
        finish();
    }

    private void refreshList() {
        if (currentDir == null) {
            currentDir = rootDir;
        }
        invalidateOptionsMenu();
        pathView.setText("Данные: " + BiosPaths.relativeTo(rootDir, currentDir));
        List<ExplorerEntry> listed = BiosAssetOverlay.listMerged(this, rootDir, currentDir);
        adapter.setItems(listed);
        boolean empty = listed.isEmpty();
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        applyGridColumns();
        if (gridMode) {
            listView.setAdapter(null);
            listView.setVisibility(View.GONE);
            if (gridView.getAdapter() != adapter) {
                gridView.setAdapter(adapter);
            }
            gridView.setVisibility(empty ? View.GONE : View.VISIBLE);
        } else {
            gridView.setAdapter(null);
            gridView.setVisibility(View.GONE);
            if (listView.getAdapter() != adapter) {
                listView.setAdapter(adapter);
            }
            listView.setVisibility(empty ? View.GONE : View.VISIBLE);
        }
        if (adapter.getSelectedCount() == 0 && !adapter.isSelectionMode()) {
            if (BiosPaths.isSavesDirectory(rootDir, currentDir)) {
                statusView.setText("Папка сохранений. «Умный импорт» разложит сейвы сюда и подпишет persistent.");
            } else if (BiosPaths.isCharactersDirectory(rootDir, currentDir)) {
                statusView.setText("Папка подарков. Меню «Создать файл» подставит расширение .gift.");
            } else if (BiosAssetOverlay.isGamePath(rootDir, currentDir)) {
                statusView.setText("Папка game: файлы с диска и ресурсы из APK (только чтение). Дисковые перекрывают одноимённые из APK.");
            } else {
                statusView.setText(R.string.mas_bios_status_hint);
            }
        }
    }

    private void openPreview(ExplorerEntry entry) {
        if (entry == null || entry.directory) {
            return;
        }
        String name = entry.name;
        boolean html = looks(name, new String[] { "html", "htm" });
        boolean image = looks(name, new String[] { "png", "jpg", "jpeg", "gif", "webp", "bmp" });
        boolean text = html || image || BiosIo.isTextFile(new File(name))
                || looks(name, new String[] { "txt", "log", "json", "rpy", "xml", "md", "csv", "gift", "py" });
        if (entry.apkOnly) {
            if (!html && !image && !text && entry.diskFile != null) {
                // sniff not possible without opening; try text/html/image by ext only
            }
        } else if (entry.diskFile != null && entry.diskFile.isFile()) {
            html = BiosIo.isHtmlFile(entry.diskFile);
            image = BiosIo.isImageFile(entry.diskFile);
            text = html || image || BiosIo.isTextFile(entry.diskFile);
        }
        if (html) {
            Intent intent = new Intent(this, FilePreviewActivity.class);
            putPreviewExtras(intent, entry);
            startActivity(intent);
            return;
        }
        if (image || text) {
            Intent intent = new Intent(this, FilePreviewActivity.class);
            putPreviewExtras(intent, entry);
            startActivity(intent);
            return;
        }
        statusView.setText("«" + name + "» — предпросмотр этого типа недоступен.");
    }

    private void putPreviewExtras(Intent intent, ExplorerEntry entry) {
        if (entry.diskFile != null && entry.diskFile.isFile()) {
            intent.putExtra(FilePreviewActivity.EXTRA_PATH, entry.diskFile.getAbsolutePath());
        }
        if (entry.apkOnly && entry.assetPath != null) {
            intent.putExtra(FilePreviewActivity.EXTRA_ASSET_PATH, entry.assetPath);
            intent.putExtra(FilePreviewActivity.EXTRA_DISPLAY_NAME, entry.name);
        }
    }

    private static boolean looks(String name, String[] ext) {
        String e = BiosIo.extensionOf(name);
        for (int i = 0; i < ext.length; i++) {
            if (ext[i].equals(e)) {
                return true;
            }
        }
        return false;
    }

    private void showEntryActions(final ExplorerEntry entry) {
        ArrayList<String> items = new ArrayList<String>();
        final ArrayList<String> cmds = new ArrayList<String>();
        if (canMutate(entry)) {
            items.add("Удалить");
            cmds.add("delete");
            items.add("Переименовать");
            cmds.add("rename");
        }
        if (entry.canMutate() && !entry.directory) {
            items.add("Экспортировать");
            cmds.add("export");
        }
        if (items.isEmpty()) {
            toast(entry.apkOnly ? "Это ресурс из APK: только просмотр" : "Это нельзя изменить");
            return;
        }
        adapter.setChecked(entry, true);
        new AlertDialog.Builder(this)
                .setTitle(entry.name)
                .setItems(items.toArray(new CharSequence[items.size()]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String cmd = cmds.get(which);
                        if ("delete".equals(cmd)) {
                            confirmDeleteSelected();
                        } else if ("rename".equals(cmd)) {
                            showRenameDialog(entry);
                        } else if ("export".equals(cmd)) {
                            pickExport();
                        }
                    }
                })
                .setNegativeButton(R.string.mas_bios_cancel, null)
                .show();
    }

    private boolean canMutate(ExplorerEntry entry) {
        if (entry == null || !entry.canMutate()) {
            return false;
        }
        return !BiosPaths.isProtectedPath(rootDir, entry.diskFile);
    }

    private void confirmDeleteSelected() {
        List<ExplorerEntry> selected = adapter.getSelected();
        final ArrayList<ExplorerEntry> targets = new ArrayList<ExplorerEntry>();
        int skipped = 0;
        for (int i = 0; i < selected.size(); i++) {
            ExplorerEntry e = selected.get(i);
            if (canMutate(e)) {
                targets.add(e);
            } else {
                skipped++;
            }
        }
        if (targets.isEmpty()) {
            toast(skipped > 0
                    ? "Нельзя удалить корень, рабочие папки или ресурсы из APK"
                    : "Нечего удалять");
            return;
        }
        boolean anyDir = false;
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).directory) {
                anyDir = true;
                break;
            }
        }
        String message;
        if (targets.size() == 1) {
            ExplorerEntry e = targets.get(0);
            if (e.directory) {
                message = "Удалить папку «" + e.name + "» и всё её содержимое?\nЭто нельзя отменить.";
            } else {
                message = "Удалить файл «" + e.name + "»?";
            }
        } else {
            message = "Удалить выбранное (" + targets.size() + ")?";
            if (anyDir) {
                message += "\nПапки удаляются вместе со всем содержимым. Это нельзя отменить.";
            }
            if (skipped > 0) {
                message += "\nПропущено защищённых или из APK: " + skipped;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.mas_bios_delete)
                .setMessage(message)
                .setPositiveButton(R.string.mas_bios_delete, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int ok = 0;
                        int fail = 0;
                        for (int i = 0; i < targets.size(); i++) {
                            File f = targets.get(i).diskFile;
                            if (BiosIo.deleteRecursive(f)) {
                                ok++;
                            } else {
                                fail++;
                            }
                        }
                        adapter.clearSelection();
                        toast("Удалено: " + ok + (fail > 0 ? ", ошибок: " + fail : ""));
                        refreshList();
                    }
                })
                .setNegativeButton(R.string.mas_bios_cancel, null)
                .show();
    }

    private void showRenameDialog(final ExplorerEntry entry) {
        if (!canMutate(entry)) {
            toast(entry != null && entry.apkOnly
                    ? "Ресурс из APK переименовать нельзя"
                    : "Это нельзя переименовать");
            return;
        }
        final EditText input = new EditText(this);
        input.setText(entry.name);
        input.setSelection(entry.name.length());
        new AlertDialog.Builder(this)
                .setTitle(R.string.mas_bios_rename)
                .setView(input)
                .setPositiveButton(R.string.mas_bios_ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String raw = input.getText() == null ? "" : input.getText().toString();
                        tryRename(entry, raw);
                    }
                })
                .setNegativeButton(R.string.mas_bios_cancel, null)
                .show();
    }

    private void tryRename(final ExplorerEntry entry, String raw) {
        String name = raw == null ? "" : raw.trim();
        String reason = BiosPaths.validateFileName(name);
        if (reason != null) {
            toast(reason);
            return;
        }
        if (name.equals(entry.name)) {
            return;
        }
        File dest = BiosPaths.childInsideRoot(rootDir, new File(currentDir, name));
        if (dest == null) {
            toast("Нельзя выйти за корень данных");
            return;
        }
        if (BiosPaths.isProtectedPath(rootDir, dest) && !dest.exists()) {
            // переименование В имя рабочей папки не нужно блокировать, если это файл
        }
        if (dest.exists()) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.mas_bios_overwrite)
                    .setMessage("«" + name + "» уже есть. Заменить?")
                    .setPositiveButton(R.string.mas_bios_overwrite, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            File d = new File(currentDir, name);
                            if (d.exists() && !BiosIo.deleteRecursive(d)) {
                                toast("Не удалось освободить имя");
                                return;
                            }
                            doRename(entry.diskFile, d);
                        }
                    })
                    .setNegativeButton(R.string.mas_bios_cancel, null)
                    .show();
            return;
        }
        doRename(entry.diskFile, dest);
    }

    private void doRename(File src, File dest) {
        dest = BiosPaths.childInsideRoot(rootDir, dest);
        if (src == null || dest == null) {
            toast("Переименование не удалось");
            return;
        }
        if (BiosPaths.isProtectedPath(rootDir, src)) {
            toast("Это нельзя переименовать");
            return;
        }
        if (src.renameTo(dest)) {
            adapter.clearSelection();
            toast("Переименовано: " + dest.getName());
            refreshList();
        } else {
            toast("Не удалось переименовать");
        }
    }

    private void showCreateFileDialog() {
        if (currentDir == null || (!currentDir.isDirectory() && !currentDir.mkdirs())) {
            toast("В этой папке нельзя создать файл (возможно, это только ресурс APK)");
            return;
        }
        View body = LayoutInflater.from(this).inflate(R.layout.dialog_create_file, null);
        final EditText nameInput = (EditText) body.findViewById(R.id.input_name);
        final EditText extInput = (EditText) body.findViewById(R.id.input_ext);
        if (BiosPaths.isCharactersDirectory(rootDir, currentDir)) {
            extInput.setText(".gift");
            nameInput.setHint("monika");
        }
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.mas_bios_create_file)
                .setView(body)
                .setPositiveButton(R.string.mas_bios_create, null)
                .setNegativeButton(R.string.mas_bios_cancel, null)
                .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String namePart = nameInput.getText() == null ? "" : nameInput.getText().toString();
                        String extPart = extInput.getText() == null ? "" : extInput.getText().toString();
                        if (tryCreateFile(namePart, extPart)) {
                            dialog.dismiss();
                        }
                    }
                });
            }
        });
        dialog.show();
    }

    private boolean tryCreateFile(String rawName, String rawExt) {
        String[] error = new String[1];
        final String name = BiosPaths.composeFileName(rawName, rawExt, error);
        if (name == null) {
            toast(error[0] != null ? error[0] : "Недопустимое имя");
            return false;
        }
        File dest = BiosPaths.childInsideRoot(rootDir, new File(currentDir, name));
        if (dest == null) {
            toast("Нельзя создать файл вне корня данных");
            return false;
        }
        if (dest.isDirectory()) {
            toast("Уже есть папка с таким именем");
            return false;
        }
        if (dest.exists()) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.mas_bios_overwrite)
                    .setMessage("Файл «" + name + "» уже есть. Заменить пустым?")
                    .setPositiveButton(R.string.mas_bios_overwrite, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            writeEmptyFile(new File(currentDir, name), true);
                        }
                    })
                    .setNegativeButton(R.string.mas_bios_cancel, null)
                    .show();
            return true;
        }
        return writeEmptyFile(dest, false);
    }

    private boolean writeEmptyFile(File dest, boolean overwrite) {
        dest = BiosPaths.childInsideRoot(rootDir, dest);
        if (dest == null) {
            toast("Нельзя создать файл вне корня данных");
            return false;
        }
        try {
            File parent = dest.getParentFile();
            if (parent != null && !parent.isDirectory()) {
                parent.mkdirs();
            }
            if (overwrite && dest.exists() && dest.isFile()) {
                java.io.FileOutputStream out = new java.io.FileOutputStream(dest, false);
                out.close();
            } else if (!dest.exists()) {
                if (!dest.createNewFile()) {
                    toast("Не удалось создать файл");
                    return false;
                }
            } else {
                toast("Не удалось создать файл");
                return false;
            }
            toast("Создан файл: " + dest.getName());
            refreshList();
            return true;
        } catch (Exception e) {
            toast("Не удалось создать файл: " + e.getMessage());
            return false;
        }
    }

    private void pickImportFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_IMPORT_FILE);
        } catch (Exception e) {
            toast("Пикер файла не открылся: " + e.getMessage());
        }
    }

    private void pickImportTree() {
        if (Build.VERSION.SDK_INT < 21) {
            toast("Выбор папки нужен Android 5+");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_IMPORT_TREE);
        } catch (Exception e) {
            toast("Пикер папки не открылся: " + e.getMessage());
        }
    }

    private void pickExport() {
        ExplorerEntry selected = adapter.getSelectedCount() == 1 ? adapter.firstSelected() : null;
        if (selected == null || selected.directory || selected.diskFile == null || !selected.diskFile.isFile()) {
            toast("Выбери один файл на диске (не из APK)");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE, selected.name);
        try {
            startActivityForResult(intent, REQ_EXPORT);
        } catch (Exception e) {
            toast("Пикер экспорта не открылся: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        // Умный импорт и импорт сейвов в этом срезе отключены.
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        if (requestCode == REQ_IMPORT_FILE) {
            int count = 0;
            File last = null;
            if (data.getClipData() != null) {
                int n = data.getClipData().getItemCount();
                for (int i = 0; i < n; i++) {
                    File got = importOneUriToFile(data.getClipData().getItemAt(i).getUri());
                    if (got != null) {
                        count++;
                        last = got;
                    }
                }
            } else if (data.getData() != null) {
                File got = importOneUriToFile(data.getData());
                if (got != null) {
                    count++;
                    last = got;
                }
            }
            statusView.setText("Импорт в эту папку: " + count);
            maybeSignIfImportedToSaves(count);
            refreshList();
            if (ddlcPick && last != null && isDdlcCandidate(last.getName())) {
                returnDdlcPath(last);
            }
        } else if (requestCode == REQ_IMPORT_TREE) {
            Uri tree = data.getData();
            int count = 0;
            if (tree != null) {
                try {
                    getContentResolver().takePersistableUriPermission(
                            tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                }
                if (!currentDir.isDirectory()) {
                    currentDir.mkdirs();
                }
                boolean flatten = BiosPaths.isSavesDirectory(rootDir, currentDir);
                count = BiosIo.importTree(getContentResolver(), tree, rootDir, currentDir, flatten);
            }
            statusView.setText("Импорт папки сюда: файлов " + count);
            maybeSignIfImportedToSaves(count);
            refreshList();
        } else if (requestCode == REQ_EXPORT) {
            Uri dest = data.getData();
            ExplorerEntry selected = adapter.firstSelected();
            if (dest != null && selected != null && selected.diskFile != null) {
                boolean ok = BiosIo.copyFileToUri(getContentResolver(), selected.diskFile, dest);
                statusView.setText(ok ? "Экспорт: " + selected.name : "Экспорт не удался");
            }
        }
    }



    private File importOneUriToFile(Uri uri) {
        if (uri == null || currentDir == null) {
            return null;
        }
        if (!currentDir.isDirectory() && !currentDir.mkdirs()) {
            return null;
        }
        String name = BiosIo.safeName(BiosIo.queryDisplayName(getContentResolver(), uri));
        if (name.length() == 0) {
            name = "import.bin";
        }
        // В режиме выбора DDLC zip/rpa копируем файл как есть, не распаковывая.
        if (ddlcPick && isDdlcCandidate(name)) {
            File dest = BiosPaths.childInsideRoot(rootDir, new File(currentDir, name));
            if (dest == null) {
                return null;
            }
            if (BiosIo.copyUriToFile(getContentResolver(), uri, dest)) {
                return dest;
            }
            return null;
        }
        if (name.toLowerCase(Locale.US).endsWith(".zip")) {
            int n = BiosIo.extractZip(this, getContentResolver(), uri, rootDir, currentDir);
            return n > 0 ? currentDir : null;
        }
        File dest = BiosPaths.childInsideRoot(rootDir, new File(currentDir, name));
        if (dest == null) {
            return null;
        }
        if (BiosIo.copyUriToFile(getContentResolver(), uri, dest)) {
            return dest;
        }
        return null;
    }


    private void applyGridColumns() {
        if (gridView == null) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        if (density <= 0f) {
            density = 1f;
        }
        int dp = (int) (getResources().getDisplayMetrics().widthPixels / density);
        int cols = dp / 104;
        if (cols < 3) {
            cols = 3;
        }
        if (cols > 8) {
            cols = 8;
        }
        gridView.setNumColumns(cols);
    }

    private void setBarEnabled(View btn, boolean enabled) {
        if (btn == null) {
            return;
        }
        btn.setEnabled(enabled);
        btn.setAlpha(enabled ? 1f : 0.38f);
    }

    private void updateActionBars() {
        boolean selecting = adapter != null && adapter.isSelectionMode();
        int n = adapter == null ? 0 : adapter.getSelectedCount();
        if (getSupportActionBar() != null) {
            if (selecting && n > 0) {
                getSupportActionBar().setSubtitle(getString(R.string.mas_bios_selected, n));
            } else if (!clipboard.isEmpty()) {
                getSupportActionBar().setSubtitle(clipboardCut
                        ? "Вырезано: " + clipboard.size()
                        : "Скопировано: " + clipboard.size());
            } else {
                getSupportActionBar().setSubtitle(null);
            }
        }
        boolean showSelect = selecting && n > 0;
        boolean showPaste = (!selecting || n == 0) && !clipboard.isEmpty();
        if (barSelect != null) {
            barSelect.setVisibility(showSelect ? View.VISIBLE : View.GONE);
        }
        if (barPaste != null) {
            barPaste.setVisibility(showPaste ? View.VISIBLE : View.GONE);
        }
        // Длинная подсказка не должна выталкивать кнопки: прячем, пока видна action-панель.
        if (statusView != null) {
            statusView.setVisibility(showSelect || showPaste ? View.GONE : View.VISIBLE);
        }
        if (selecting && n > 0) {
            List<ExplorerEntry> selected = adapter.getSelected();
            int mutable = 0;
            for (int i = 0; i < selected.size(); i++) {
                if (canMutate(selected.get(i))) {
                    mutable++;
                }
            }
            // Копировать можно и ресурсы из APK (на диск). Вырезать/удалить/переименовать — только диск.
            setBarEnabled(btnCopy, n > 0);
            setBarEnabled(btnCut, mutable == n && n > 0);
            setBarEnabled(btnDelete, mutable > 0);
            setBarEnabled(btnRename, n == 1 && canMutate(adapter.firstSelected()));
        }
        if (btnPaste != null) {
            setBarEnabled(btnPaste, canPasteHere());
        }
    }

    private boolean canPasteHere() {
        if (clipboard.isEmpty() || currentDir == null || rootDir == null) {
            return false;
        }
        File destDir = ensureCurrentDirOnDisk();
        return destDir != null;
    }

    /** Корень и рабочие папки первого уровня можно использовать как место вставки, но не затирать сами по себе. */
    private File ensureCurrentDirOnDisk() {
        if (currentDir == null) {
            return null;
        }
        if (!currentDir.isDirectory() && !currentDir.mkdirs()) {
            return currentDir.isDirectory() ? currentDir : null;
        }
        return BiosPaths.childInsideRoot(rootDir, currentDir);
    }

    private void copySelected(boolean cut) {
        List<ExplorerEntry> selected = adapter.getSelected();
        if (selected.isEmpty()) {
            toast("Нечего копировать");
            return;
        }
        ArrayList<ExplorerEntry> keep = new ArrayList<ExplorerEntry>();
        int skipped = 0;
        for (int i = 0; i < selected.size(); i++) {
            ExplorerEntry e = selected.get(i);
            if (cut && !canMutate(e)) {
                skipped++;
                continue;
            }
            keep.add(e);
        }
        if (keep.isEmpty()) {
            toast(cut
                    ? "Нельзя вырезать корень, рабочие папки или ресурсы из APK"
                    : "Нечего копировать");
            return;
        }
        clipboard.clear();
        clipboard.addAll(keep);
        clipboardCut = cut;
        adapter.setSelectionMode(false);
        updateActionBars();
        String msg = (cut ? "Вырезано: " : "Скопировано: ") + keep.size()
                + ". Открой папку назначения и нажми «Вставить».";
        if (skipped > 0) {
            msg += " Пропущено: " + skipped;
        }
        toast(msg);
    }

    private void clearClipboard() {
        clipboard.clear();
        clipboardCut = false;
        updateActionBars();
        toast("Буфер обмена очищен");
    }

    private void pasteClipboard() {
        if (clipboard.isEmpty()) {
            toast("Буфер обмена пуст");
            return;
        }
        final File destDir = ensureCurrentDirOnDisk();
        if (destDir == null) {
            toast("Сюда вставить нельзя (нет папки на диске)");
            return;
        }
        int ok = 0;
        int fail = 0;
        int renamed = 0;
        ArrayList<ExplorerEntry> done = new ArrayList<ExplorerEntry>();
        for (int i = 0; i < clipboard.size(); i++) {
            ExplorerEntry e = clipboard.get(i);
            if (e.diskFile != null && BiosIo.isSelfOrDescendant(e.diskFile, destDir)) {
                fail++;
                continue;
            }
            File dest = BiosPaths.childInsideRoot(rootDir, new File(destDir, e.name));
            if (dest == null || BiosPaths.isProtectedPath(rootDir, dest)) {
                fail++;
                continue;
            }
            if (dest.exists()) {
                File unique = BiosIo.uniqueName(dest);
                unique = BiosPaths.childInsideRoot(rootDir, unique);
                if (unique == null || unique.equals(dest)) {
                    fail++;
                    continue;
                }
                dest = unique;
                renamed++;
            }
            if (copyOne(e, dest)) {
                ok++;
                done.add(e);
                if (clipboardCut && canMutate(e)) {
                    if (!BiosIo.deleteRecursive(e.diskFile)) {
                        fail++;
                    }
                }
            } else {
                fail++;
            }
        }
        if (clipboardCut) {
            clipboard.removeAll(done);
            if (clipboard.isEmpty()) {
                clipboardCut = false;
            }
        }
        refreshList();
        updateActionBars();
        String msg = "Вставлено: " + ok;
        if (renamed > 0) {
            msg += ", с новым именем: " + renamed;
        }
        if (fail > 0) {
            msg += ", ошибок: " + fail;
        }
        toast(msg);
    }

    private boolean copyOne(ExplorerEntry src, File dest) {
        if (src == null || dest == null) {
            return false;
        }
        if (src.apkOnly) {
            return copyFromAsset(src, dest);
        }
        if (src.diskFile == null || !src.diskFile.exists()) {
            return false;
        }
        return BiosIo.copyRecursive(src.diskFile, dest);
    }

    private boolean copyFromAsset(ExplorerEntry src, File dest) {
        if (src.directory) {
            if (!dest.exists() && !dest.mkdirs()) {
                return false;
            }
            if (!dest.isDirectory()) {
                return false;
            }
            File virtual = src.diskFile != null ? src.diskFile : new File(currentDir, src.name);
            List<ExplorerEntry> kids = BiosAssetOverlay.listMerged(this, rootDir, virtual);
            boolean ok = true;
            for (int i = 0; i < kids.size(); i++) {
                ExplorerEntry child = kids.get(i);
                File childDest = BiosPaths.childInsideRoot(rootDir, new File(dest, child.name));
                if (childDest == null || BiosPaths.isProtectedPath(rootDir, childDest)) {
                    ok = false;
                    continue;
                }
                if (!copyOne(child, childDest)) {
                    ok = false;
                }
            }
            return ok;
        }
        if (src.assetPath == null) {
            return false;
        }
        java.io.InputStream in = null;
        java.io.OutputStream out = null;
        try {
            File parent = dest.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                return false;
            }
            in = BiosAssetOverlay.openAsset(this, src.assetPath);
            out = new java.io.FileOutputStream(dest);
            BiosIo.copyStream(in, out);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            BiosIo.closeQuietly(in);
            BiosIo.closeQuietly(out);
        }
    }

    private void maybeSignIfImportedToSaves(int count) {
        // Подпись persistent после импорта сейвов — в следующем срезе.
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        if (statusView != null) {
            statusView.setText(msg);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        BiosSectionWindow.install(this,
                findViewById(R.id.bios_toolbar),
                findViewById(R.id.bios_footer));
    }
}
