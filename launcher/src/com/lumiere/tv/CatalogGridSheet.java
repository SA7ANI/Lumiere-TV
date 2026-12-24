package com.lumiere.tv;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.FocusFinder;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Full-screen Liquid Glass grid view opened from a "See all" tile at the end of a catalog or
 * streaming-platform row, so users can browse all items in a clean multi-column poster grid.
 */
final class CatalogGridSheet {
    interface AppendCb {
        void onItems(List<Nuvio.Item> more);
    }

    interface MoreLoader {
        void load(AppendCb cb);
    }

    private static final int POSTER_COLS = 6, BANNER_COLS = 4;
    private static final float EDGE = 48f;

    private final Activity host;
    private final FrameLayout parent;
    private final DetailsSheet details;
    private final GlassMenu glassMenu;

    private FrameLayout overlay;
    private TextView titleView, subView, styleBtn;
    private LinearLayout rowsBox;
    private ScrollView scroll;
    private View returnFocus;
    private final List<Nuvio.Item> shown = new ArrayList<>();
    private final Set<String> seenKeys = new HashSet<>();
    private int gen;
    private String baseSubtitle = "";

    CatalogGridSheet(Activity host, FrameLayout parent, DetailsSheet details, GlassMenu glassMenu) {
        this.host = host;
        this.parent = parent;
        this.details = details;
        this.glassMenu = glassMenu;
    }

    boolean isOpen() { return overlay != null && overlay.getVisibility() == View.VISIBLE; }

    boolean handleBack() {
        if (!isOpen()) return false;
        close();
        return true;
    }

    void close() {
        gen++;
        if (overlay != null) {
            final FrameLayout o = overlay;
            overlay = null;
            o.animate().alpha(0f).setDuration(150).withEndAction(() -> {
                if (o.getParent() == parent) parent.removeView(o);
            }).start();
        }
        if (returnFocus != null) {
            final View rf = returnFocus;
            returnFocus = null;
            rf.post(rf::requestFocus);
        }
    }

    void show(String title, String subtitle, List<Nuvio.Item> initial, MoreLoader loader, View returnFocus) {
        if (overlay != null && overlay.getParent() == parent) parent.removeView(overlay);
        this.returnFocus = returnFocus;
        this.baseSubtitle = subtitle == null ? "" : subtitle;
        final int myGen = ++gen;
        shown.clear();
        seenKeys.clear();

        overlay = new FrameLayout(host) {
            @Override public View focusSearch(View focused, int direction) {
                View next = FocusFinder.getInstance().findNextFocus(this, focused, direction);
                if (next != null) return next;
                if (direction == View.FOCUS_DOWN && rowsBox != null && rowsBox.getChildCount() >= 2) {
                    View lastRowV = rowsBox.getChildAt(rowsBox.getChildCount() - 1);
                    if (lastRowV instanceof LinearLayout) {
                        LinearLayout lastRow = (LinearLayout) lastRowV;
                        if (lastRow.getChildCount() > 0 && lastRow.getChildAt(lastRow.getChildCount() - 1) instanceof LinearLayout) {
                            LinearLayout lastCol = (LinearLayout) lastRow.getChildAt(lastRow.getChildCount() - 1);
                            if (lastCol.getChildCount() > 0) return lastCol.getChildAt(0);
                        }
                    }
                }
                return focused != null ? focused : super.focusSearch(null, direction);
            }
        };
        overlay.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        overlay.setBackgroundColor(0xEB070A10);
        overlay.setClickable(true);
        overlay.setFocusable(true);
        overlay.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() == KeyEvent.ACTION_UP && code == KeyEvent.KEYCODE_BACK) {
                close();
                return true;
            }
            return false;
        });

        LinearLayout shell = U.col(host);
        shell.setClipChildren(false);
        shell.setClipToPadding(false);
        shell.setPadding(Math.max(0, V.px(EDGE) - V.dp(8)), V.dp(28), Math.max(0, V.px(EDGE) - V.dp(8)), V.dp(24));
        overlay.addView(shell, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        // Header
        LinearLayout head = U.row(host);
        head.setPadding(V.dp(8), 0, V.dp(8), 0);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = U.col(host);
        titleView = V.text(host, title == null ? "" : title, 22, 700, V.TEXT);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(titleView);
        subView = V.text(host, "", 11, 500, U.alpha(V.TEXT, 0.72f));
        subView.setSingleLine(true);
        titles.addView(subView, lp(U.WRAP, U.WRAP, 0, 2, 0, 0));
        head.addView(titles, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        styleBtn = V.text(host, "", 11, 600, V.TEXT);
        styleBtn.setPadding(V.dp(14), V.dp(7), V.dp(14), V.dp(7));
        GradientDrawable sbg = V.shape(0x22FFFFFF, 16, 0);
        sbg.setStroke(Math.max(1, V.dp(1f)), 0x44FFFFFF);
        styleBtn.setBackground(sbg);
        styleBtn.setFocusable(true);
        styleBtn.setOnFocusChangeListener((v, has) -> {
            GradientDrawable g = V.shape(has ? 0x38FFFFFF : 0x22FFFFFF, 16, 0);
            g.setStroke(Math.max(1, V.dp(has ? 1.5f : 1f)), has ? V.FOCUS : 0x44FFFFFF);
            v.setBackground(g);
        });
        styleBtn.setOnClickListener(v -> {
            boolean next = !U.prefs(host).getBoolean(U.P_GRID_BANNER, false);
            U.prefs(host).edit().putBoolean(U.P_GRID_BANNER, next).apply();
            syncStyleBtn();
            rebuildGrid();
        });
        syncStyleBtn();
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        sbp.rightMargin = V.dp(8);
        head.addView(styleBtn, sbp);

        TextView closeBtn = V.text(host, Tr.s(android.R.string.cancel).equals("Cancel") ? "Close" : "Back", 11, 600, V.TEXT);
        closeBtn.setPadding(V.dp(14), V.dp(7), V.dp(14), V.dp(7));
        GradientDrawable cbg = V.shape(0x22FFFFFF, 16, 0);
        cbg.setStroke(Math.max(1, V.dp(1f)), 0x44FFFFFF);
        closeBtn.setBackground(cbg);
        closeBtn.setFocusable(true);
        closeBtn.setOnFocusChangeListener((v, has) -> {
            GradientDrawable g = V.shape(has ? 0x38FFFFFF : 0x22FFFFFF, 16, 0);
            g.setStroke(Math.max(1, V.dp(has ? 1.5f : 1f)), has ? V.FOCUS : 0x44FFFFFF);
            v.setBackground(g);
        });
        closeBtn.setOnClickListener(v -> close());
        head.addView(closeBtn);
        shell.addView(head, lp(U.MATCH, U.WRAP, 0, 0, 0, 14));

        scroll = new ScrollView(host) {
            @Override protected void dispatchDraw(android.graphics.Canvas c) {
                int save = c.save();
                c.clipRect(getScrollX() - V.dp(16), getScrollY(), getScrollX() + getWidth() + V.dp(16), getScrollY() + getHeight());
                super.dispatchDraw(c);
                c.restoreToCount(save);
            }

            @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect r) {
                if (getChildCount() == 0) return 0;
                int max = Math.max(0, getChildAt(0).getHeight() - getHeight());
                int topPad = V.dp(24), botPad = V.dp(32);
                int cur = getScrollY();
                int target = cur;
                if (r.bottom + botPad > cur + getHeight()) target = r.bottom + botPad - getHeight();
                if (r.top - topPad < cur) target = r.top - topPad;
                target = Math.max(0, Math.min(max, target));
                return target - cur;
            }
        };
        scroll.setSmoothScrollingEnabled(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        rowsBox = U.col(host);
        rowsBox.setClipChildren(false);
        rowsBox.setClipToPadding(false);
        rowsBox.setPadding(V.dp(8), V.dp(8), V.dp(8), V.dp(24));
        scroll.addView(rowsBox, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        shell.addView(scroll, new LinearLayout.LayoutParams(U.MATCH, 0, 1f));

        parent.addView(overlay, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        overlay.setAlpha(0f);
        overlay.animate().alpha(1f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();

        appendItems(initial, loader != null);
        if (rowsBox.getChildCount() > 0 && rowsBox.getChildAt(0) instanceof LinearLayout) {
            LinearLayout firstRow = (LinearLayout) rowsBox.getChildAt(0);
            if (firstRow.getChildCount() > 0 && firstRow.getChildAt(0) instanceof LinearLayout) {
                LinearLayout firstCol = (LinearLayout) firstRow.getChildAt(0);
                if (firstCol.getChildCount() > 0) {
                    View firstCard = firstCol.getChildAt(0);
                    firstCard.post(firstCard::requestFocus);
                }
            }
        } else {
            closeBtn.post(closeBtn::requestFocus);
        }

        if (loader != null) {
            loader.load(more -> U.MAIN.post(() -> {
                if (myGen != gen || !isOpen()) return;
                appendItems(more, false);
            }));
        }
    }

    private void appendItems(List<Nuvio.Item> incoming, boolean loadingMore) {
        int added = 0;
        if (incoming != null) {
            for (Nuvio.Item it : incoming) {
                if (it == null) continue;
                String key = itemKey(it);
                if (!seenKeys.add(key)) continue;
                shown.add(it);
                added++;
            }
        }
        if (added > 0) rebuildGrid();
        String countText = Tr.s(R.string.see_all_count, shown.size());
        String fullSub = TextUtils.isEmpty(baseSubtitle) ? countText : baseSubtitle + " \u00b7 " + countText;
        if (loadingMore) fullSub += " \u00b7 " + Tr.s(R.string.see_all_loading);
        subView.setText(fullSub);
    }

    private void syncStyleBtn() {
        if (styleBtn == null) return;
        boolean banner = U.prefs(host).getBoolean(U.P_GRID_BANNER, false);
        styleBtn.setText(banner ? Tr.s(R.string.set_grid_banner) : Tr.s(R.string.set_grid_poster));
    }

    private void rebuildGrid() {
        View cur = host.getCurrentFocus();
        Object tag = cur != null ? cur.getTag() : null;
        rowsBox.removeAllViews();

        boolean banner = U.prefs(host).getBoolean(U.P_GRID_BANNER, false);
        int cols = banner ? BANNER_COLS : POSTER_COLS;
        int pw = banner ? V.dp(189) : V.dp(122);
        int ph = banner ? V.dp(106) : V.dp(183);
        int pad = V.dp(4), gap = V.dp(12);
        LinearLayout row = null;
        for (int i = 0; i < shown.size(); i++) {
            if (i % cols == 0) {
                row = U.row(host);
                row.setClipChildren(false);
                row.setClipToPadding(false);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
                rp.bottomMargin = V.dp(16);
                rowsBox.addView(row, rp);
            }
            final Nuvio.Item it = shown.get(i);
            final String key = itemKey(it);
            final LinearLayout cardCol = makePoster(it, key, pw, ph, pad, banner);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
            cp.rightMargin = (i % cols == cols - 1) ? 0 : gap;
            row.addView(cardCol, cp);
            if (tag != null && tag.equals(key) && cardCol.getChildCount() > 0) {
                View fw = cardCol.getChildAt(0);
                fw.post(fw::requestFocus);
            }
        }
        V.unclipAll(rowsBox);
    }

    private LinearLayout makePoster(final Nuvio.Item it, String key, int pw, int ph, int pad, boolean banner) {
        LinearLayout col = U.col(host);
        col.setClipChildren(false);
        col.setClipToPadding(false);

        final FrameLayout wrap = new FrameLayout(host);
        wrap.setTag(key);
        wrap.setFocusable(true);
        wrap.setFocusableInTouchMode(true);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);

        final FrameLayout card = new FrameLayout(host);
        card.setBackground(V.shape(0xFF161922, 10, 0));
        V.round(card, 10);
        final ImageView iv = new ImageView(host);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(iv, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        final TextView fb = V.text(host, it.title == null ? "" : it.title, 10, 600, U.alpha(V.TEXT, 0.85f));
        fb.setGravity(Gravity.CENTER);
        fb.setMaxLines(3);
        card.addView(fb, U.flp(U.MATCH, U.WRAP, Gravity.CENTER, 6, 0, 6, 0));

        String art = banner
                ? (!TextUtils.isEmpty(it.cardArt()) ? Img.sized(it.cardArt(), "w780") : it.posterTall)
                : (it.posterTall != null ? it.posterTall : it.cardArt());
        Img.load(host, art, pw, b -> {
            if (b != null) {
                iv.setImageBitmap(b);
                fb.setVisibility(View.GONE);
            }
        });
        if (banner) {
            final View scrim = new View(host);
            scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                    new int[] {0xB8060910, 0x44060910, 0x00000000}));
            card.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, Math.round(ph * 0.58f), Gravity.BOTTOM));

            final ImageView logoIv = new ImageView(host);
            logoIv.setScaleType(ImageView.ScaleType.FIT_START);
            logoIv.setAdjustViewBounds(true);
            logoIv.setVisibility(View.GONE);
            FrameLayout.LayoutParams lpLogo = new FrameLayout.LayoutParams(Math.round(pw * 0.56f), Math.round(ph * 0.40f), Gravity.BOTTOM | Gravity.START);
            lpLogo.setMargins(V.dp(10), 0, 0, V.dp(8));
            card.addView(logoIv, lpLogo);

            final TextView fallbackLogo = V.text(host, it.title == null ? "" : it.title, 13f, 800, 0xF5FFFFFF);
            fallbackLogo.setMaxLines(2);
            fallbackLogo.setEllipsize(TextUtils.TruncateAt.END);
            fallbackLogo.setLetterSpacing(-0.01f);
            fallbackLogo.setShadowLayer(V.dpf(6), 0, V.dpf(1.5f), 0xE6000000);
            fallbackLogo.setVisibility(View.GONE);
            FrameLayout.LayoutParams lpFb = new FrameLayout.LayoutParams(Math.round(pw * 0.72f), U.WRAP, Gravity.BOTTOM | Gravity.START);
            lpFb.setMargins(V.dp(10), 0, V.dp(10), V.dp(8));
            card.addView(fallbackLogo, lpFb);

            final int logoW = Math.round(pw * 0.56f);
            final Img.Cb logoCb = bm -> {
                if (!key.equals(wrap.getTag())) return;
                if (bm != null) {
                    logoIv.setImageBitmap(bm);
                    logoIv.setVisibility(View.VISIBLE);
                    fallbackLogo.setVisibility(View.GONE);
                } else {
                    fallbackLogo.setVisibility(View.VISIBLE);
                }
            };
            if (it.tmdbId > 0) {
                final android.content.Context app = host.getApplicationContext();
                U.IO.execute(() -> {
                    final String labeled = Streaming.tmdbLabeledBackdrop(app, it);
                    if (labeled != null) {
                        U.MAIN.post(() -> {
                            if (!key.equals(wrap.getTag())) return;
                            Img.load(host, labeled, pw, bm -> {
                                if (!key.equals(wrap.getTag())) return;
                                if (bm != null) {
                                    iv.setImageBitmap(bm);
                                    fb.setVisibility(View.GONE);
                                    scrim.setVisibility(View.GONE);
                                    logoIv.setVisibility(View.GONE);
                                    fallbackLogo.setVisibility(View.GONE);
                                }
                            });
                        });
                        return;
                    }
                    String l = !TextUtils.isEmpty(it.logo) ? it.logo : Streaming.tmdbLogo(app, it);
                    U.MAIN.post(() -> {
                        if (!key.equals(wrap.getTag())) return;
                        if (l != null) {
                            it.logo = l;
                            Img.load(host, Img.sized(l, "w300"), logoW, logoCb);
                        } else {
                            fallbackLogo.setVisibility(View.VISIBLE);
                        }
                    });
                });
            } else if (!TextUtils.isEmpty(it.logo)) {
                Img.load(host, Img.sized(it.logo, "w300"), logoW, logoCb);
            } else {
                fallbackLogo.setVisibility(View.VISIBLE);
            }
        }
        wrap.addView(card, new FrameLayout.LayoutParams(pw, ph, Gravity.CENTER));

        final View ring = new View(host);
        GradientDrawable rg = V.shape(0, 13, 0);
        rg.setStroke(V.dp(1.8f), V.FOCUS);
        ring.setBackground(rg);
        ring.setAlpha(0f);
        wrap.addView(ring, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        final TextView cap = V.text(host, it.title == null ? "" : it.title, 10, 600, V.TEXT);
        cap.setSingleLine(true);
        cap.setEllipsize(TextUtils.TruncateAt.END);
        cap.setAlpha(0.84f);

        wrap.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(V.FOCUS_MS)
                    .setInterpolator(new DecelerateInterpolator()).start();
            ring.animate().alpha(has ? 1f : 0f).setDuration(V.FOCUS_MS).start();
            cap.animate().alpha(has ? 1f : 0.84f).setDuration(140).start();
        });
        wrap.setOnClickListener(v -> details.show(it));
        wrap.setOnLongClickListener(v -> {
            final boolean saved = Watchlist.contains(host, it);
            final List<String> players = U.installedPlayerPkgs(host);
            final String openLbl = Tr.s(R.string.open_in, U.playerLabel(host, U.playerPkg(host)));
            final boolean multi = players.size() > 1;
            String[] opts = multi
                    ? new String[] {Tr.s(R.string.details), openLbl, Tr.s(R.string.open_with), saved ? Tr.s(R.string.wl_remove) : Tr.s(R.string.wl_add)}
                    : new String[] {Tr.s(R.string.details), openLbl, saved ? Tr.s(R.string.wl_remove) : Tr.s(R.string.wl_add)};
            glassMenu.show(it.title, opts, which -> {
                if (which == 0) details.show(it);
                else if (which == 1) Streaming.open(host, it);
                else if (multi && which == 2) {
                    String[] pLabels = new String[players.size()];
                    for (int pi = 0; pi < players.size(); pi++) pLabels[pi] = U.playerLabel(host, players.get(pi));
                    glassMenu.show(Tr.s(R.string.open_with), pLabels, pi -> Streaming.openIn(host, it, players.get(pi)));
                } else if (saved) {
                    Watchlist.remove(host, it, null);
                } else {
                    Watchlist.add(host, it, null);
                }
            });
            return true;
        });

        col.addView(wrap, new LinearLayout.LayoutParams(pw + pad * 2, ph + pad * 2));
        col.addView(cap, lp(pw + pad * 2, U.WRAP, 2, 4, 2, 0));
        return col;
    }

    private static String itemKey(Nuvio.Item it) {
        if (it.tmdbId > 0) return (it.type == null ? "" : it.type) + ":" + it.tmdbId;
        if (!TextUtils.isEmpty(it.imdbId)) return it.imdbId;
        return (it.type == null ? "" : it.type) + ":" + (it.title == null ? "" : it.title);
    }

    private static LinearLayout.LayoutParams lp(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(V.dp(l), V.dp(t), V.dp(r), V.dp(b));
        return p;
    }
}
