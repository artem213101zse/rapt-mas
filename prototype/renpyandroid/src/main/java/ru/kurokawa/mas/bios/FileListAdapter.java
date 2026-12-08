package ru.kurokawa.mas.bios;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import org.renpy.android.R;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Строка или ячейка сетки проводника.
 * Место под галочку всегда зарезервировано (INVISIBLE вне режима), чтобы список не дёргался.
 * Нажатия обрабатывает список, не сам CheckBox.
 * Миниатюры картинок подгружаются в фоне через {@link BiosThumbCache}.
 */
public class FileListAdapter extends BaseAdapter {

    public interface SelectionListener {
        void onSelectionChanged();
    }

    private static final int TYPE_LIST = 0;
    private static final int TYPE_GRID = 1;

    private final Context context;
    private final List<ExplorerEntry> items = new ArrayList<ExplorerEntry>();
    private final Set<String> selectedKeys = new HashSet<String>();
    private SelectionListener listener;
    private boolean selectionMode;
    private boolean gridMode;

    public FileListAdapter(Context context) {
        this.context = context;
    }

    public void setSelectionListener(SelectionListener listener) {
        this.listener = listener;
    }

    public void setSelectionMode(boolean selectionMode) {
        if (this.selectionMode == selectionMode) {
            return;
        }
        this.selectionMode = selectionMode;
        if (!selectionMode) {
            selectedKeys.clear();
        }
        notifyDataSetChanged();
        fire();
    }

    /**
     * Вход в выделение одним шагом: режим + первая галочка.
     * Нельзя сначала setSelectionMode(true) при пустом выборе — Activity
     * сразу выключит режим в onSelectionChanged.
     */
    public void beginSelection(ExplorerEntry entry) {
        selectionMode = true;
        selectedKeys.clear();
        if (entry != null) {
            selectedKeys.add(keyOf(entry));
        }
        notifyDataSetChanged();
        fire();
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public void setGridMode(boolean gridMode) {
        if (this.gridMode == gridMode) {
            return;
        }
        this.gridMode = gridMode;
        notifyDataSetChanged();
    }

    public boolean isGridMode() {
        return gridMode;
    }

    public void setItems(List<ExplorerEntry> entries) {
        items.clear();
        if (entries != null) {
            items.addAll(entries);
        }
        selectedKeys.retainAll(currentKeys());
        notifyDataSetChanged();
        fire();
    }

    public List<ExplorerEntry> getItems() {
        return items;
    }

    public ExplorerEntry getItem(int position) {
        if (position < 0 || position >= items.size()) {
            return null;
        }
        return items.get(position);
    }

    public void toggle(ExplorerEntry entry) {
        if (entry == null) {
            return;
        }
        String key = keyOf(entry);
        if (selectedKeys.contains(key)) {
            selectedKeys.remove(key);
        } else {
            selectedKeys.add(key);
        }
        notifyDataSetChanged();
        fire();
    }

    public void setChecked(ExplorerEntry entry, boolean checked) {
        if (entry == null) {
            return;
        }
        String key = keyOf(entry);
        if (checked) {
            selectedKeys.add(key);
        } else {
            selectedKeys.remove(key);
        }
        notifyDataSetChanged();
        fire();
    }

    public boolean isChecked(ExplorerEntry entry) {
        return entry != null && selectedKeys.contains(keyOf(entry));
    }

    public void clearSelection() {
        if (selectedKeys.isEmpty()) {
            return;
        }
        selectedKeys.clear();
        notifyDataSetChanged();
        fire();
    }

    public int getSelectedCount() {
        return selectedKeys.size();
    }

    public List<ExplorerEntry> getSelected() {
        ArrayList<ExplorerEntry> out = new ArrayList<ExplorerEntry>();
        for (int i = 0; i < items.size(); i++) {
            ExplorerEntry e = items.get(i);
            if (selectedKeys.contains(keyOf(e))) {
                out.add(e);
            }
        }
        return out;
    }

    public ExplorerEntry firstSelected() {
        List<ExplorerEntry> all = getSelected();
        return all.isEmpty() ? null : all.get(0);
    }

    public static String keyOf(ExplorerEntry e) {
        if (e == null) {
            return "";
        }
        if (e.diskFile != null) {
            return e.diskFile.getAbsolutePath();
        }
        return "asset:" + e.assetPath;
    }

    private Set<String> currentKeys() {
        HashSet<String> s = new HashSet<String>();
        for (int i = 0; i < items.size(); i++) {
            s.add(keyOf(items.get(i)));
        }
        return s;
    }

    private void fire() {
        if (listener != null) {
            listener.onSelectionChanged();
        }
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public int getViewTypeCount() {
        return 2;
    }

    @Override
    public int getItemViewType(int position) {
        return gridMode ? TYPE_GRID : TYPE_LIST;
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        int type = getItemViewType(position);
        View view = convertView;
        if (view == null) {
            int layout = type == TYPE_GRID ? R.layout.item_file_grid : R.layout.item_file_row;
            view = LayoutInflater.from(context).inflate(layout, parent, false);
        }
        final ExplorerEntry entry = getItem(position);
        ImageView icon = (ImageView) view.findViewById(R.id.file_icon);
        TextView name = (TextView) view.findViewById(R.id.file_name);
        TextView meta = (TextView) view.findViewById(R.id.file_meta);
        CheckBox check = (CheckBox) view.findViewById(R.id.file_check);
        if (entry == null) {
            name.setText("");
            meta.setText("");
            if (icon != null) {
                icon.setTag(R.id.mas_bios_tag_thumb, null);
                icon.setImageResource(R.drawable.ic_bios_file);
            }
            return view;
        }
        name.setText(entry.name);
        if (entry.directory) {
            icon.setTag(R.id.mas_bios_tag_thumb, null);
            icon.setImageResource(R.drawable.ic_bios_folder);
            if (entry.apkOnly) {
                meta.setText(context.getString(R.string.mas_bios_folder) + " · "
                        + context.getString(R.string.mas_bios_from_apk));
            } else if (gridMode) {
                meta.setText(context.getString(R.string.mas_bios_folder));
            } else {
                File[] kids = entry.diskFile != null ? entry.diskFile.listFiles() : null;
                int n = kids == null ? 0 : kids.length;
                meta.setText(context.getString(R.string.mas_bios_folder) + " · " + n
                        + " · " + BiosIo.formatDate(entry.lastModified));
            }
        } else {
            bindFileIcon(icon, entry);
            String bits = entry.size > 0 ? BiosIo.formatSize(entry.size) : "";
            if (entry.apkOnly) {
                bits = (bits.length() == 0 ? "" : bits + " · ") + context.getString(R.string.mas_bios_from_apk);
            } else if (!gridMode && entry.lastModified > 0) {
                bits = (bits.length() == 0 ? "" : bits + " · ") + BiosIo.formatDate(entry.lastModified);
            }
            meta.setText(bits);
        }
        if (check != null) {
            check.setOnCheckedChangeListener(null);
            check.setClickable(false);
            check.setFocusable(false);
            check.setChecked(selectionMode && isChecked(entry));
            // INVISIBLE оставляет ширину — без сдвига строк при входе в режим.
            check.setVisibility(selectionMode ? View.VISIBLE : View.INVISIBLE);
        }
        if (selectionMode && isChecked(entry)) {
            view.setBackgroundColor(context.getResources().getColor(R.color.mas_bios_row_selected));
        } else {
            view.setBackgroundColor(Color.TRANSPARENT);
        }
        return view;
    }

    private void bindFileIcon(ImageView icon, ExplorerEntry entry) {
        String name = entry.name;
        int typeIcon = typeIconOf(name);
        if (BiosIo.isImageName(name)) {
            int edge = gridMode ? 192 : 128;
            File disk = entry.fileForPreview();
            BiosThumbCache.get().bindImageFile(icon, context, disk, entry.assetPath,
                    entry.size, edge, typeIcon);
            return;
        }
        icon.setTag(R.id.mas_bios_tag_thumb, null);
        icon.setImageResource(typeIcon);
    }

    private static int typeIconOf(String name) {
        if (BiosIo.isImageName(name)) {
            return R.drawable.ic_bios_image;
        }
        if (BiosIo.isVideoName(name)) {
            return R.drawable.ic_bios_video;
        }
        if (BiosIo.isAudioName(name)) {
            return R.drawable.ic_bios_audio;
        }
        if (BiosIo.isZipName(name)) {
            return R.drawable.ic_bios_zip;
        }
        if (BiosIo.isSaveName(name)) {
            return R.drawable.ic_bios_save;
        }
        if (BiosIo.isGiftName(name)) {
            return R.drawable.ic_bios_nav_gifts;
        }
        if (BiosIo.isTextName(name)) {
            return R.drawable.ic_bios_text;
        }
        return R.drawable.ic_bios_file;
    }
}
