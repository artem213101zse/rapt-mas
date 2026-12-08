package ru.kurokawa.mas.bios;

import android.app.Activity;
import android.view.View;

/**
 * В мини-BIOS плавающие окна не используем: разделы на весь экран.
 * Метод оставлен, чтобы проводник/превью вызывали один и тот же install().
 */
public final class BiosSectionWindow {

    private BiosSectionWindow() {
    }

    public static void install(final Activity activity, final View toolbar, final View bottom) {
        // no-op в минимальном срезе
    }
}
