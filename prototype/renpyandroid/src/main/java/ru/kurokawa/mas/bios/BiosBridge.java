package ru.kurokawa.mas.bios;

import android.app.Activity;
import android.content.Intent;

/** Открытие проводника из лаунчера / других экранов BIOS. */
public final class BiosBridge {

    private static volatile boolean rescanRequested = false;

    private BiosBridge() {
    }

    public static void requestRescan() {
        rescanRequested = true;
    }

    public static boolean consumeRescanRequest() {
        boolean value = rescanRequested;
        rescanRequested = false;
        return value;
    }

    public static void openExplorer(Activity activity) {
        openExplorer(activity, null);
    }

    public static void openExplorer(Activity activity, String subdir) {
        if (activity == null) {
            return;
        }
        BiosPaths.ensureLayout(activity);
        Intent intent = new Intent(activity, FileExplorerActivity.class);
        if (subdir != null && subdir.length() > 0) {
            intent.putExtra(FileExplorerActivity.EXTRA_START_SUBDIR, subdir);
        }
        activity.startActivity(intent);
    }
}
