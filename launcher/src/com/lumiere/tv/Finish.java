package com.lumiere.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.Arrays;

/**
 * What Lumiere's own surfaces are made of (Settings › Look &amp; feel › Finish, 1.8.0): Frost, the dark glass it always
 * had; Crystal, clear glass whose edges bend the picture behind them; Basalt, dark matte stone.
 *
 * Every surface still makes its Frost drawing and hands it in here: with Frost chosen it comes back untouched.
 * Nothing is worked out per pixel while you use it. Crystal's bent edge is a thin mesh around the shape that shows the
 * picture itself a little shifted, drawn by the graphics chip (Android 10 or newer; before that the edge is only lit).
 */
final class Finish {
    private Finish() {}

    static final String P_KIND = "finish";
    static final String P_GLASS_TINT = "liquid_glass_tint";
    static final String P_CRYSTAL_TINT = "crystal_tint";
    static final int FROST = 0, CRYSTAL = 1, BASALT = 2, LIQUID_GLASS = 3;
    /** Names, like the themes': the same in every language. */
    static final String[] NAMES = {"Frost", "Crystal", "Basalt", "Liquid Glass"};

    static int kind = FROST;
    static int glassTint = 35;
    static int crystalTint = 35;

    static boolean isGlass() { return kind == CRYSTAL || kind == LIQUID_GLASS; }

    /** A saved value this version doesn't know is Frost. */
    static int of(int saved) { return saved == CRYSTAL || saved == BASALT || saved == LIQUID_GLASS ? saved : FROST; }

    static int of(Context c) { return of(U.prefs(c).getInt(P_KIND, FROST)); }

    static int clampTint(int v) { return Math.max(0, Math.min(100, v)); }

    static void load(Context c) {
        kind = of(c);
        glassTint = clampTint(U.prefs(c).getInt(P_GLASS_TINT, 35));
        crystalTint = clampTint(U.prefs(c).getInt(P_CRYSTAL_TINT, 35));
        if (!isGlass()) Arrays.fill(SHADERS, null); // they hold the pictures
    }

    // ------------------------------------------------------------------ the surfaces

    private static final int PICTURE = 0, FOCUSED = 1, DOCK = 2, CARD = 3, PANEL = 4, RIM = 5, CAP = 6;

    /** Right on Home's picture: the clock, the round buttons, the spotlight's More info. Radius in px, as everywhere here. */
    static Drawable onPicture(View host, float radius, boolean focused, Drawable frost) {
        return kind == FROST ? frost : new Surface(host, radius, focused ? FOCUSED : PICTURE);
    }

    static Drawable dock(View host, float radius, Drawable frost) {
        return kind == FROST ? frost : new Surface(host, radius, DOCK);
    }

    /** A card on a shelf that scrolls; {@code ring}: it shows the focus itself. */
    static Drawable card(View host, float radius, boolean ring, Drawable frost) {
        if (kind == FROST) return frost;
        Surface s = new Surface(host, radius, CARD);
        s.ring = ring;
        return s;
    }

    /** Updates the focus ring on an existing card surface without reallocating its shader. */
    static boolean setCardRing(Drawable d, boolean ring) {
        if (!(d instanceof Surface)) return false;
        ((Surface) d).setRing(ring);
        return true;
    }

    /** Something you read on: Settings, a menu, What's new. */
    static Drawable panel(View host, float radius, Drawable frost) {
        return kind == FROST ? frost : new Surface(host, radius, PANEL);
    }

    /** The edge over a card that has a picture of its own (Details, Search). */
    static Drawable rim(View host, float radius, Drawable frost) {
        return kind == FROST ? frost : new Surface(host, radius, RIM);
    }

    /** The shine over an app's picture. */
    static Drawable cap(View host, float radius, Drawable frost) {
        return kind == FROST ? frost : new Surface(host, radius, CAP);
    }

    /** How strongly a card's own picture shows: more through Crystal/Liquid Glass, not through stone. */
    static float art(float frost) {
        return kind == LIQUID_GLASS ? Math.min(1f, frost * 1.65f) : kind == CRYSTAL ? Math.min(1f, frost * 1.5f) : kind == BASALT ? 0f : frost;
    }

    /**
     * Over an app's picture, on the dock and in All apps: in Frost a thin light edge and nothing else (1.9.2).
     * Crystal/Liquid Glass and Basalt draw their own.
     */
    static Drawable tile(View host, float radiusDp, float edgeDp, int edge) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0);
        g.setCornerRadius(V.dpf(radiusDp));
        g.setStroke(Math.max(1, V.dp(edgeDp)), edge);
        return cap(host, V.dpf(radiusDp), g);
    }

    /** The dark veil over that picture, lighter for Crystal/Liquid Glass and gone for Basalt. */
    static Drawable veil(GradientDrawable.Orientation o, int[] frost) {
        if (kind == BASALT) return null;
        int[] c = frost;
        if (isGlass()) {
            float scale = kind == LIQUID_GLASS ? 0.82f : 0.86f;
            c = frost.clone();
            for (int i = 0; i < c.length; i++) c[i] = U.alpha(c[i], (c[i] >>> 24) / 255f * scale);
        }
        return new GradientDrawable(o, c);
    }

    /** The Live TV tile in the dock. */
    static GradientDrawable live(int[] frost) {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                kind == LIQUID_GLASS ? new int[] {0xD8821226, 0xC23D0A14}
                : kind == CRYSTAL ? new int[] {0xD87A0E20, 0xC23A0810}
                : kind == BASALT ? new int[] {0xFF4A1A20, 0xFF2B1215} : frost);
    }

    // ------------------------------------------------------------------ rows, chips and small buttons

    /** Whether {@link V#shape} makes this a {@link Film}: a pale see-through fill on something at least card-round. Pure. */
    static boolean isFilm(int fill, float radiusDp) {
        int a = fill >>> 24;
        return (fill & 0xFFFFFF) == 0xFFFFFF && a >= 0x0D && a <= 0x29 && radiusDp >= 9;
    }

    /** Crystal's pale fill, top, middle and bottom: the light falls from above. Pure. */
    static int[] crystalFilm(int fill) {
        float a = (fill >>> 24) / 255f;
        return new int[] {white(a + 0.07f), white(a * 0.72f), white(a + 0.02f)};
    }

    /** Basalt's: raised stone, a little lighter the stronger the fill was. Solid, so nothing shines through. Pure. */
    static int[] basaltFilm(int fill) {
        int a = fill >>> 24;
        return new int[] {grey(34 + a * 0.62f), grey(26 + a * 0.40f)};
    }

    /** A pale hairline in this finish; Liquid Glass softens focus rings to match the dock's luminous rim. Pure. */
    static int edge(int kind, int stroke) {
        if (kind == FROST || (stroke & 0xFFFFFF) != 0xFFFFFF) return stroke;
        int a = stroke >>> 24;
        if (a == 0) return stroke;
        if (kind == LIQUID_GLASS) {
            if (a > 0x66) return 0x78FFFFFF;
            return Math.min(0x66, Math.round(a * 1.15f)) << 24 | 0xFFFFFF;
        }
        if (a > 0x66) return stroke;
        return Math.min(0x8C, Math.round(a * (kind == CRYSTAL ? 1.75f : 0.55f))) << 24 | 0xFFFFFF;
    }

    private static int white(float a) { return Math.round(255 * Math.max(0f, Math.min(1f, a))) << 24 | 0xFFFFFF; }

    /** Stone isn't a plain grey: a touch of blue. */
    private static int grey(float v) {
        int g = Math.max(0, Math.min(255, Math.round(v))), b = Math.min(255, Math.round(v * 1.045f));
        return 0xFF000000 | g << 16 | g << 8 | b;
    }

    /** A row, chip or small button on a panel, in Crystal or Basalt. Callers set the hairline as on any other shape. */
    static final class Film extends GradientDrawable {
        Film(int fill) {
            super(Orientation.TOP_BOTTOM, colours(kind, fill));
        }

        /** A new fill keeps the finish: a tile that's lighter while it has the focus stays stone, or glass. */
        @Override public void setColor(int fill) { setColors(colours(kind, fill)); }

        /** Top to bottom: this finish for a pale see-through fill; any other colour, such as a service's own, as it is. Pure. */
        static int[] colours(int kind, int fill) {
            if (kind == FROST || !isFilm(fill, 9)) return new int[] {fill, fill};
            return kind == BASALT ? basaltFilm(fill) : crystalFilm(fill);
        }

        @Override public void setStroke(int width, int color) { super.setStroke(width, edge(kind, color)); }
    }

    // ------------------------------------------------------------------ what's behind the glass

    /** Home's shading, as small as this: the fades and scrims that lie over the picture and under the glass. */
    static final int SW = 96, SH = 54;
    private static final WeakReference<?>[] NONE = {};
    private static WeakReference<?>[] over = NONE;
    private static Bitmap shadeBitmap;
    private static Canvas shadeCanvas;
    private static int[] shade, shadeNew;
    /** Goes up with every change behind the glass. */
    private static int seen;
    /** How much of the picture shows: it steps aside for a live channel. */
    private static float shown = 1f;

    /** Home's layers between the picture and its buttons (Crystal shows the picture shaded the same way in its edges). */
    static void under(View... views) {
        over = new WeakReference<?>[views.length];
        for (int i = 0; i < views.length; i++) over[i] = new WeakReference<>(views[i]);
        shade = null;
    }

    /** Main thread, a few times a second, with {@link Glass}: reads the shading again. True when it changed. */
    static boolean readShading() {
        if (kind != CRYSTAL || over.length == 0) return false;
        HeroWall wall = Glass.wall();
        float now = wall == null ? 1f : wall.getAlpha();
        boolean aside = now != shown;
        shown = now;
        if (aside) seen++;
        if (shadeBitmap == null) {
            shadeBitmap = Bitmap.createBitmap(SW, SH, Bitmap.Config.ARGB_8888);
            shadeCanvas = new Canvas(shadeBitmap);
            shadeNew = new int[SW * SH];
        }
        shadeBitmap.eraseColor(0);
        for (WeakReference<?> w : over) {
            View v = (View) w.get();
            if (v == null || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.01f || v.getWidth() == 0) continue;
            int s = shadeCanvas.save();
            shadeCanvas.scale(SW / (float) U.W, SH / (float) U.H);
            shadeCanvas.translate(v.getX(), v.getY());
            shadeCanvas.saveLayerAlpha(0, 0, v.getWidth(), v.getHeight(), Math.round(255 * v.getAlpha()));
            try { v.draw(shadeCanvas); } catch (Throwable ignored) {}
            shadeCanvas.restoreToCount(s);
        }
        shadeBitmap.getPixels(shadeNew, 0, SW, 0, 0, SW, SH);
        if (shade != null && Arrays.equals(shade, shadeNew)) return aside;
        int[] was = shade;
        shade = shadeNew;
        shadeNew = was != null ? was : new int[SW * SH];
        seen++;
        return true;
    }

    /** A new blurred copy is there. */
    static void newCopy() { seen++; }

    /**
     * The shading at a point of the screen: how much of the picture it hides (0 to 1), and the red, green and blue it
     * adds (0 to 255, already weakened by that). Pure.
     */
    static void shadeAt(int[] shade, float x, float y, int screenW, int screenH, float[] out) {
        out[0] = out[1] = out[2] = out[3] = 0f;
        if (shade == null) return;
        float fx = Math.max(0, Math.min(SW - 1.001f, x * SW / screenW - 0.5f)), fy = Math.max(0, Math.min(SH - 1.001f, y * SH / screenH - 0.5f));
        int xi = (int) fx, yi = (int) fy, o = yi * SW + xi;
        fx -= xi;
        fy -= yi;
        for (int i = 0; i < 4; i++) {
            int c = shade[o + (i & 1) + (i >> 1) * SW];
            float a = ((i & 1) == 0 ? 1 - fx : fx) * (i < 2 ? 1 - fy : fy) * (c >>> 24) / 255f;
            out[0] += a;
            out[1] += a * (c >> 16 & 255);
            out[2] += a * (c >> 8 & 255);
            out[3] += a * (c & 255);
        }
    }

    /**
     * How much Crystal darkens itself over something this bright (0 to 1), so white text and icons stay readable:
     * next to nothing on a dark picture, most on a white sky. Pure.
     */
    static float tint(float light) {
        return Math.max(0.05f, Math.min(0.85f, 1f - 0.27f / Math.max(0.01f, light)));
    }

    // ------------------------------------------------------------------ the shape's edge

    /** Points around a rounded rectangle: {@link #K} steps in each corner; the straight sides need none. */
    static final int K = 8, N = 4 * (K + 1);
    private static final float[] NX = new float[N], NY = new float[N];
    static {
        for (int q = 0, i = 0; q < 4; q++) for (int k = 0; k <= K; k++, i++) { // from the left side round by the top
            double a = Math.PI * (1 + q * 0.5 + 0.5 * k / K);
            NX[i] = (float) Math.cos(a);
            NY[i] = (float) Math.sin(a);
        }
    }

    /**
     * One ring of points, {@code in} px inside the edge of a {@code w} x {@code h} shape with corners of {@code r}
     * (negative: outside), as x, y pairs from {@code at}. Deeper than the corner is round, the corner is a point. Pure.
     */
    static void ring(float w, float h, float r, float in, float[] out, int at) {
        float c = Math.max(r, Math.min(in, Math.min(w, h) / 2f)), round = Math.max(0f, r - in);
        for (int i = 0; i < N; i++) {
            int q = i / (K + 1); // 0 top left, 1 top right, 2 bottom right, 3 bottom left
            out[at + 2 * i] = (q == 0 || q == 3 ? c : w - c) + NX[i] * round;
            out[at + 2 * i + 1] = (q < 2 ? c : h - c) + NY[i] * round;
        }
    }

    /** The triangles between {@code rings} rings. Pure. */
    static short[] triangles(int rings) {
        short[] t = new short[(rings - 1) * N * 6];
        int o = 0;
        for (int j = 0; j + 1 < rings; j++) for (int i = 0; i < N; i++) {
            int a = j * N + i, b = j * N + (i + 1) % N, c = a + N, d = b + N;
            t[o++] = (short) a; t[o++] = (short) b; t[o++] = (short) c;
            t[o++] = (short) b; t[o++] = (short) d; t[o++] = (short) c;
        }
        return t;
    }

    /** Distance from a point to the shape's edge, negative inside. Pure. */
    static float distance(float x, float y, float w, float h, float r) {
        float ax = Math.abs(x - w / 2f) - (w / 2f - r), ay = Math.abs(y - h / 2f) - (h / 2f - r);
        float mx = Math.max(ax, 0), my = Math.max(ay, 0);
        return (float) Math.sqrt(mx * mx + my * my) + Math.min(Math.max(ax, ay), 0) - r;
    }

    /** A colour that adds exactly this much light, 0 to 255 each. Pure. */
    static int glow(float r, float g, float b) {
        float a = Math.max(r, Math.max(g, b));
        if (a < 0.5f) return 0;
        return Math.min(255, Math.round(a)) << 24 | Math.min(255, Math.round(r * 255 / a)) << 16
                | Math.min(255, Math.round(g * 255 / a)) << 8 | Math.min(255, Math.round(b * 255 / a));
    }

    private static float luma(float r, float g, float b) { return (0.3f * r + 0.59f * g + 0.11f * b) / 255f; }

    /** Where light from above and a little to the left meets an edge facing this way: 1 full on, -1 away from it. */
    private static float facing(int i) { return NX[i] * -0.5f + NY[i] * -0.866f; }

    /** Several rings of points, each with a colour: how the lens, the shadow and the soft light inside an edge are drawn. */
    private static final class Mesh {
        final int rings;
        final float[] xy;
        int[] color;
        final short[] tri;
        float[] tex;

        Mesh(int rings) {
            this.rings = rings;
            xy = new float[rings * N * 2];
            color = new int[rings * N];
            tri = triangles(rings);
        }

        void draw(Canvas c, Paint p) {
            c.drawVertices(Canvas.VertexMode.TRIANGLES, xy.length, xy, 0, tex, 0, color, 0, tri, 0, tri.length, p);
        }
    }

    /** Before Android 10 the graphics chip doesn't draw meshes: no bent edge and no shadow there, the rest is the same. */
    private static final boolean MESH = Build.VERSION.SDK_INT >= 29;

    // ------------------------------------------------------------------ Basalt's grain

    static final int GRAIN = 256;
    private static Bitmap grain;

    /** A tile of fine grain that repeats without a seam: faint white and black on the stone. Pure. */
    static int[] grainPixels() {
        int[] p = new int[GRAIN * GRAIN];
        for (int y = 0; y < GRAIN; y++) for (int x = 0; x < GRAIN; x++) {
            float v = (hash(x, y) - 0.5f) * 5f + (noise(x / 4f, y / 4f, 64, 64) - 0.5f) * 5f + (noise(x / 64f, y / 32f, 4, 8) - 0.5f) * 1.2f;
            p[y * GRAIN + x] = v >= 0 ? Math.round(v / 228f * 255f) << 24 | 0xFFFFFF : Math.round(Math.min(1f, -v / 27f) * 255f) << 24;
        }
        return p;
    }

    private static float hash(int x, int y) {
        int n = x * 374761393 + y * 668265263;
        n = (n ^ (n >>> 13)) * 1274126177;
        return ((n ^ (n >>> 16)) & 0xFFFF) / 65535f;
    }

    /** Smooth noise that repeats after {@code w} x {@code h} cells. */
    private static float noise(float x, float y, int w, int h) {
        int xi = (int) x, yi = (int) y;
        float fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        int x1 = (xi + 1) % w, y1 = (yi + 1) % h;
        float a = hash(xi + 7000, yi), b = hash(x1 + 7000, yi), c = hash(xi + 7000, y1), d = hash(x1 + 7000, y1);
        return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy;
    }

    private static Bitmap grain() {
        if (grain == null) grain = Bitmap.createBitmap(grainPixels(), GRAIN, GRAIN, Bitmap.Config.ARGB_8888);
        return grain;
    }

    // ------------------------------------------------------------------ drawing

    /** A picture ready to draw with, shared by every surface, so a picture that's gone isn't kept by a hidden button. */
    private static final class Picture {
        final Bitmap of;
        final BitmapShader shader;

        Picture(Bitmap b) {
            of = b;
            shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            if (Build.VERSION.SDK_INT >= 33) shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        }
    }

    /** The one fading out, the one fading in, and the softened copy. */
    private static final Picture[] SHADERS = new Picture[3];

    /** Home let its pictures go: don't keep the last ones here. The next draw makes them again. */
    static void release() { Arrays.fill(SHADERS, null); }

    private static BitmapShader shader(int i, Bitmap b) {
        if (SHADERS[i] == null || SHADERS[i].of != b) {
            int other = 1 - i;
            if (i < 2 && SHADERS[other] != null && SHADERS[other].of == b) { // the one that faded in stays, at the back now
                SHADERS[i] = SHADERS[other];
                SHADERS[other] = null;
            } else {
                SHADERS[i] = new Picture(b);
            }
        }
        return SHADERS[i].shader;
    }

    private static final class Surface extends Drawable {
        private static final PorterDuffXfermode ADD = new PorterDuffXfermode(PorterDuff.Mode.ADD);

        private final View host;
        private final float radius;
        private final int look;
        private final int kind = Finish.kind;
        private final boolean lowRam;
        boolean ring;

        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint flat = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mesh = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF box = new RectF();
        private final RectF glowBox = new RectF();
        private final int[] loc = new int[2];
        private final Matrix m = new Matrix();

        private int w = -1, h = -1;
        private float r;
        private Mesh lens, light, shadow;
        private Shader body, rimLight, grained, sheen;

        // the pictures in the bent edge: at most the one fading out and the one fading in
        private final Bitmap[] pics = new Bitmap[2];
        private final Matrix[] places = {new Matrix(), new Matrix()};
        private final float[] strength = new float[2];
        private final ColorFilter[] tones = new ColorFilter[2];
        /** What Home's shading adds to the bent edge, per point (the mesh's own colours are what it hides). */
        private int[] haze;
        private final float[] one = new float[4];
        private int shadedAt = -1, shadedX, shadedY, measuredAt = -1, measuredX, measuredY;
        private float dark = -1;

        Surface(View host, float radius, int look) {
            this.host = host;
            this.lowRam = host != null && U.lowRam(host.getContext());
            this.radius = radius;
            this.look = look;
            line.setStyle(Paint.Style.STROKE);
            mesh.setColor(0xFFFFFFFF);
            if (host != null && isGlass() && look != CAP && look != CARD) Glass.registerOnce(host); // redrawn as the picture moves
        }

        void setRing(boolean ring) {
            if (this.ring != ring) {
                this.ring = ring;
                if (w > 0 && h > 0 && look == CARD) {
                    shadow = (MESH && !lowRam && ring) ? shadow(0.46f, V.dpf(14), V.dpf(6)) : null;
                }
                invalidateSelf();
            }
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            if (w != b.width() || h != b.height()) shape(b.width(), b.height());
            int s = c.save();
            c.translate(b.left, b.top);
            box.set(0, 0, w, h);
            if (shadow != null && c.isHardwareAccelerated() && !clipped()) { mesh.setShader(null); mesh.setColorFilter(null); mesh.setAlpha(255); shadow.draw(c, mesh); }
            if (kind == BASALT) stone(c); else glass(c);
            if (look == FOCUSED || ring) {
                if (kind == LIQUID_GLASS) {
                    LinearGradient focRim = new LinearGradient(0, 0, w, h,
                            new int[] {0xE8FFFFFF, 0x68FFFFFF, 0x48FFFFFF, 0xB0FFFFFF},
                            new float[] {0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP);
                    stroke(c, Math.max(1f, V.dpf(1.1f)), focRim, 0xCCFFFFFF);
                } else {
                    stroke(c, V.dpf(1.0f), null, V.FOCUS);
                }
            }
            c.restoreToCount(s);
        }

        /** The shadow falls outside the view: none where its layer or any clipping ancestor would cut it off. */
        private boolean clipped() {
            if (host.getLayerType() != View.LAYER_TYPE_NONE) return true;
            float pad = V.dpf(18);
            float l = 0, t = 0, r = w, b = h;
            View child = host;
            for (android.view.ViewParent p = child.getParent(); p instanceof android.view.ViewGroup; p = p.getParent()) {
                android.view.ViewGroup vg = (android.view.ViewGroup) p;
                float dx = child.getLeft() - vg.getScrollX();
                float dy = child.getTop() - vg.getScrollY();
                l += dx; t += dy; r += dx; b += dy;
                if ((vg.getClipChildren() || vg.getClipToOutline())
                        && (l - pad < 0 || t - pad < 0 || r + pad > vg.getWidth() || b + pad > vg.getHeight())) {
                    return true;
                }
                child = vg;
            }
            return false;
        }

        /** Everything that only depends on the size. */
        private void shape(int nw, int nh) {
            w = nw;
            h = nh;
            r = Math.min(radius, Math.min(w, h) / 2f);
            boolean stone = kind == BASALT;
            boolean solid = look != RIM && look != CAP;
            shadow = (MESH && !lowRam && (look == FOCUSED || (look == CARD && ring)))
                    ? shadow(0.46f, V.dpf(14), V.dpf(6)) : null;
            lens = null;
            light = null;
            if (stone) {
                float lift = look == FOCUSED ? 20 : look == PANEL ? 2 : 0;
                body = new LinearGradient(0, 0, 0, h, grey(29 + lift), grey(19 + lift), Shader.TileMode.CLAMP);
                BitmapShader g = new BitmapShader(grain(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
                grained = g;
                rimLight = new LinearGradient(0, 0, w * 0.12f, h, new int[] {0x3CFFFFFF, 0x12FFFFFF, 0x0AFFFFFF}, new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
                return;
            }
            float most = Math.min(w, h) / 2f * 0.72f;
            float wide = Math.min(most, V.dpf(look == DOCK ? 15 : look == PANEL || look == RIM ? 14 : look == CAP ? 5 : 11));
            if (MESH && !lowRam && !(kind == LIQUID_GLASS && look == CARD)) {
                if (look != CARD && look != CAP) lens = lens(wide);
                light = light(wide);
            }
            sheen = new LinearGradient(0, 0, 0, h, new int[] {white(look == CAP ? 0.16f : 0.11f), white(look == PANEL || look == RIM ? 0f : 0.045f),
                    white(look == PANEL || look == RIM ? 0f : 0.03f), white(look == CAP ? 0.07f : 0.06f)},
                    new float[] {0f, look == PANEL || look == RIM ? 0.18f : 0.45f, 0.8f, 1f}, Shader.TileMode.CLAMP);
            rimLight = new LinearGradient(0, 0, Math.min(w * 0.3f, h), h, new int[] {white(0.82f), white(0.34f), white(0.30f), white(0.64f)},
                    new float[] {0f, 0.38f, 0.66f, 1f}, Shader.TileMode.CLAMP);
        }

        /** The edge's own piece of the picture, taken from further in the closer it is to the edge, as a thick rim does. */
        private Mesh lens(float wide) {
            final float[] in = {-0.5f, 0.5f, wide * 0.10f, wide * 0.22f, wide * 0.36f, wide * 0.52f, wide * 0.74f, wide};
            Mesh q = new Mesh(in.length);
            q.tex = new float[q.xy.length];
            for (int j = 0; j < in.length; j++) {
                int at = j * N * 2;
                ring(w, h, r, in[j], q.xy, at);
                float s = 1f - Math.max(0f, in[j]) / wide, shift = 2.1f * wide * s * s;
                for (int i = 0; i < N; i++) {
                    q.tex[at + 2 * i] = q.xy[at + 2 * i] - NX[i] * shift;
                    q.tex[at + 2 * i + 1] = q.xy[at + 2 * i + 1] - NY[i] * shift;
                }
            }
            return q;
        }

        /** A soft glow just inside the edge, strongest where the light comes from. */
        private Mesh light(float wide) {
            final float[] in = {-0.5f, 1f, wide * 0.22f, wide * 0.45f, wide * 0.7f, wide}, glow = {0f, 0.5f, 0.8f, 1f, 0.45f, 0f};
            Mesh q = new Mesh(in.length);
            for (int j = 0; j < in.length; j++) {
                ring(w, h, r, in[j], q.xy, j * N * 2);
                for (int i = 0; i < N; i++) {
                    float f = facing(i);
                    q.color[j * N + i] = white(glow[j] * (f > 0 ? 0.17f * f : -0.11f * f));
                }
            }
            return q;
        }

        private Mesh shadow(float strength, float soft, float drop) {
            final float out = soft * 3.2f;
            final float[] d = {-1f, out * 0.10f, // from just under the edge, which hides where it starts
                     out * 0.24f, out * 0.42f, out * 0.66f, out};
            Mesh q = new Mesh(d.length);
            for (int j = 0; j < d.length; j++) {
                int at = j * N * 2;
                ring(w, h, r, -d[j], q.xy, at);
                for (int i = 0; i < N; i++) {
                    float far = Math.max(0f, distance(q.xy[at + 2 * i], q.xy[at + 2 * i + 1] - drop, w, h, r));
                    float a = strength * (float) Math.exp(-far / soft) * (1f - Math.max(0f, d[j]) / out);
                    q.color[j * N + i] = Math.round(255 * a) << 24;
                }
            }
            return q;
        }

        private void stone(Canvas c) {
            if (look == CAP || look == RIM) { stroke(c, V.dpf(0.8f), null, look == RIM ? 0x30FFFFFF : 0x1CFFFFFF); return; }
            flat.setShader(body);
            c.drawRoundRect(box, r, r, flat);
            fill.setShader(grained);
            c.drawRoundRect(box, r, r, fill);
            stroke(c, V.dpf(1f), rimLight, 0xFFFFFFFF);
        }

        private void glass(Canvas c) {
            boolean hw = c.isHardwareAccelerated();
            host.getLocationInWindow(loc);
            if (kind == LIQUID_GLASS && look != CAP && look != RIM) {
                if (!hw || !drawLiquidShader(c)) drawLiquidFallback(c, hw);
                return;
            }
            if (look == PANEL || look == RIM) {
                Bitmap art = homeBehind(host.getContext()) ? Glass.soft() : null;
                if (art != null) {
                    BitmapShader s = shader(2, art);
                    toHost(m, U.W / (float) art.getWidth(), U.H / (float) art.getHeight());
                    s.setLocalMatrix(m);
                    if (look == PANEL) {
                        fill.setShader(s);
                        c.drawRoundRect(box, r, r, fill);
                    }
                    if (lens != null && hw) {
                        // over a card's own picture it fades out further in, and a white sky doesn't glare there
                        int g = look == RIM ? Math.round(255 * Math.min(1f, 0.30f / Math.max(0.01f, lightBehind()))) : 255;
                        for (int j = 0; j < lens.rings; j++) {
                            float a = j == 0 ? 0f : look == RIM ? 0.62f * (1f - (j - 1f) / (lens.rings - 2)) : 1f;
                            Arrays.fill(lens.color, j * N, (j + 1) * N, Math.round(255 * a) << 24 | g << 16 | g << 8 | g);
                        }
                        mesh.setShader(s);
                        mesh.setColorFilter(null);
                        mesh.setAlpha(255);
                        lens.draw(c, mesh);
                    }
                }
                if (look == PANEL) {
                    float ct = clampTint(crystalTint) / 100f;
                    flat.setShader(null);
                    flat.setColor(art == null ? 0xF2131822 : Math.round(255 * (0.22f + 0.40f * ct + 0.12f * lightBehind())) << 24 | 0x0A0E16);
                    c.drawRoundRect(box, r, r, flat);
                }
            } else if (look == CARD) {
                if (kind == CRYSTAL && homeBehind(host.getContext())) {
                    float ct = clampTint(crystalTint) / 100f;
                    Bitmap art = Glass.soft();
                    if (art != null && !art.isRecycled()) {
                        BitmapShader s = shader(2, art);
                        toHost(m, U.W / (float) art.getWidth(), U.H / (float) art.getHeight());
                        s.setLocalMatrix(m);
                        fill.setShader(s);
                        fill.setAlpha(255);
                        c.drawRoundRect(box, r, r, fill);
                    }
                    if (lens != null && hw) bend(c);
                    flat.setShader(null);
                    flat.setColor(Math.round(255 * (0.18f + 0.36f * ct + 0.12f * lightBehind())) << 24 | 0x0A0E16);
                    c.drawRoundRect(box, r, r, flat);
                } else {
                    Bitmap art = kind == LIQUID_GLASS && homeBehind(host.getContext())
                            ? (glassTint >= 30 ? Glass.latestBlurred() : Glass.soft()) : null;
                    if (art != null && !art.isRecycled()) {
                        if (shaderArt != art || shaderArtRef == null) {
                            shaderArt = art;
                            shaderArtRef = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        }
                        toHost(m, U.W / (float) art.getWidth(), U.H / (float) art.getHeight());
                        shaderArtRef.setLocalMatrix(m);
                        fill.setShader(shaderArtRef);
                        c.drawRoundRect(box, r, r, fill);
                        float t = clampTint(glassTint) / 100f;
                        int dimA = Math.round(255 * (0.14f + 0.42f * t));
                        flat.setShader(null);
                        flat.setColor((dimA << 24) | 0x0E131D);
                        c.drawRoundRect(box, r, r, flat);
                        if (sheen != null) {
                            fill.setShader(sheen);
                            c.drawRoundRect(box, r, r, fill);
                        }
                        stroke(c, V.dpf(0.9f), null, 0x55FFFFFF);
                        return;
                    }
                    flat.setShader(null);
                    flat.setColor(kind == LIQUID_GLASS ? 0x660E131D : 0x9E121722);
                    c.drawRoundRect(box, r, r, flat);
                    if (kind == LIQUID_GLASS) {
                        stroke(c, V.dpf(0.9f), null, 0x55FFFFFF);
                        return;
                    }
                }
            } else if (look != CAP) {
                float ct = clampTint(crystalTint) / 100f;
                Bitmap art = homeBehind(host.getContext()) ? Glass.soft() : null;
                if (art != null && !art.isRecycled()) {
                    BitmapShader s = shader(2, art);
                    toHost(m, U.W / (float) art.getWidth(), U.H / (float) art.getHeight());
                    s.setLocalMatrix(m);
                    fill.setShader(s);
                    fill.setAlpha(255);
                    c.drawRoundRect(box, r, r, fill);
                }
                if (lens != null && hw) bend(c);
                float want = 0.20f + 0.40f * ct + 0.12f * lightBehind();
                if (lowRam || dark < 0 || Math.abs(want - dark) < 0.01f) {
                    dark = want;
                } else { // over a few frames, so a new picture doesn't make it jump
                    dark += (want - dark) * 0.3f;
                    host.postInvalidateOnAnimation();
                }
                flat.setShader(null);
                flat.setColor(Math.round(255 * dark) << 24 | 0x0A0E16);
                c.drawRoundRect(box, r, r, flat);
            }
            flat.setShader(sheen);
            flat.setColor(look == FOCUSED ? 0xFFFFFFFF : 0xE6FFFFFF);
            c.drawRoundRect(box, r, r, flat);
            if (look == FOCUSED) {
                flat.setShader(null);
                flat.setColor(0x14FFFFFF);
                c.drawRoundRect(box, r, r, flat);
            }
            if (light != null && hw) {
                mesh.setShader(null);
                mesh.setColorFilter(null);
                mesh.setAlpha(255);
                light.draw(c, mesh);
            }
            if (look != FOCUSED && !ring) stroke(c, Math.max(1f, V.dpf(look == CAP ? 0.65f : 0.8f)), rimLight, look == PANEL || look == RIM ? 0x48FFFFFF : 0x55FFFFFF);
        }

        private static volatile boolean shaderBroken;
        private static final android.graphics.ColorMatrixColorFilter LIQUID_SAT;
        static {
            android.graphics.ColorMatrix cm = new android.graphics.ColorMatrix();
            cm.setSaturation(1.24f);
            LIQUID_SAT = new android.graphics.ColorMatrixColorFilter(cm);
        }
        private android.graphics.RuntimeShader liquidShader;

        private static final String LIQUID_GLASS_AGSL =
                "uniform shader content;\n"
                + "uniform shader blurred;\n"
                + "uniform float2 size;\n"
                + "uniform float radius;\n"
                + "uniform float bevel;\n"
                + "uniform float refractPx;\n"
                + "uniform float dispersion;\n"
                + "uniform float blurMix;\n"
                + "uniform float dimAmount;\n"
                + "float sdRoundBox(float2 p, float2 b, float r) {\n"
                + "    float2 q = abs(p) - b + r;\n"
                + "    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;\n"
                + "}\n"
                + "half4 main(float2 coord) {\n"
                + "    float2 halfB = size * 0.5;\n"
                + "    float2 p = coord - halfB;\n"
                + "    float d = sdRoundBox(p, halfB, radius);\n"
                + "    float cov = clamp(0.5 - d / 1.5, 0.0, 1.0);\n"
                + "    if (cov <= 0.004) return half4(0.0);\n"
                + "    float3 col;\n"
                + "    float lum;\n"
                + "    if (d < -bevel) {\n"
                + "        if (blurMix >= 0.90) {\n"
                + "            col = blurred.eval(coord).rgb;\n"
                + "        } else {\n"
                + "            float3 clearCol = content.eval(coord).rgb;\n"
                + "            col = (blurMix > 0.01) ? mix(clearCol, blurred.eval(coord).rgb, blurMix) : clearCol;\n"
                + "        }\n"
                + "        lum = dot(col, float3(0.2126, 0.7152, 0.0722));\n"
                + "        col = clamp(mix(float3(lum), col, 1.24), float3(0.0), float3(1.0));\n"
                + "        float topBounce = smoothstep(0.0, size.y * 0.45, size.y - coord.y) * 0.035;\n"
                + "        col = col * (1.0 - dimAmount - smoothstep(0.30, 0.88, lum) * 0.28) + float3(topBounce);\n"
                + "        return half4(half3(clamp(col, float3(0.0), float3(1.0)) * cov), half(cov));\n"
                + "    }\n"
                + "    float dx = sdRoundBox(p + float2(1.0, 0.0), halfB, radius) - d;\n"
                + "    float dy = sdRoundBox(p + float2(0.0, 1.0), halfB, radius) - d;\n"
                + "    float2 n = normalize(float2(dx, dy) + float2(1e-4));\n"
                + "    float t = clamp(-d / max(bevel, 1.0), 0.0, 1.0);\n"
                + "    float u = clamp(1.0 - t, 0.0, 1.0);\n"
                + "    float slope = u * u * u;\n"
                + "    float2 offset = -n * (slope * refractPx);\n"
                + "    float2 cG = clamp(coord + offset, float2(0.0), size);\n"
                + "    float3 clearCol;\n"
                + "    if (slope > 0.08) {\n"
                + "        float2 cR = clamp(coord + offset * (1.0 - dispersion * slope), float2(0.0), size);\n"
                + "        float2 cB = clamp(coord + offset * (1.0 + dispersion * slope), float2(0.0), size);\n"
                + "        clearCol = float3(content.eval(cR).r, content.eval(cG).g, content.eval(cB).b);\n"
                + "    } else {\n"
                + "        clearCol = content.eval(cG).rgb;\n"
                + "    }\n"
                + "    col = (blurMix > 0.01) ? mix(clearCol, blurred.eval(cG).rgb, blurMix) : clearCol;\n"
                + "    lum = dot(col, float3(0.2126, 0.7152, 0.0722));\n"
                + "    col = clamp(mix(float3(lum), col, 1.24), float3(0.0), float3(1.0));\n"
                + "    float topBounce = smoothstep(0.0, size.y * 0.45, size.y - coord.y) * 0.035;\n"
                + "    col = col * (1.0 - dimAmount - smoothstep(0.30, 0.88, lum) * 0.28) + float3(topBounce);\n"
                + "    float2 lightDir = normalize(float2(-0.6, -0.8));\n"
                + "    float facing = dot(n, -lightDir);\n"
                + "    float fPos = max(facing, 0.0);\n"
                + "    float fNeg = max(-facing, 0.0);\n"
                + "    float lobeF = fPos * fPos * fPos;\n"
                + "    float lobeB = fNeg * fNeg * fNeg;\n"
                + "    float bandW = clamp(bevel * 0.55, 5.0, 14.0);\n"
                + "    float glowIn = clamp((-d - 1.2) / 2.2, 0.0, 1.0);\n"
                + "    float gT = clamp(1.0 - (-d - 2.2) / bandW, 0.0, 1.0);\n"
                + "    float glow = glowIn * gT * gT * cov;\n"
                + "    float hair = clamp(1.0 - abs(d + 1.0) / 1.1, 0.0, 1.0) * cov;\n"
                + "    float rimStrength = 0.10 + 0.28 * lobeF + 0.14 * lobeB;\n"
                + "    col += float3(glow * (0.015 + 0.07 * lobeF + 0.03 * lobeB));\n"
                + "    col = mix(col, float3(1.0), hair * rimStrength);\n"
                + "    col = clamp(col, float3(0.0), float3(1.0));\n"
                + "    return half4(half3(col * cov), half(cov));\n"
                + "}\n";

        private int shaderW = -1, shaderH = -1, shaderTint = -1;
        private Bitmap shaderArt, shaderBlur;
        private BitmapShader shaderArtRef, shaderBlurRef;
        private int shaderLocX = Integer.MIN_VALUE, shaderLocY = Integer.MIN_VALUE;
        private float shaderScaleX = -1f, shaderScaleY = -1f;

        private void drawLiquidFallback(Canvas c, boolean hw) {
            Bitmap softArt = homeBehind(host.getContext()) ? (lowRam ? Glass.latestBlurred() : Glass.soft()) : null;
            Bitmap blurArt = homeBehind(host.getContext()) ? Glass.latestBlurred() : null;
            if (softArt == null || softArt.isRecycled()) softArt = blurArt;
            if (softArt != null && !softArt.isRecycled()) {
                float t = clampTint(glassTint) / 100f;
                float curve = (float) Math.pow(t, 0.55);
                float blurMix = look == PANEL ? 0.28f + curve * 0.72f : 0.22f + curve * 0.78f;
                fill.setFilterBitmap(true);
                fill.setColorFilter(LIQUID_SAT);
                if (shaderArt != softArt || shaderArtRef == null) {
                    shaderArt = softArt;
                    shaderArtRef = new BitmapShader(softArt, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                }
                toHost(m, U.W / (float) softArt.getWidth(), U.H / (float) softArt.getHeight());
                shaderArtRef.setLocalMatrix(m);
                fill.setShader(shaderArtRef);
                fill.setAlpha(255);
                c.drawRoundRect(box, r, r, fill);
                if (!lowRam && blurArt != null && !blurArt.isRecycled() && blurArt != softArt && blurMix > 0.02f) {
                    if (shaderBlur != blurArt || shaderBlurRef == null) {
                        shaderBlur = blurArt;
                        shaderBlurRef = new BitmapShader(blurArt, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    }
                    toHost(m, U.W / (float) blurArt.getWidth(), U.H / (float) blurArt.getHeight());
                    shaderBlurRef.setLocalMatrix(m);
                    fill.setShader(shaderBlurRef);
                    fill.setAlpha(Math.round(255 * Math.min(1f, blurMix)));
                    c.drawRoundRect(box, r, r, fill);
                    fill.setAlpha(255);
                }
                fill.setColorFilter(null);
                float clearDim = look == PANEL ? 0.22f : 0.24f;
                float tintedDim = look == PANEL ? 0.56f : 0.54f;
                float dim = clearDim + (tintedDim - clearDim) * t;
                flat.setShader(null);
                flat.setColor(Math.round(255 * Math.min(0.80f, dim)) << 24);
                c.drawRoundRect(box, r, r, flat);
            } else {
                flat.setShader(null);
                flat.setColor(look == PANEL ? 0xE6101520 : 0xB80E131D);
                c.drawRoundRect(box, r, r, flat);
            }
            if (look == FOCUSED) {
                flat.setShader(new LinearGradient(0, 0, 0, h,
                        new int[] {0x1AFFFFFF, 0x04FFFFFF}, null, Shader.TileMode.CLAMP));
                flat.setColor(0xFFFFFFFF);
                c.drawRoundRect(box, r, r, flat);
            }
            if (light != null && hw) {
                mesh.setShader(null);
                mesh.setColorFilter(null);
                mesh.setAlpha(look == FOCUSED ? 44 : 26);
                light.draw(c, mesh);
                mesh.setAlpha(255);
            } else if (look != CAP) {
                Shader cornerGlow = new LinearGradient(0, 0, w, h,
                        new int[] {0x78FFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x60FFFFFF},
                        new float[] {0f, 0.28f, 0.72f, 1f}, Shader.TileMode.CLAMP);
                line.setShader(cornerGlow);
                line.setColor(0xFFFFFFFF);
                float maxIns = Math.min(w, h) * 0.26f;
                float[] insArr = {V.dpf(1.5f), V.dpf(3.0f)};
                float[] swArr = {V.dpf(2.4f), V.dpf(3.2f)};
                int[] aArr = look == FOCUSED ? new int[] {36, 18} : new int[] {16, 7};
                for (int i = 0; i < 2; i++) {
                    float ins = insArr[i];
                    if (ins >= maxIns) break;
                    line.setStrokeWidth(swArr[i]);
                    line.setAlpha(aArr[i]);
                    glowBox.set(box.left + ins, box.top + ins, box.right - ins, box.bottom - ins);
                    c.drawRoundRect(glowBox, Math.max(0f, r - ins), Math.max(0f, r - ins), line);
                }
                line.setAlpha(255);
            }
            if (look != FOCUSED && !ring) {
                stroke(c, Math.max(1f, V.dpf(0.85f)), new LinearGradient(0, 0, w, h,
                        new int[] {0x44FFFFFF, 0x10FFFFFF, 0x0CFFFFFF, 0x36FFFFFF},
                        new float[] {0f, 0.30f, 0.70f, 1f}, Shader.TileMode.CLAMP), 0xFFFFFFFF);
            }
        }

        private boolean drawLiquidShader(Canvas c) {
            if (Build.VERSION.SDK_INT < 33 || shaderBroken) return false;
            Bitmap art = homeBehind(host.getContext()) ? Glass.soft() : null;
            if (art == null || art.isRecycled()) return false;
            Bitmap blurArt = Glass.latestBlurred();
            if (blurArt == null || blurArt.isRecycled()) blurArt = art;
            try {
                if (liquidShader == null) {
                    liquidShader = new android.graphics.RuntimeShader(LIQUID_GLASS_AGSL);
                    shaderW = -1;
                    shaderArt = null;
                    shaderBlur = null;
                    shaderArtRef = null;
                    shaderBlurRef = null;
                }
                float hs = host.getScaleX() == 0 ? 1f : host.getScaleX();
                float vs = host.getScaleY() == 0 ? 1f : host.getScaleY();
                boolean moved = shaderLocX != loc[0] || shaderLocY != loc[1] || shaderScaleX != hs || shaderScaleY != vs;
                if (shaderArt != art || moved) {
                    if (shaderArt != art || shaderArtRef == null) {
                        shaderArt = art;
                        shaderArtRef = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        shaderArtRef.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                    }
                    toHost(m, U.W / (float) art.getWidth(), U.H / (float) art.getHeight());
                    shaderArtRef.setLocalMatrix(m);
                    liquidShader.setInputShader("content", shaderArtRef);
                }
                if (shaderBlur != blurArt || moved) {
                    if (shaderBlur != blurArt || shaderBlurRef == null) {
                        shaderBlur = blurArt;
                        shaderBlurRef = new BitmapShader(blurArt, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        shaderBlurRef.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                    }
                    toHost(m, U.W / (float) blurArt.getWidth(), U.H / (float) blurArt.getHeight());
                    shaderBlurRef.setLocalMatrix(m);
                    liquidShader.setInputShader("blurred", shaderBlurRef);
                }
                shaderLocX = loc[0];
                shaderLocY = loc[1];
                shaderScaleX = hs;
                shaderScaleY = vs;
                if (shaderW != w || shaderH != h || shaderTint != glassTint) {
                    shaderW = w;
                    shaderH = h;
                    shaderTint = glassTint;
                    liquidShader.setFloatUniform("size", (float) w, (float) h);
                    liquidShader.setFloatUniform("radius", r);
                    float bevel = Math.min(Math.min(w, h) * (look == CARD ? 0.38f : 0.46f), V.dpf(look == CARD ? 14f : 18f));
                    liquidShader.setFloatUniform("bevel", Math.max(6f, bevel));
                    liquidShader.setFloatUniform("refractPx", V.dpf(look == CARD ? 12f : 16f));
                    liquidShader.setFloatUniform("dispersion", (lowRam || look == DOCK || look == PANEL || look == CARD) ? 0f : 0.24f);
                    float t = clampTint(glassTint) / 100f;
                    float curve = (float) Math.pow(t, 0.55);
                    liquidShader.setFloatUniform("blurMix", look == PANEL ? 0.24f + curve * 0.76f : 0.18f + curve * 0.82f);
                    float clearDim = look == PANEL ? 0.22f : 0.18f;
                    float tintedDim = look == PANEL ? 0.56f : 0.48f;
                    liquidShader.setFloatUniform("dimAmount", clearDim + (tintedDim - clearDim) * t);
                }
                fill.setShader(liquidShader);
                c.drawRoundRect(box, r, r, fill);
                if (look == FOCUSED) {
                    flat.setShader(new LinearGradient(0, 0, 0, h,
                            new int[] {0x1AFFFFFF, 0x04FFFFFF}, null, Shader.TileMode.CLAMP));
                    flat.setColor(0xFFFFFFFF);
                    c.drawRoundRect(box, r, r, flat);
                    if (!ring) {
                        stroke(c, Math.max(1f, V.dpf(1.1f)), new LinearGradient(0, 0, w, h,
                                new int[] {0xB8FFFFFF, 0x44FFFFFF, 0x38FFFFFF, 0x88FFFFFF},
                                new float[] {0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP), 0xFFFFFFFF);
                    }
                }
                return true;
            } catch (Throwable t) {
                shaderBroken = true;
                return false;
            }
        }

        /** The picture on Home, live, in the mesh along the edge. Further in the glass is clear: the real picture shows. */
        private void bend(Canvas c) {
            HeroWall wall = Glass.wall();
            if (wall == null || !homeBehind(host.getContext())) return;
            int n = wall.pictures(pics, places, strength, tones);
            if (n == 0) return;
            if (shadedAt != seen || shadedX != loc[0] || shadedY != loc[1]) {
                shadedAt = seen;
                shadedX = loc[0];
                shadedY = loc[1];
                if (haze == null || haze.length != lens.color.length) haze = new int[lens.color.length];
                for (int j = 0; j < lens.rings; j++) {
                    float fade = j == 0 || j == lens.rings - 1 ? 0f
                            : j == 1 ? 0.65f
                            : j == 2 ? 0.95f
                            : Math.max(0f, 1f - (j - 2f) / (lens.rings - 3f));
                    int a = Math.round(255 * fade * fade);
                    for (int i = 0; i < N; i++) {
                        int o = (j * N + i) * 2;
                        shadeAt(shade, loc[0] + lens.tex[o], loc[1] + lens.tex[o + 1], U.W, U.H, one);
                        int g = Math.round(255 * (1f - one[0]));
                        lens.color[j * N + i] = a << 24 | g << 16 | g << 8 | g;
                        haze[j * N + i] = glow(one[1] * a / 255f, one[2] * a / 255f, one[3] * a / 255f);
                    }
                }
            }
            float t = kind == LIQUID_GLASS ? clampTint(glassTint) / 100f : 0f;
            float borderScale = kind == LIQUID_GLASS ? (1f - t * 0.45f) : 1f;
            for (int i = 0; i < n; i++) {
                BitmapShader s = shader(i, pics[i]);
                m.set(places[i]);
                m.postTranslate(-loc[0], -loc[1]);
                unzoom(m);
                s.setLocalMatrix(m);
                mesh.setShader(s);
                mesh.setColorFilter(tones[i]);
                mesh.setAlpha(Math.round(255 * strength[i] * borderScale));
                lens.draw(c, mesh);
                pics[i] = null;
            }
            int[] hides = lens.color;
            float[] tex = lens.tex;
            lens.color = haze;
            lens.tex = null;
            mesh.setShader(null);
            mesh.setColorFilter(null);
            mesh.setAlpha(kind == LIQUID_GLASS ? Math.round(255 * (0.45f * (1f - t * 0.65f))) : 255);
            mesh.setXfermode(ADD);
            lens.draw(c, mesh);
            mesh.setXfermode(null);
            lens.color = hides;
            lens.tex = tex;
        }

        private void toHost(Matrix m, float sx, float sy) {
            m.setScale(sx, sy);
            m.postTranslate(-loc[0], -loc[1]);
            unzoom(m);
        }

        private void unzoom(Matrix m) {
            float hs = host.getScaleX() == 0 ? 1 : host.getScaleX(), vs = host.getScaleY() == 0 ? 1 : host.getScaleY();
            m.postScale(1f / hs, 1f / vs);
        }

        /** A live channel can be anything: Crystal stays dark enough for a bright one. */
        private static final float CHANNEL = 0.75f;
        /** A service's own backdrop isn't Home's picture, so it can't be measured: bright, under that page's shading. */
        private static final float ELSEWHERE = 0.5f;
        private float lightBehind = 0.2f;

        /** How bright the picture is behind this surface, with Home's shading: 0 black to 1 white. */
        private float lightBehind() {
            if (!homeBehind(host.getContext())) return ELSEWHERE;
            if (measuredAt == seen && measuredX == loc[0] && measuredY == loc[1]) return lightBehind;
            Bitmap b = Glass.latestBlurred();
            if (b == null || b.isRecycled()) return lightBehind;
            measuredAt = seen;
            measuredX = loc[0];
            measuredY = loc[1];
            int x0 = Math.max(0, Math.min(Glass.BW - 1, loc[0] * Glass.BW / U.W)), y0 = Math.max(0, Math.min(Glass.BH - 1, loc[1] * Glass.BH / U.H));
            int x1 = Math.max(x0 + 1, Math.min(Glass.BW, (loc[0] + w) * Glass.BW / U.W)), y1 = Math.max(y0 + 1, Math.min(Glass.BH, (loc[1] + h) * Glass.BH / U.H));
            int[] p = new int[(x1 - x0) * (y1 - y0)];
            b.getPixels(p, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0);
            float sum = 0;
            for (int i = 0; i < p.length; i++) {
                int px = x0 + i % (x1 - x0), py = y0 + i / (x1 - x0);
                float l = luma(p[i] >> 16 & 255, p[i] >> 8 & 255, p[i] & 255);
                if (look != PANEL && look != RIM) { // a panel lies over a copy without the shading
                    shadeAt(shade, px, py, Glass.BW, Glass.BH, one);
                    l = l * (1f - one[0]) + luma(one[1], one[2], one[3]);
                }
                sum += l;
            }
            lightBehind = sum / p.length * shown + CHANNEL * (1f - shown);
            return lightBehind;
        }

        private void stroke(Canvas c, float width, Shader s, int color) {
            float half = width / 2f;
            line.setStrokeWidth(width);
            line.setShader(s);
            line.setColor(color);
            box.inset(half, half);
            c.drawRoundRect(box, Math.max(0, r - half), Math.max(0, r - half), line);
            box.inset(-half, -half);
        }

        /** Cards that cut their content to their own shape (Details, Search) ask here; no shadow of Android's own. */
        @Override public void getOutline(Outline o) {
            o.setRoundRect(getBounds(), Math.min(radius, Math.min(getBounds().width(), getBounds().height()) / 2f));
            o.setAlpha(0f);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Whether Home's picture is what lies behind this screen's panels (not a channel, or a service's own backdrop). */
    private static boolean homeBehind(Context c) {
        for (int i = 0; c != null && i < 8; i++) {
            if (c instanceof HomeActivity || c instanceof AllAppsActivity || c instanceof RecentsActivity || c instanceof GuideActivity || c instanceof ServiceActivity || c instanceof SportsHubActivity) return true;
            if (c instanceof SettingsActivity) return HomeActivity.onScreen();
            if (c instanceof android.app.Activity || !(c instanceof android.content.ContextWrapper)) return false;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return false;
    }
}
