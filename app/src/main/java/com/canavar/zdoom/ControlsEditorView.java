package com.canavar.zdoom;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.Locale;

/**
 * Preview of the on-screen game controls where every element can be dragged, resized or hidden.
 * Layout is stored in <files>/touch_layout.txt, one line per element:
 *     NAME cx cy scale visible        (cx, cy as a 0..1 fraction of the screen)
 * The native touch code (i_touch.cpp) reads the same file, so keep the format and the default
 * positions below in sync with Layout() there.
 */
public class ControlsEditorView extends View {

    public interface Listener {
        void onSelected(int index);
        void onDragging(boolean dragging);
    }

    public static final String[] NAMES = {"FIRE", "USE", "PREV", "NEXT", "MENU", "MAP", "CON",
            "INVL", "INVR", "ITEM", "FLYU", "FLYD", "JUMP", "CROUCH", "STICK"};
    public static final int FIRE = 0, USE = 1, PREV = 2, NEXT = 3, MENU = 4, MAP = 5, CON = 6,
            INVL = 7, INVR = 8, ITEM = 9, FLYU = 10, FLYD = 11,   // Heretic / Hexen only in the game
            JUMP = 12, CROUCH = 13,                               // "extra buttons" (jump: always on in Hexen)
            STICK = 14, COUNT = 15;
    public static final float MIN_SCALE = 0.4f, MAX_SCALE = 2.2f;

    private final float[] nx = new float[COUNT];
    private final float[] ny = new float[COUNT];
    private final float[] sc = new float[COUNT];
    private final boolean[] vis = new boolean[COUNT];

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float dp;

    private File file;
    private Listener listener;
    private int selected = -1;
    private boolean dirty, ready, dragging;
    private boolean extras;   // "extra buttons" switched on: jump and crouch are active in every game
    private float grabDx, grabDy;

    public ControlsEditorView(Context c, android.util.AttributeSet a) {
        super(c, a);
        dp = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
    }

    // ---------------------------------------------------------------- public API
    public void setListener(Listener l) { listener = l; }
    public void setFile(File f) { file = f; }
    public int getSelected() { return selected; }
    public float getScale(int i) { return sc[i]; }
    public boolean isVisibleElement(int i) { return vis[i]; }
    public boolean isDirty() { return dirty; }
    public boolean isExtras() { return extras; }

    public void setExtras(boolean on) {
        extras = on;
        dirty = true;
        invalidate();
    }

    public void setScale(int i, float s) {
        sc[i] = Math.max(MIN_SCALE, Math.min(MAX_SCALE, s));
        dirty = true;
        invalidate();
    }

    public void setElementVisible(int i, boolean v) {
        vis[i] = v;
        dirty = true;
        invalidate();
    }

    /** Back to the built-in layout; also forgets the saved file. */
    public void reset() {
        setDefaults();
        extras = false;
        if (file != null) file.delete();
        dirty = false;
        select(-1);
        invalidate();
    }

    public void saveIfDirty() {
        if (!dirty || !ready || file == null) return;
        try (FileWriter w = new FileWriter(file, false)) {
            w.write("EXTRA " + (extras ? 1 : 0) + "\n");
            for (int i = 0; i < COUNT; i++) {
                w.write(String.format(Locale.US, "%s %.4f %.4f %.2f %d\n",
                        NAMES[i], nx[i], ny[i], sc[i], vis[i] ? 1 : 0));
            }
            dirty = false;
        } catch (Exception ignored) { }
    }

    // ---------------------------------------------------------------- defaults (mirror Layout() in i_touch.cpp)
    private float baseR(int i, float h) {
        float u = h / 10f;
        switch (i) {
            case FIRE: return 0.80f * u;
            case USE: return 0.55f * u;
            case STICK: return 0.85f * u;
            default: return 0.32f * u;
        }
    }

    private boolean isRect(int i) { return i >= PREV && i <= CROUCH; }

    private float[] baseCenter(int i, float w, float h) {
        float u = h / 10f, ty = 0.62f * u;
        switch (i) {
            case FIRE: return new float[]{w - 1.15f * u, h - 1.10f * u};
            case USE: return new float[]{w - 2.75f * u, h - 0.95f * u};
            case PREV: return new float[]{w - 2.85f * u, ty};
            case NEXT: return new float[]{w - 1.80f * u, ty};
            case MENU: return new float[]{0.75f * u, ty};
            case MAP: return new float[]{w - 0.75f * u, ty};
            case CON: return new float[]{1.80f * u, ty};
            case INVL: return new float[]{w / 2f - 2.75f * u, ty};
            case INVR: return new float[]{w / 2f - 0.55f * u, ty};
            case ITEM: return new float[]{w / 2f - 1.65f * u, ty};
            case FLYU: return new float[]{w / 2f + 0.85f * u, ty};
            case FLYD: return new float[]{w / 2f + 1.95f * u, ty};
            case JUMP: return new float[]{w - 1.15f * u, h - 2.55f * u};
            case CROUCH: return new float[]{w - 2.60f * u, h - 2.55f * u};
            default: return new float[]{1.9f * u, h - 1.5f * u};   // STICK (idle position)
        }
    }

    private void setDefaults() {
        float w = getWidth(), h = getHeight();
        for (int i = 0; i < COUNT; i++) {
            float[] c = baseCenter(i, w, h);
            nx[i] = c[0] / w;
            ny[i] = c[1] / h;
            sc[i] = 1f;
            vis[i] = true;
        }
    }

    private void load() {
        if (file == null || !file.exists()) return;
        try (BufferedReader r = new BufferedReader(new FileReader(file))) {
            String s;
            while ((s = r.readLine()) != null) {
                String[] t = s.trim().split("\\s+");
                if (t.length == 2 && "EXTRA".equals(t[0])) { extras = !"0".equals(t[1]); continue; }
                if (t.length < 5) continue;
                for (int i = 0; i < COUNT; i++) {
                    if (!NAMES[i].equals(t[0])) continue;
                    nx[i] = clamp(Float.parseFloat(t[1]), 0.02f, 0.98f);
                    ny[i] = clamp(Float.parseFloat(t[2]), 0.02f, 0.98f);
                    sc[i] = clamp(Float.parseFloat(t[3]), MIN_SCALE, MAX_SCALE);
                    vis[i] = !"0".equals(t[4]);
                }
            }
        } catch (Exception ignored) { }
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (!ready && w > 0 && h > 0) {
            setDefaults();
            load();
            ready = true;
        }
    }

    // ---------------------------------------------------------------- touch
    private void select(int i) {
        selected = i;
        if (listener != null) listener.onSelected(i);
        invalidate();
    }

    private int hitTest(float x, float y) {
        float w = getWidth(), h = getHeight(), pad = 8 * dp;
        int best = -1;
        float bestR = Float.MAX_VALUE;
        for (int i = 0; i < COUNT; i++) {
            float cx = nx[i] * w, cy = ny[i] * h, r = baseR(i, h) * sc[i];
            boolean hit;
            if (isRect(i)) hit = Math.abs(x - cx) <= 1.4f * r + pad && Math.abs(y - cy) <= r + pad;
            else hit = Math.hypot(x - cx, y - cy) <= r + pad;
            if (hit && r < bestR) { best = i; bestR = r; }   // the smallest element under the finger wins
        }
        return best;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float w = getWidth(), h = getHeight();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                int hit = hitTest(e.getX(), e.getY());
                select(hit);
                if (hit >= 0) {
                    dragging = true;
                    grabDx = nx[hit] * w - e.getX();
                    grabDy = ny[hit] * h - e.getY();
                    if (listener != null) listener.onDragging(true);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (dragging && selected >= 0) {
                    nx[selected] = clamp((e.getX() + grabDx) / w, 0.02f, 0.98f);
                    ny[selected] = clamp((e.getY() + grabDy) / h, 0.02f, 0.98f);
                    dirty = true;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging && listener != null) listener.onDragging(false);
                dragging = false;
                return true;
        }
        return super.onTouchEvent(e);
    }

    // ---------------------------------------------------------------- drawing
    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();

        // dark backdrop with a mock status bar so it is clear where the HUD sits in the game
        fill.setShader(new LinearGradient(0, 0, 0, h, 0xFF2B3038, 0xFF111316, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, fill);
        fill.setShader(null);
        fill.setColor(0x33FFFFFF);
        c.drawRect(0, h * 0.835f, w, h, fill);

        for (int i = 0; i < COUNT; i++) drawElement(c, i, w, h);
    }

    private void drawElement(Canvas c, int i, float w, float h) {
        float cx = nx[i] * w, cy = ny[i] * h, r = baseR(i, h) * sc[i];
        boolean inactive = (i == JUMP || i == CROUCH) && !extras;   // not shown in the game unless extra buttons are on
        boolean on = vis[i] && !inactive;
        float a = on ? 1f : 0.35f;
        float stroke = Math.max(2f * dp, h * 0.002f);

        // body
        fill.setColor(argb((int) (30 * a), 255, 255, 255));
        line.setStrokeWidth(stroke);
        line.setColor(argb((int) (150 * a), 255, 255, 255));
        line.setPathEffect(on ? null : new DashPathEffect(new float[]{12 * dp, 8 * dp}, 0));
        if (isRect(i)) {
            rect.set(cx - 1.4f * r, cy - r, cx + 1.4f * r, cy + r);
            c.drawRoundRect(rect, r * 0.5f, r * 0.5f, fill);
            c.drawRoundRect(rect, r * 0.5f, r * 0.5f, line);
        } else {
            c.drawCircle(cx, cy, r, fill);
            c.drawCircle(cx, cy, r, line);
        }
        line.setPathEffect(null);

        // glyph
        if (i == STICK) {
            fill.setColor(argb((int) (90 * a), 255, 255, 255));
            c.drawCircle(cx, cy, r * 0.38f, fill);
        } else {
            line.setColor(argb((int) (235 * a), 255, 255, 255));
            fill.setColor(argb((int) (235 * a), 255, 255, 255));
            drawIcon(c, i, cx, cy, isRect(i) ? r * 1.2f : r);
        }

        // selection
        if (i == selected) {
            line.setColor(0xFFFF5A5F);
            line.setStrokeWidth(3 * dp);
            float g = 6 * dp;
            if (isRect(i)) {
                rect.set(cx - 1.4f * r - g, cy - r - g, cx + 1.4f * r + g, cy + r + g);
                c.drawRoundRect(rect, r * 0.5f + g, r * 0.5f + g, line);
            } else {
                c.drawCircle(cx, cy, r + g, line);
            }
        }
    }

    private static int argb(int a, int r, int g, int b) {
        return (Math.max(0, Math.min(255, a)) << 24) | (r << 16) | (g << 8) | b;
    }

    /** Same glyphs as the native overlay (DrawIcon in i_touch.cpp). */
    private void drawIcon(Canvas c, int id, float cx, float cy, float rad) {
        float k = rad * 0.52f;
        float t = Math.max(2f * dp, rad * 0.13f);
        line.setStrokeWidth(t);
        switch (id) {
            case FIRE:
                c.drawCircle(cx, cy, k * 0.62f, line);
                c.drawLine(cx, cy - k * 0.85f, cx, cy - k * 1.3f, line);
                c.drawLine(cx, cy + k * 0.85f, cx, cy + k * 1.3f, line);
                c.drawLine(cx - k * 0.85f, cy, cx - k * 1.3f, cy, line);
                c.drawLine(cx + k * 0.85f, cy, cx + k * 1.3f, cy, line);
                c.drawCircle(cx, cy, k * 0.2f, fill);
                break;
            case USE:
                rect.set(cx - k * 0.6f, cy - k * 1.05f, cx + k * 0.6f, cy + k * 1.05f);
                c.drawRect(rect, line);
                c.drawCircle(cx + k * 0.25f, cy + k * 0.1f, k * 0.17f, fill);
                break;
            case PREV: {
                line.setStrokeWidth(t * 1.3f);
                Path p = new Path();
                p.moveTo(cx + k * 0.35f, cy - k * 0.9f);
                p.lineTo(cx - k * 0.35f, cy);
                p.lineTo(cx + k * 0.35f, cy + k * 0.9f);
                c.drawPath(p, line);
                break;
            }
            case NEXT: {
                line.setStrokeWidth(t * 1.3f);
                Path p = new Path();
                p.moveTo(cx - k * 0.35f, cy - k * 0.9f);
                p.lineTo(cx + k * 0.35f, cy);
                p.lineTo(cx - k * 0.35f, cy + k * 0.9f);
                c.drawPath(p, line);
                break;
            }
            case MENU:
                for (int j = -1; j <= 1; j++)
                    c.drawLine(cx - k * 0.85f, cy + j * k * 0.6f, cx + k * 0.85f, cy + j * k * 0.6f, line);
                break;
            case MAP:
                c.drawCircle(cx, cy - k * 0.3f, k * 0.55f, line);
                c.drawLine(cx - k * 0.5f, cy - k * 0.05f, cx, cy + k * 1.0f, line);
                c.drawLine(cx + k * 0.5f, cy - k * 0.05f, cx, cy + k * 1.0f, line);
                c.drawCircle(cx, cy - k * 0.3f, k * 0.16f, fill);
                break;
            case INVL:
            case INVR: {
                float dir = id == INVL ? 1f : -1f;   // chevron on the outer side, slot on the inner side
                Path p = new Path();
                p.moveTo(cx - dir * k * 0.25f, cy - k * 0.7f);
                p.lineTo(cx - dir * k * 0.8f, cy);
                p.lineTo(cx - dir * k * 0.25f, cy + k * 0.7f);
                c.drawPath(p, line);
                line.setStrokeWidth(t * 0.8f);
                float x0 = cx + dir * k * 0.15f, x1 = cx + dir * k * 0.95f;
                rect.set(Math.min(x0, x1), cy - k * 0.5f, Math.max(x0, x1), cy + k * 0.5f);
                c.drawRect(rect, line);
                break;
            }
            case ITEM:
                rect.set(cx - k * 0.7f, cy - k * 0.7f, cx + k * 0.7f, cy + k * 0.7f);
                c.drawRect(rect, line);
                c.drawCircle(cx, cy, k * 0.3f, fill);
                break;
            case JUMP: {
                c.drawLine(cx, cy + k * 0.3f, cx, cy - k * 0.75f, line);
                Path p = new Path();
                p.moveTo(cx - k * 0.45f, cy - k * 0.3f);
                p.lineTo(cx, cy - k * 0.8f);
                p.lineTo(cx + k * 0.45f, cy - k * 0.3f);
                c.drawPath(p, line);
                c.drawLine(cx - k * 0.65f, cy + k * 0.8f, cx + k * 0.65f, cy + k * 0.8f, line);
                break;
            }
            case CROUCH: {
                c.drawLine(cx, cy - k * 0.3f, cx, cy + k * 0.75f, line);
                Path p = new Path();
                p.moveTo(cx - k * 0.45f, cy + k * 0.3f);
                p.lineTo(cx, cy + k * 0.8f);
                p.lineTo(cx + k * 0.45f, cy + k * 0.3f);
                c.drawPath(p, line);
                c.drawLine(cx - k * 0.65f, cy - k * 0.8f, cx + k * 0.65f, cy - k * 0.8f, line);
                break;
            }
            case FLYU:
            case FLYD: {
                float s = id == FLYU ? 1f : -1f;
                line.setStrokeWidth(t * 1.2f);
                for (int j = 0; j < 2; j++) {
                    float dy = (id == FLYU ? (j == 0 ? -0.4f : 0.2f) : (j == 0 ? -0.2f : 0.4f)) * k;
                    Path p = new Path();
                    p.moveTo(cx - k * 0.6f, cy + dy + s * k * 0.35f);
                    p.lineTo(cx, cy + dy - s * k * 0.15f);
                    p.lineTo(cx + k * 0.6f, cy + dy + s * k * 0.35f);
                    c.drawPath(p, line);
                }
                break;
            }
            case CON: {
                Path p = new Path();
                p.moveTo(cx - k * 0.8f, cy - k * 0.5f);
                p.lineTo(cx - k * 0.2f, cy);
                p.lineTo(cx - k * 0.8f, cy + k * 0.5f);
                c.drawPath(p, line);
                c.drawLine(cx + k * 0.1f, cy + k * 0.6f, cx + k * 0.9f, cy + k * 0.6f, line);
                break;
            }
        }
    }
}
