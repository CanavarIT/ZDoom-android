package com.canavar.zdoom;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.canavar.zdoom.databinding.ActivityMainBinding;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Tiny launcher: pick an IWAD, tick optional mods, press Play. */
public class MainActivity extends AppCompatActivity {
    private static final Set<String> IWADS = new HashSet<>(Arrays.asList(
            "doom.wad", "doom1.wad", "doom2.wad", "doom2f.wad", "plutonia.wad", "tnt.wad",
            "heretic.wad", "hexen.wad", "hexdd.wad", "strife1.wad", "chex.wad", "chex3.wad",
            "hacx.wad", "freedoom1.wad", "freedoom2.wad", "freedm.wad", "blasphem.wad",
            "rotwb.wad", "square1.pk3"));

    private ActivityMainBinding binding;
    private File dir;
    private final List<File> iwads = new ArrayList<>();
    private final List<File> mods = new ArrayList<>();

    private final ActivityResultLauncher<String[]> picker =
            registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(), this::importFiles);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        File ext = getExternalFilesDir(null);
        dir = ext != null ? ext : getFilesDir();
        binding.txtInfo.setText(getString(R.string.hint, dir.getAbsolutePath()));

        binding.lstMods.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        binding.lstMods.setOnItemLongClickListener((p, v, pos, id) -> { confirmDelete(mods.get(pos)); return true; });
        binding.btnAdd.setOnClickListener(v -> picker.launch(new String[]{"*/*"}));
        binding.btnPlay.setOnClickListener(v -> play());
        binding.btnControls.setOnClickListener(v -> startActivity(new Intent(this, TouchEditorActivity.class)));
        binding.edArgs.setText(getPreferences(MODE_PRIVATE).getString("args", ""));
        refresh();
        ensureDemoDir();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // keep what was typed even if the user leaves without pressing Play
        getPreferences(MODE_PRIVATE).edit()
                .putString("args", binding.edArgs.getText().toString().trim()).apply();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ensureDemoDir();   // e.g. right after the user granted "All files access"
    }

    private static boolean isGameFile(String n) {
        n = n.toLowerCase(Locale.ROOT);
        return n.endsWith(".wad") || n.endsWith(".pk3") || n.endsWith(".pk7")
                || n.endsWith(".ipk3") || n.endsWith(".ipk7") || n.endsWith(".pke")
                || n.endsWith(".deh") || n.endsWith(".bex");
    }

    private static boolean isIwad(String n) {
        n = n.toLowerCase(Locale.ROOT);
        return IWADS.contains(n) || n.endsWith(".ipk3") || n.endsWith(".ipk7");
    }

    private void refresh() {
        iwads.clear();
        mods.clear();
        File[] files = dir.listFiles();
        if (files != null) {
            Arrays.sort(files);
            for (File f : files) {
                if (!f.isFile() || !isGameFile(f.getName())) continue;
                (isIwad(f.getName()) ? iwads : mods).add(f);
            }
        }
        List<String> iw = new ArrayList<>(), md = new ArrayList<>();
        for (File f : iwads) iw.add(f.getName());
        for (File f : mods) md.add(f.getName());

        ArrayAdapter<String> iwAdapter = new ArrayAdapter<>(this, R.layout.item_iwad, iw);
        iwAdapter.setDropDownViewResource(R.layout.item_iwad);
        binding.spIwad.setAdapter(iwAdapter);
        binding.lstMods.setAdapter(new ArrayAdapter<>(this, R.layout.item_mod, md));

        String last = getPreferences(MODE_PRIVATE).getString("iwad", "");
        int idx = iw.indexOf(last);
        if (idx >= 0) binding.spIwad.setSelection(idx);
        Set<String> sel = getPreferences(MODE_PRIVATE).getStringSet("mods", new HashSet<>());
        for (int i = 0; i < md.size(); i++) binding.lstMods.setItemChecked(i, sel.contains(md.get(i)));

        binding.txtEmpty.setVisibility(iw.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void importFiles(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return;
        new Thread(() -> {
            int ok = 0;
            for (Uri u : uris) {
                String name = displayName(u);
                if (name == null) continue;
                name = name.replaceAll("[\\\\/:*?\"<>|]", "_");
                try (InputStream in = getContentResolver().openInputStream(u);
                     OutputStream out = new FileOutputStream(new File(dir, name))) {
                    byte[] buf = new byte[1 << 16];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    ok++;
                } catch (Exception e) {
                    // skip file
                }
            }
            final int copied = ok;
            runOnUiThread(() -> {
                Toast.makeText(this, getString(R.string.copied, copied), Toast.LENGTH_SHORT).show();
                refresh();
            });
        }).start();
    }

    private String displayName(Uri u) {
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        }
        return u.getLastPathSegment();
    }

    private void confirmDelete(File f) {
        new AlertDialog.Builder(this)
                .setMessage(getString(R.string.delete_q, f.getName()))
                .setPositiveButton(android.R.string.ok, (d, w) -> { f.delete(); refresh(); })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void play() {
        int pos = binding.spIwad.getSelectedItemPosition();
        if (pos < 0 || pos >= iwads.size()) {
            Toast.makeText(this, R.string.no_iwad, Toast.LENGTH_LONG).show();
            return;
        }
        File iwad = iwads.get(pos);
        List<String> args = new ArrayList<>();
        args.add("-iwad");
        args.add(iwad.getAbsolutePath());

        Set<String> chosen = new HashSet<>();
        List<String> files = new ArrayList<>(), dehs = new ArrayList<>();
        for (int i = 0; i < mods.size(); i++) {
            if (!binding.lstMods.isItemChecked(i)) continue;
            File f = mods.get(i);
            chosen.add(f.getName());
            String n = f.getName().toLowerCase(Locale.ROOT);
            (n.endsWith(".deh") || n.endsWith(".bex") ? dehs : files).add(f.getAbsolutePath());
        }
        if (!files.isEmpty()) { args.add("-file"); args.addAll(files); }
        if (!dehs.isEmpty()) { args.add("-deh"); args.addAll(dehs); }

        String extra = binding.edArgs.getText().toString().trim();
        if (!extra.isEmpty()) args.addAll(Arrays.asList(extra.split("\\s+")));

        getPreferences(MODE_PRIVATE).edit()
                .putString("iwad", iwad.getName()).putStringSet("mods", chosen)
                .putString("args", extra).apply();

        String[] argv = args.toArray(new String[0]);
        if (usesDemos(args) && !hasDemoStorage()) {
            askDemoStorage(argv);
            return;
        }
        launch(argv);
    }

    private void launch(String[] argv) {
        ensureDemoDir();
        Intent i = new Intent(this, GameActivity.class);
        i.putExtra("args", argv);
        startActivity(i);
    }

    // ---- shared demo folder: /sdcard/ZDEMO -------------------------------------------------

    private static boolean usesDemos(List<String> args) {
        for (String a : args) {
            String l = a.toLowerCase(Locale.ROOT);
            if (l.equals("-record") || l.equals("-playdemo") || l.equals("-timedemo")) return true;
        }
        return false;
    }

    /** True when the app may write to shared storage (needed for /sdcard/ZDEMO). */
    private boolean hasDemoStorage() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        if (Build.VERSION.SDK_INT >= 29) return false;   // scoped storage, no way to get plain access
        return ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Creates /sdcard/ZDEMO when we are allowed to. The game also creates it when recording. */
    private void ensureDemoDir() {
        if (!hasDemoStorage()) return;
        File d = new File(Environment.getExternalStorageDirectory(), "ZDEMO");
        if (!d.exists()) d.mkdirs();
    }

    private void askDemoStorage(String[] argv) {
        if (Build.VERSION.SDK_INT >= 29 && Build.VERSION.SDK_INT < 30) {
            launch(argv);   // Android 10: nothing to ask, the game falls back to its own folder
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.demo_storage_title)
                .setMessage(R.string.demo_storage_msg)
                .setPositiveButton(R.string.allow, (d, w) -> {
                    if (Build.VERSION.SDK_INT >= 30) {
                        Intent s = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:" + getPackageName()));
                        try { startActivity(s); }
                        catch (Exception e) { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
                    } else {
                        ActivityCompat.requestPermissions(this,
                                new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
                    }
                })
                .setNegativeButton(R.string.skip, (d, w) -> launch(argv))
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        binding = null;
    }
}
