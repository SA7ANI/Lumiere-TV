package com.lumiere.tv;

import android.app.Activity;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Liquid Glass dropdown sheet showing active Android TV notifications (via {@link TvNotifications}).
 */
final class NotificationsSheet {
    interface Host {
        void onNotificationsChanged();
        void onNotificationsClosed();
    }

    private final Activity act;
    private final FrameLayout root;
    private final Host host;
    private FrameLayout scrim, sheet;
    private LinearLayout listCol;
    private TextView clearBtn, hintTv;
    private View returnFocus;
    private boolean open;

    NotificationsSheet(Activity act, FrameLayout root, Host host) {
        this.act = act;
        this.root = root;
        this.host = host;
    }

    boolean isOpen() { return open; }

    void show() {
        if (open) return;
        returnFocus = act.getCurrentFocus();
        open = true;

        scrim = new FrameLayout(act) {
            @Override public View focusSearch(View focused, int direction) {
                View next = android.view.FocusFinder.getInstance().findNextFocus(this, focused, direction);
                return next != null ? next : focused;
            }
        };
        scrim.setBackgroundColor(0x8A050810);
        scrim.setClipChildren(false);
        scrim.setClipToPadding(false);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(v -> hide());

        sheet = new FrameLayout(act);
        final View glassBg = new View(act);
        glassBg.setBackground(Finish.dock(glassBg, V.dpf(20), new Glass.Panel(glassBg, V.dp(20) / U.k, 0x780C1018, 210)));
        if (Finish.kind == Finish.LIQUID_GLASS && android.os.Build.VERSION.SDK_INT >= 33) glassBg.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        sheet.addView(glassBg, new FrameLayout.LayoutParams(0, 0));
        sheet.setElevation(0f);
        sheet.setClipChildren(true);
        sheet.setClipToPadding(true);

        LinearLayout col = U.col(act);
        col.setPadding(V.dp(11), V.dp(11), V.dp(11), V.dp(11));
        col.setClipChildren(true);
        col.setClipToPadding(true);

        // Header row
        LinearLayout header = U.row(act);
        header.setGravity(Gravity.CENTER_VERTICAL);
        Icon bell = new Icon(act, Icon.BELL);
        bell.setColor(0xFF60A5FA);
        header.addView(bell, new LinearLayout.LayoutParams(V.dp(14), V.dp(14)));

        TextView title = V.text(act, Tr.s(R.string.notif_title), 12f, 700, V.TEXT);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        tp.leftMargin = V.dp(7);
        header.addView(title, tp);

        clearBtn = V.text(act, Tr.s(R.string.notif_clear_all), 9.5f, 600, U.alpha(V.TEXT, 0.88f));
        clearBtn.setPadding(V.dp(9), V.dp(4), V.dp(9), V.dp(4));
        clearBtn.setFocusable(true);
        clearBtn.setFocusableInTouchMode(true);
        clearBtn.setBackground(V.shape(0x28FFFFFF, 11, 0x28FFFFFF));
        clearBtn.setOnFocusChangeListener((v, has) -> clearBtn.setBackground(
                V.shape(has ? 0x48FFFFFF : 0x28FFFFFF, 11, has ? 0xB8FFFFFF : 0x28FFFFFF)));
        clearBtn.setOnClickListener(v -> {
            TvNotifications.clearAll(act);
            refresh();
            host.onNotificationsChanged();
        });
        header.addView(clearBtn);
        col.addView(header, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        ScrollView scroll = new ScrollView(act) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int edge = V.px(V.edge(act));
                int top = V.px(26 + (V.edge(act) - 48) / 2) + V.dp(40);
                int maxH = Math.max(V.dp(240), act.getResources().getDisplayMetrics().heightPixels - top - V.dp(32));
                int maxScrollH = Math.max(V.dp(120), maxH - V.dp(88));
                int hMode = MeasureSpec.getMode(heightMeasureSpec);
                int hSize = MeasureSpec.getSize(heightMeasureSpec);
                if (hMode != MeasureSpec.UNSPECIFIED) maxScrollH = Math.min(maxScrollH, hSize);
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxScrollH, MeasureSpec.AT_MOST));
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        listCol = U.col(act);
        listCol.setClipChildren(false);
        listCol.setClipToPadding(false);
        listCol.setPadding(V.dp(3), V.dp(2), V.dp(3), V.dp(2));
        scroll.addView(listCol, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        scp.topMargin = V.dp(8);
        col.addView(scroll, scp);

        hintTv = V.text(act, Tr.s(R.string.notif_hint), 10.2f, 500, U.alpha(V.TEXT, 0.68f));
        hintTv.setGravity(Gravity.CENTER);
        hintTv.setMaxLines(1);
        hintTv.setEllipsize(TextUtils.TruncateAt.END);
        hintTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams htp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        htp.topMargin = V.dp(6);
        col.addView(hintTv, htp);

        sheet.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        col.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int nw = r - l, nh = b - t;
            android.view.ViewGroup.LayoutParams lp = glassBg.getLayoutParams();
            if (lp.width != nw || lp.height != nh) {
                lp.width = nw;
                lp.height = nh;
                glassBg.setLayoutParams(lp);
            }
        });

        int edge = V.px(V.edge(act));
        int top = V.px(26 + (V.edge(act) - 48) / 2) + V.dp(40);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(V.dp(280), U.WRAP, Gravity.TOP | Gravity.END);
        sp.setMargins(0, top, edge, 0);
        scrim.addView(sheet, sp);
        root.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        refresh();

        if (V.reducedMotion(act)) {
            scrim.setAlpha(1f);
            sheet.setAlpha(1f);
            sheet.setTranslationY(0f);
        } else {
            sheet.setAlpha(0f);
            sheet.setTranslationY(-V.dpf(12));
            scrim.animate().alpha(1f).setDuration(160).setInterpolator(V.EASE_OUT).start();
            sheet.animate().alpha(1f).translationY(0f).setDuration(190).setInterpolator(V.EASE_OUT).start();
        }
    }

    void refreshIfOpen() {
        if (open) refresh();
    }

    void refresh() {
        if (listCol == null) return;
        listCol.removeAllViews();

        if (!TvNotifications.hasAccess(act)) {
            clearBtn.setVisibility(View.GONE);
            if (hintTv != null) hintTv.setVisibility(View.GONE);
            addInfoCard(Tr.s(R.string.notif_access_title), Tr.s(R.string.notif_access_sub),
                    Tr.s(R.string.notif_grant_access), () -> {
                        hide();
                        TvNotifications.openAccessSettings(act);
                    },
                    TvNotifications.hasSystemPanel(act) ? Tr.s(R.string.notif_open_system) : null,
                    () -> {
                        hide();
                        TvNotifications.openSystemPanel(act);
                    });
            focusFirst();
            return;
        }

        List<TvNotifications.Entry> entries = TvNotifications.list(act);
        clearBtn.setVisibility(entries.isEmpty() ? View.GONE : View.VISIBLE);
        if (hintTv != null) hintTv.setVisibility(entries.isEmpty() ? View.GONE : View.VISIBLE);

        if (entries.isEmpty()) {
            addInfoCard(Tr.s(R.string.notif_empty), Tr.s(R.string.notif_empty_sub),
                    TvNotifications.hasSystemPanel(act) ? Tr.s(R.string.notif_open_system) : null,
                    () -> {
                        hide();
                        TvNotifications.openSystemPanel(act);
                    }, null, null);
            focusFirst();
            return;
        }

        for (int i = 0; i < entries.size(); i++) {
            TvNotifications.Entry e = entries.get(i);
            View card = notifCard(e);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            if (i > 0) lp.topMargin = V.dp(7);
            listCol.addView(card, lp);
        }
        focusFirst();
    }

    private void focusFirst() {
        if (listCol == null) return;
        listCol.post(() -> {
            for (int i = 0; i < listCol.getChildCount(); i++) {
                View v = listCol.getChildAt(i);
                if (v.isFocusable() && v.requestFocus()) return;
                if (v instanceof android.view.ViewGroup) {
                    View inner = ((android.view.ViewGroup) v).focusSearch(null, View.FOCUS_DOWN);
                    if (inner != null && inner.requestFocus()) return;
                }
            }
            if (clearBtn != null && clearBtn.getVisibility() == View.VISIBLE) clearBtn.requestFocus();
        });
    }

    private void addInfoCard(String heading, String body, String btn1, Runnable act1, String btn2, Runnable act2) {
        LinearLayout card = U.col(act);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        card.setPadding(V.dp(12), V.dp(12), V.dp(12), V.dp(12));
        card.setBackground(Finish.card(card, V.dpf(16), false, Glass.frosted(card, V.dpf(16), false, V.shape(0x28000000, 16, 0x26FFFFFF))));

        TextView h = V.text(act, heading, 12f, 700, V.TEXT);
        card.addView(h);

        TextView b = V.text(act, body, 10.8f, 400, U.alpha(V.TEXT, 0.72f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        bp.topMargin = V.dp(3);
        card.addView(b, bp);

        if (!TextUtils.isEmpty(btn1)) {
            LinearLayout btns = U.row(act);
            btns.setClipChildren(false);
            btns.setClipToPadding(false);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            rlp.topMargin = V.dp(8);
            btns.addView(actionPill(btn1, act1));
            if (!TextUtils.isEmpty(btn2)) {
                View p2 = actionPill(btn2, act2);
                LinearLayout.LayoutParams p2lp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
                p2lp.leftMargin = V.dp(6);
                btns.addView(p2, p2lp);
            }
            card.addView(btns, rlp);
        } else {
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
        }
        listCol.addView(card, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
    }

    private View actionPill(String label, Runnable onClick) {
        TextView tv = V.text(act, label, 10.8f, 600, V.TEXT);
        tv.setPadding(V.dp(11), V.dp(5), V.dp(11), V.dp(5));
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        final android.graphics.drawable.Drawable idleBg = Finish.onPicture(tv, V.dpf(13), false, Glass.frosted(tv, V.dpf(13), false, V.shape(0x30FFFFFF, 13, 0x38FFFFFF)));
        final android.graphics.drawable.Drawable focBg = Finish.onPicture(tv, V.dpf(13), true, Glass.frosted(tv, V.dpf(13), true, V.shape(0x52FFFFFF, 13, 0xC8FFFFFF)));
        tv.setBackground(idleBg);
        tv.setOnFocusChangeListener((v, has) -> {
            tv.setBackground(has ? focBg : idleBg);
            tv.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(V.reducedMotion(act) ? 0 : V.FOCUS_MS).start();
        });
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private View notifCard(TvNotifications.Entry e) {
        LinearLayout row = U.row(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(V.dp(11), V.dp(9), V.dp(9), V.dp(9));
        final android.graphics.drawable.Drawable idleBg = Finish.card(row, V.dpf(15), false, Glass.frosted(row, V.dpf(15), false, V.shape(0x2A000000, 15, 0x24FFFFFF)));
        final android.graphics.drawable.Drawable focBg = Finish.card(row, V.dpf(15), true, Glass.frosted(row, V.dpf(15), true, V.shape(0x44000000, 15, 0xB8FFFFFF)));
        row.setBackground(idleBg);

        LinearLayout main = U.col(act);
        main.setFocusable(true);
        main.setFocusableInTouchMode(true);
        main.setContentDescription(e.appName + ": " + e.title + ", " + Tr.s(R.string.notif_dismiss));

        LinearLayout meta = U.row(act);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView appTv = V.text(act, e.appName, 10f, 600, 0xFF93C5FD);
        appTv.setMaxLines(1);
        appTv.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(appTv, new LinearLayout.LayoutParams(0, U.WRAP, 1f));

        TextView timeTv = V.text(act, TvNotifications.relativeTime(e.postTime), 9.5f, 500, U.alpha(V.TEXT, 0.55f));
        meta.addView(timeTv);
        main.addView(meta, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        TextView titleTv = V.text(act, e.title, 11.5f, 700, V.TEXT);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        tlp.topMargin = V.dp(2);
        main.addView(titleTv, tlp);

        if (!TextUtils.isEmpty(e.text)) {
            TextView bodyTv = V.text(act, e.text, 10.2f, 400, U.alpha(V.TEXT, 0.72f));
            bodyTv.setMaxLines(2);
            bodyTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            blp.topMargin = V.dp(2);
            main.addView(bodyTv, blp);
        }

        main.setOnFocusChangeListener((v, has) -> {
            row.setBackground(has ? focBg : idleBg);
            row.animate().scaleX(has ? 1.02f : 1f).scaleY(has ? 1.02f : 1f).setDuration(V.reducedMotion(act) ? 0 : V.FOCUS_MS).start();
        });
        main.setOnClickListener(v -> {
            hide();
            TvNotifications.open(act, e);
            host.onNotificationsChanged();
        });
        main.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                slideDismiss(row, e);
                return true;
            }
            return false;
        });
        row.addView(main, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        return row;
    }

    private void slideDismiss(View row, TvNotifications.Entry e) {
        Runnable done = () -> {
            if (!open) return;
            TvNotifications.dismiss(act, e);
            refresh();
            host.onNotificationsChanged();
        };
        if (V.reducedMotion(act)) {
            done.run();
        } else {
            row.animate().translationX(V.dpf(140)).alpha(0f).setDuration(160).withEndAction(done).start();
        }
    }

    boolean handleBack() {
        if (!open) return false;
        hide();
        return true;
    }

    void hide() {
        if (!open) return;
        open = false;
        final FrameLayout s = scrim;
        scrim = null;
        sheet = null;
        listCol = null;
        clearBtn = null;
        hintTv = null;
        if (s != null) {
            s.animate().alpha(0f).setDuration(140).withEndAction(() -> root.removeView(s)).start();
        }
        if (returnFocus != null) returnFocus.post(returnFocus::requestFocus);
        host.onNotificationsClosed();
    }
}
