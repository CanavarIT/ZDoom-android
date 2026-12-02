package com.canavar.zdoom;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Keep;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.libsdl.app.SDLActivity;

/** Runs the engine (libmain.so) through SDL. Command line comes from the launcher. */
public class GameActivity extends SDLActivity {
    private LinearLayout netPanel;
    private TextView netStatus, netHint;

    @Override
    protected String[] getArguments() {
        String[] args = getIntent().getStringArrayExtra("args");
        return args != null ? args : new String[0];
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Let the game surface extend under the camera cut-out (notch) in landscape,
        // otherwise Android shrinks the window (e.g. 2176 px instead of 2400 px wide).
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyImmersive();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersive();
    }

    /** Hide status/navigation bars; they come back only on an edge swipe and hide again. */
    private void applyImmersive() {
        if (Build.VERSION.SDK_INT >= 19) {
            int flags = View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    // ---- multiplayer waiting screen (called from native code, see st_start.cpp) ----------------

    /** Shows / updates the "waiting for players" panel over the black start-up screen. */
    @Keep
    public void showNetStatus(final String status, final String hint) {
        runOnUiThread(() -> {
            if (netPanel == null) {
                float d = getResources().getDisplayMetrics().density;
                netPanel = new LinearLayout(this);
                netPanel.setOrientation(LinearLayout.VERTICAL);
                netPanel.setGravity(Gravity.CENTER_HORIZONTAL);
                int p = (int) (24 * d);
                netPanel.setPadding(p, p, p, p);
                netPanel.setMinimumWidth((int) (300 * d));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xF0141418);
                bg.setCornerRadius(24 * d);
                netPanel.setBackground(bg);

                TextView title = new TextView(this);
                title.setText(R.string.mp_title);
                title.setTextColor(0xFFFFFFFF);
                title.setTextSize(18);
                title.setTypeface(Typeface.DEFAULT_BOLD);
                netPanel.addView(title);

                netStatus = new TextView(this);
                netStatus.setTextColor(0xFFE6E6E6);
                netStatus.setTextSize(16);
                netStatus.setPadding(0, (int) (12 * d), 0, 0);
                netPanel.addView(netStatus);

                netHint = new TextView(this);
                netHint.setTextColor(0xFFFF8A8A);
                netHint.setTextSize(14);
                netHint.setTypeface(Typeface.MONOSPACE);
                netHint.setPadding(0, (int) (8 * d), 0, 0);
                netPanel.addView(netHint);

                Button cancel = new Button(this);
                cancel.setText(android.R.string.cancel);
                cancel.setOnClickListener(v -> {
                    finish();   // back to the launcher; the game runs in its own process (":game")...
                    // ...which is not needed any more: end it cleanly instead of letting the engine's
                    // exit handlers run against already destroyed SDL state (that used to crash)
                    new Handler(Looper.getMainLooper()).postDelayed(
                            () -> android.os.Process.killProcess(android.os.Process.myPid()), 400);
                });
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                bp.topMargin = (int) (16 * d);
                netPanel.addView(cancel, bp);

                addContentView(netPanel, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER));
            }
            netStatus.setText(status);
            String text = "";
            if (hint != null && !hint.isEmpty()) {   // we are the host: show how the others can join
                String ips = localAddresses();
                text = getString(R.string.mp_join) + "\n" + (ips.isEmpty() ? "UDP 5029" : ips);
            }
            Log.d("ZDoomNet", "status=" + status + " | nativeHint=" + hint + " | shown=" + text.replace('\n', ' '));
            netHint.setText(text);
            netHint.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
            netPanel.setVisibility(View.VISIBLE);
        });
    }

    @Keep
    public void hideNetStatus() {
        runOnUiThread(() -> {
            if (netPanel != null) netPanel.setVisibility(View.GONE);
        });
    }

    /** "-join <ip>   (<interface>)" lines for every usable IPv4 address, Wi-Fi / hotspot first, VPN last. */
    private static String localAddresses() {
        List<String[]> found = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        found.add(new String[]{ni.getName(), a.getHostAddress()});
                    }
                }
            }
        } catch (Exception ignored) { }
        Collections.sort(found, (x, y) -> rank(x[0]) - rank(y[0]));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < found.size() && i < 3; i++) {
            if (i > 0) sb.append('\n');
            sb.append("-join ").append(found.get(i)[1]).append("   (").append(found.get(i)[0]).append(')');
        }
        return sb.toString();
    }

    private static int rank(String ifName) {
        String n = ifName.toLowerCase();
        if (n.startsWith("wlan") || n.startsWith("swlan") || n.startsWith("ap") || n.startsWith("eth")) return 0;
        if (n.startsWith("tun") || n.startsWith("ppp") || n.startsWith("rmnet") || n.startsWith("ccmni")) return 2;
        return 1;
    }
}
