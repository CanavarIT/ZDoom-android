package com.canavar.zdoom;

import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;

/** Full-screen editor for the on-screen game controls: drag, resize, hide, reset. */
public class TouchEditorActivity extends AppCompatActivity implements ControlsEditorView.Listener {
    private static final int SCALE_MIN_PERCENT = 40;   // SeekBar 0 == 40 %

    private ControlsEditorView editor;
    private View bar;
    private TextView txtSel;
    private SeekBar seek;
    private Button btnVisible, btnExtra;
    private String[] names;
    private boolean updating;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (Build.VERSION.SDK_INT >= 28) {   // draw under the camera cut-out like the game does
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_touch_editor);
        names = getResources().getStringArray(R.array.ed_names);

        File ext = getExternalFilesDir(null);
        File dir = ext != null ? ext : getFilesDir();

        editor = findViewById(R.id.editorView);
        bar = findViewById(R.id.bar);
        txtSel = findViewById(R.id.txtSel);
        seek = findViewById(R.id.seek);
        btnVisible = findViewById(R.id.btnVisible);
        btnExtra = findViewById(R.id.btnExtra);
        editor.setFile(new File(dir, "touch_layout.txt"));
        editor.setListener(this);

        seek.setMax(Math.round(ControlsEditorView.MAX_SCALE * 100) - SCALE_MIN_PERCENT);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int i = editor.getSelected();
                if (!fromUser || updating || i < 0) return;
                editor.setScale(i, (p + SCALE_MIN_PERCENT) / 100f);
                refreshBar();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        btnVisible.setOnClickListener(v -> {
            int i = editor.getSelected();
            if (i < 0) return;
            editor.setElementVisible(i, !editor.isVisibleElement(i));
            refreshBar();
        });
        btnExtra.setOnClickListener(v -> {
            editor.setExtras(!editor.isExtras());
            refreshBar();
        });
        findViewById(R.id.btnReset).setOnClickListener(v -> {
            editor.reset();
            refreshBar();
            Toast.makeText(this, R.string.ed_reset_done, Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.btnDone).setOnClickListener(v -> finish());
        refreshBar();
    }

    @Override
    protected void onPause() {
        super.onPause();
        editor.saveIfDirty();   // covers Done, Back and leaving the app
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && Build.VERSION.SDK_INT >= 19) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    // ---- ControlsEditorView.Listener
    @Override public void onSelected(int index) { refreshBar(); }

    @Override public void onDragging(boolean dragging) {
        bar.animate().alpha(dragging ? 0.25f : 1f).setDuration(120).start();   // do not hide what you move
    }

    private void refreshBar() {
        int i = editor.getSelected();
        updating = true;
        btnExtra.setText(editor.isExtras() ? R.string.ed_extra_on : R.string.ed_extra_off);
        if (i < 0) {
            txtSel.setText(R.string.ed_pick);
            seek.setEnabled(false);
            btnVisible.setEnabled(false);
            btnVisible.setText(R.string.ed_hide);
        } else {
            int pct = Math.round(editor.getScale(i) * 100);
            txtSel.setText(names[i] + " · " + pct + "%");
            seek.setEnabled(true);
            seek.setProgress(pct - SCALE_MIN_PERCENT);
            boolean fixed = i == ControlsEditorView.MENU || i == ControlsEditorView.STICK;   // must stay usable
            btnVisible.setEnabled(!fixed);
            btnVisible.setText(fixed ? R.string.ed_required
                    : editor.isVisibleElement(i) ? R.string.ed_hide : R.string.ed_show);
        }
        updating = false;
    }
}
