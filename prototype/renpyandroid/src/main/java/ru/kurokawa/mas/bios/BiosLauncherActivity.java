package ru.kurokawa.mas.bios;

import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import org.renpy.android.PythonSDLActivity;
import org.renpy.android.R;

/**
 * Минимальная оболочка BIOS: статус базы DDLC, установка, проводник, вход в комнату.
 */
public class BiosLauncherActivity extends AppCompatActivity {

    private TextView statusView;
    private MaterialButton btnRoom;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bios_launcher);
        BiosPaths.ensureLayout(this);
        statusView = (TextView) findViewById(R.id.bios_base_status);
        MaterialButton btnInstall = (MaterialButton) findViewById(R.id.btn_bios_install_ddlc);
        MaterialButton btnExplorer = (MaterialButton) findViewById(R.id.btn_bios_explorer);
        btnRoom = (MaterialButton) findViewById(R.id.btn_bios_enter_room);
        if (btnInstall != null) {
            btnInstall.setAllCaps(false);
            btnInstall.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new Intent(BiosLauncherActivity.this, BiosDdlcActivity.class));
                }
            });
        }
        if (btnExplorer != null) {
            btnExplorer.setAllCaps(false);
            btnExplorer.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    BiosBridge.openExplorer(BiosLauncherActivity.this);
                }
            });
        }
        if (btnRoom != null) {
            btnRoom.setAllCaps(false);
            btnRoom.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    tryEnterRoom();
                }
            });
        }
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void refreshStatus() {
        boolean ready = BiosDdlcInstaller.isBaseReady(this);
        if (statusView != null) {
            String detail = BiosDdlcInstaller.statusText(this);
            String head = getString(ready
                    ? R.string.mas_bios_status_ready
                    : R.string.mas_bios_status_need);
            statusView.setText(head + "\n" + detail);
        }
        if (btnRoom != null) {
            // Кнопка активна всегда: без базы покажем диалог, а не «молчаливый» disable.
            btnRoom.setAlpha(ready ? 1f : 0.55f);
        }
    }

    private void tryEnterRoom() {
        if (!BiosDdlcInstaller.isBaseReady(this)) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.mas_bios_need_ddlc_title)
                    .setMessage(R.string.mas_bios_need_ddlc_message)
                    .setPositiveButton(R.string.mas_bios_install_ddlc, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            startActivity(new Intent(BiosLauncherActivity.this, BiosDdlcActivity.class));
                        }
                    })
                    .setNegativeButton(R.string.mas_bios_ok, null)
                    .show();
            return;
        }
        startGame();
    }

    private void startGame() {
        // Loose-скрипты MAS должны перекрыть ваниль из scripts.rpa.
        BiosDdlcInstaller.syncMasScriptsFromApk(this);
        Intent intent = new Intent(this, PythonSDLActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
    }
}