package com.lumiere.tv;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Customizable Bento Control Center dropdown: tvOS-style Edit mode (jiggling tiles with '-' remove
 * badge and corner resize handle, tap OK to grab and move live with D-pad arrows, hold OK for
 * Resize/Hide menu, + Add, and Reset).
 */
final class ControlCenterSheet {
    interface Host {
        void openSleepMenu();
        void enterAmbient();
        void toggleEvening();
        void openLumiereSettings();
        void openNotifications();
        void onRamChanged();
        void onRamBoosted();
        void onControlCenterClosed();
    }

    private static final String PREF_LAYOUT = "cc_tiles_v1";
    private static final String[] DEFAULT_SPECS = {
            "power|2x2", "wifi|2x1", "evening|2x1", "recents|2x1", "sleep|2x1",
            "boost|1x1", "ambient|1x1", "bluetooth|1x1", "settings|1x1"
    };

    private static final String[] ALL_IDS = {
            "power", "wifi", "evening", "recents", "sleep",
            "notifications", "display_sound", "accessibility",
            "boost", "ambient", "bluetooth", "settings"
    };

    private static final int SZ_1X1 = 0;
    private static final int SZ_2X1 = 1;
    private static final int SZ_2X2 = 2;

    private static final class TileSpec {
        final String id;
        int size;
        TileSpec(String id, int size) {
            this.id = id;
            this.size = size;
        }
    }

    private final Activity act;
    private final FrameLayout root;
    private final Host host;
    private FrameLayout scrim, sheet;
    private LinearLayout gridCol, footerRow;
    private View returnFocus;
    private boolean open;
    private boolean editMode;
    private boolean addPickerOpen;
    private int movingIdx = -1;
    private int menuIdx = -1;
    private int focusIdx = -1;
    private int[] gridX = new int[0], gridY = new int[0], gridW = new int[0], gridH = new int[0];
    private final List<ObjectAnimator> jiggles = new ArrayList<>();

    private TextView ramSub, eveningSub, focusHint, editGuideTv;
    private View ramFillBar;

    ControlCenterSheet(Activity act, FrameLayout root, Host host) {
        this.act = act;
        this.root = root;
        this.host = host;
    }

    boolean isOpen() { return open; }

    void show() {
        if (open) return;
        returnFocus = act.getCurrentFocus();
        open = true;
        editMode = false;
        addPickerOpen = false;
        movingIdx = -1;
        menuIdx = -1;
        focusIdx = 0;

        scrim = new FrameLayout(act) {
            @Override public View focusSearch(View focused, int direction) {
                View next = android.view.FocusFinder.getInstance().findNextFocus(this, focused, direction);
                return next != null ? next : focused;
            }
        };
        scrim.setBackgroundColor(0xC2050810);
        scrim.setClipChildren(false);
        scrim.setClipToPadding(false);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(v -> hide());

        sheet = new FrameLayout(act);
        final View glassBg = new View(act);
        sheet.setElevation(0f);
        sheet.setClipChildren(false);
        sheet.setClipToPadding(false);

        LinearLayout col = U.col(act);
        col.setPadding(V.dp(8), V.dp(8), V.dp(8), V.dp(8));
        col.setClipChildren(false);
        col.setClipToPadding(false);

        gridCol = U.col(act);
        gridCol.setClipChildren(false);
        gridCol.setClipToPadding(false);
        col.addView(gridCol, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));

        footerRow = U.row(act);
        footerRow.setGravity(Gravity.CENTER_VERTICAL);
        footerRow.setClipChildren(false);
        footerRow.setClipToPadding(false);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        flp.topMargin = V.dp(5);
        col.addView(footerRow, flp);

        editGuideTv = V.text(act, "", 9.2f, 500, U.alpha(V.TEXT, 0.68f));
        editGuideTv.setGravity(Gravity.CENTER);
        editGuideTv.setMaxLines(1);
        editGuideTv.setEllipsize(TextUtils.TruncateAt.END);
        editGuideTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
        glp.topMargin = V.dp(4);
        col.addView(editGuideTv, glp);

        sheet.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.WRAP));
        col.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int nw = r - l, nh = b - t;
            android.view.ViewGroup.LayoutParams lp = glassBg.getLayoutParams();
            if (lp != null && (lp.width != nw || lp.height != nh)) {
                lp.width = nw;
                lp.height = nh;
                glassBg.setLayoutParams(lp);
            }
        });

        focusHint = V.text(act, "", 11f, 700, U.alpha(V.TEXT, 0.88f));
        focusHint.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        focusHint.setMaxLines(1);
        focusHint.setEllipsize(TextUtils.TruncateAt.END);
        focusHint.setPadding(0, 0, V.dp(8), 0);
        focusHint.setAlpha(0f);

        int edge = V.px(V.edge(act));
        int top = V.px(26 + (V.edge(act) - 48) / 2) + V.dp(36);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(V.dp(268), U.WRAP, Gravity.TOP | Gravity.END);
        sp.setMargins(0, top, Math.max(0, edge - V.dp(8)), 0);
        scrim.addView(sheet, sp);
        root.addView(scrim, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        rebuildContent(true);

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
        host.onRamChanged();
    }

    boolean handleBack() {
        if (!open) return false;
        if (addPickerOpen) {
            addPickerOpen = false;
            rebuildContent(true);
            return true;
        }
        if (menuIdx >= 0) {
            focusIdx = menuIdx;
            menuIdx = -1;
            rebuildContent(true);
            return true;
        }
        if (movingIdx >= 0) {
            focusIdx = movingIdx;
            movingIdx = -1;
            rebuildContent(true);
            return true;
        }
        if (editMode) {
            editMode = false;
            focusIdx = 0;
            rebuildContent(true);
            return true;
        }
        hide();
        return true;
    }

    void hide() {
        if (!open) return;
        open = false;
        editMode = false;
        addPickerOpen = false;
        movingIdx = -1;
        menuIdx = -1;
        stopJiggles();
        final FrameLayout s = scrim;
        scrim = null;
        sheet = null;
        gridCol = null;
        footerRow = null;
        focusHint = null;
        ramFillBar = null;
        ramSub = null;
        eveningSub = null;
        if (s != null) {
            s.animate().alpha(0f).setDuration(140).withEndAction(() -> root.removeView(s)).start();
        }
        if (returnFocus != null) returnFocus.post(returnFocus::requestFocus);
        host.onControlCenterClosed();
    }

    private void stopJiggles() {
        for (ObjectAnimator a : jiggles) a.cancel();
        jiggles.clear();
    }

    private void rebuildContent(boolean restoreFocus) {
        if (gridCol == null || footerRow == null) return;
        stopJiggles();
        gridCol.removeAllViews();
        footerRow.removeAllViews();
        ramSub = null;
        ramFillBar = null;
        eveningSub = null;

        List<TileSpec> specs = loadSpecs();
        if (movingIdx >= specs.size()) movingIdx = -1;
        if (menuIdx >= specs.size()) menuIdx = -1;
        if (focusIdx >= specs.size()) focusIdx = Math.max(0, specs.size() - 1);

        if (addPickerOpen) {
            buildAddPicker(specs);
            buildFooter();
            if (restoreFocus) gridCol.post(() -> focusFirstIn(gridCol));
            return;
        }

        final View[] tileViews = new View[specs.size()];
        gridX = new int[specs.size()];
        gridY = new int[specs.size()];
        gridW = new int[specs.size()];
        gridH = new int[specs.size()];
        int i = 0;
        int curY = 0;
        boolean firstRow = true;
        while (i < specs.size()) {
            TileSpec cur = specs.get(i);
            if (!firstRow) {
                View gap = new View(act);
                gridCol.addView(gap, new LinearLayout.LayoutParams(1, V.dp(8)));
            }
            firstRow = false;

            if (cur.size == SZ_2X2 && i + 2 < specs.size()
                    && specs.get(i + 1).size == SZ_2X1 && specs.get(i + 2).size == SZ_2X1) {
                LinearLayout row = U.row(act);
                row.setClipChildren(false);
                row.setClipToPadding(false);

                gridX[i] = 0; gridY[i] = curY; gridW[i] = 2; gridH[i] = 2;
                View left = buildTile(specs, i, SZ_2X2);
                tileViews[i] = left;
                row.addView(left, new LinearLayout.LayoutParams(0, V.dp(122), 2f));

                LinearLayout rightStack = U.col(act);
                rightStack.setClipChildren(false);
                rightStack.setClipToPadding(false);
                gridX[i + 1] = 2; gridY[i + 1] = curY; gridW[i + 1] = 2; gridH[i + 1] = 1;
                View topRight = buildTile(specs, i + 1, SZ_2X1);
                tileViews[i + 1] = topRight;
                rightStack.addView(topRight, new LinearLayout.LayoutParams(U.MATCH, V.dp(57)));
                gridX[i + 2] = 2; gridY[i + 2] = curY + 1; gridW[i + 2] = 2; gridH[i + 2] = 1;
                View botRight = buildTile(specs, i + 2, SZ_2X1);
                tileViews[i + 2] = botRight;
                LinearLayout.LayoutParams brp = new LinearLayout.LayoutParams(U.MATCH, V.dp(57));
                brp.topMargin = V.dp(8);
                rightStack.addView(botRight, brp);

                LinearLayout.LayoutParams rsp = new LinearLayout.LayoutParams(0, V.dp(122), 2f);
                rsp.leftMargin = V.dp(8);
                row.addView(rightStack, rsp);
                gridCol.addView(row, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
                curY += 2;
                i += 3;
                continue;
            }

            // Symmetric Bento pair: 2x1 on left, 2x2 on right, 2x1 stacked under first 2x1
            if (cur.size == SZ_2X1 && i + 2 < specs.size()
                    && specs.get(i + 1).size == SZ_2X2 && specs.get(i + 2).size == SZ_2X1) {
                LinearLayout row = U.row(act);
                row.setClipChildren(false);
                row.setClipToPadding(false);

                LinearLayout leftStack = U.col(act);
                leftStack.setClipChildren(false);
                leftStack.setClipToPadding(false);
                gridX[i] = 0; gridY[i] = curY; gridW[i] = 2; gridH[i] = 1;
                View topLeft = buildTile(specs, i, SZ_2X1);
                tileViews[i] = topLeft;
                leftStack.addView(topLeft, new LinearLayout.LayoutParams(U.MATCH, V.dp(57)));
                gridX[i + 2] = 0; gridY[i + 2] = curY + 1; gridW[i + 2] = 2; gridH[i + 2] = 1;
                View botLeft = buildTile(specs, i + 2, SZ_2X1);
                tileViews[i + 2] = botLeft;
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(U.MATCH, V.dp(57));
                blp.topMargin = V.dp(8);
                leftStack.addView(botLeft, blp);
                row.addView(leftStack, new LinearLayout.LayoutParams(0, V.dp(122), 2f));

                gridX[i + 1] = 2; gridY[i + 1] = curY; gridW[i + 1] = 2; gridH[i + 1] = 2;
                View right = buildTile(specs, i + 1, SZ_2X2);
                tileViews[i + 1] = right;
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, V.dp(122), 2f);
                rp.leftMargin = V.dp(8);
                row.addView(right, rp);

                gridCol.addView(row, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
                curY += 2;
                i += 3;
                continue;
            }

            // Symmetric Bento pair: two stacked 2x1 on left + 2x2 on right
            if (cur.size == SZ_2X1 && i + 2 < specs.size()
                    && specs.get(i + 1).size == SZ_2X1 && specs.get(i + 2).size == SZ_2X2) {
                LinearLayout row = U.row(act);
                row.setClipChildren(false);
                row.setClipToPadding(false);

                LinearLayout leftStack = U.col(act);
                leftStack.setClipChildren(false);
                leftStack.setClipToPadding(false);
                gridX[i] = 0; gridY[i] = curY; gridW[i] = 2; gridH[i] = 1;
                View topLeft = buildTile(specs, i, SZ_2X1);
                tileViews[i] = topLeft;
                leftStack.addView(topLeft, new LinearLayout.LayoutParams(U.MATCH, V.dp(57)));
                gridX[i + 1] = 0; gridY[i + 1] = curY + 1; gridW[i + 1] = 2; gridH[i + 1] = 1;
                View botLeft = buildTile(specs, i + 1, SZ_2X1);
                tileViews[i + 1] = botLeft;
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(U.MATCH, V.dp(57));
                blp.topMargin = V.dp(8);
                leftStack.addView(botLeft, blp);
                row.addView(leftStack, new LinearLayout.LayoutParams(0, V.dp(122), 2f));

                gridX[i + 2] = 2; gridY[i + 2] = curY; gridW[i + 2] = 2; gridH[i + 2] = 2;
                View right = buildTile(specs, i + 2, SZ_2X2);
                tileViews[i + 2] = right;
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, V.dp(122), 2f);
                rp.leftMargin = V.dp(8);
                row.addView(right, rp);

                gridCol.addView(row, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
                curY += 2;
                i += 3;
                continue;
            }

            LinearLayout row = U.row(act);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            int colsUsed = 0;
            int rowH = cur.size == SZ_2X2 ? V.dp(122) : V.dp(57);
            int rowUnits = cur.size == SZ_2X2 ? 2 : 1;
            int rowStart = i;
            while (i < specs.size()) {
                TileSpec t = specs.get(i);
                int span = t.size == SZ_1X1 ? 1 : 2;
                if (colsUsed > 0 && colsUsed + span > 4) break;
                if (t.size == SZ_2X2) { rowH = V.dp(122); rowUnits = 2; }
                else if (t.size == SZ_2X1 && rowUnits == 1) rowH = V.dp(57);
                gridX[i] = colsUsed; gridY[i] = curY; gridW[i] = span; gridH[i] = t.size == SZ_2X2 ? 2 : 1;
                View tv = buildTile(specs, i, t.size);
                tileViews[i] = tv;
                int tileH = t.size == SZ_2X2 ? V.dp(122) : V.dp(57);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, tileH, span);
                if (colsUsed > 0) tp.leftMargin = V.dp(8);
                row.addView(tv, tp);
                colsUsed += span;
                i++;
                if (colsUsed == 4) break;
            }
            for (int k = rowStart; k < i; k++) {
                if (gridH[k] < rowUnits) gridH[k] = rowUnits;
            }
            if (colsUsed < 4) {
                View spacer = new View(act);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 4 - colsUsed);
                sp.leftMargin = V.dp(10);
                row.addView(spacer, sp);
            }
            gridCol.addView(row, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
            curY += rowUnits;
        }

        buildFooter();
        // Wire deterministic 2D D-pad focus links between tiles
        View[] focusables = new View[specs.size()];
        for (int k = 0; k < specs.size(); k++) {
            View tv = tileViews[k];
            View fv = tv.isFocusable() ? tv
                    : (tv instanceof android.view.ViewGroup ? firstFocusable((android.view.ViewGroup) tv) : null);
            if (fv != null) {
                if (fv.getId() == View.NO_ID) fv.setId(View.generateViewId());
                focusables[k] = fv;
            }
        }
        for (int k = 0; k < specs.size(); k++) {
            if (k == menuIdx) continue;
            View fv = focusables[k];
            if (fv == null) continue;
            int l = findGridNeighbor(k, View.FOCUS_LEFT);
            int r = findGridNeighbor(k, View.FOCUS_RIGHT);
            int u = findGridNeighbor(k, View.FOCUS_UP);
            int d = findGridNeighbor(k, View.FOCUS_DOWN);
            if (l >= 0 && focusables[l] != null) fv.setNextFocusLeftId(focusables[l].getId());
            if (r >= 0 && focusables[r] != null) fv.setNextFocusRightId(focusables[r].getId());
            if (u >= 0 && focusables[u] != null) fv.setNextFocusUpId(focusables[u].getId());
            if (d >= 0 && focusables[d] != null) fv.setNextFocusDownId(focusables[d].getId());
        }
        if (movingIdx >= 0 && movingIdx < specs.size()) {
            TileSpec ms = specs.get(movingIdx);
            setBottomHint(tileTitle(ms.id) + " \u00b7 " + sizeLabel(ms.size));
        } else if (!editMode) setBottomHint(null);

        if (restoreFocus) {
            int targetIdx = movingIdx >= 0 ? movingIdx : (menuIdx >= 0 ? menuIdx : focusIdx);
            View target = (targetIdx >= 0 && targetIdx < tileViews.length) ? tileViews[targetIdx] : null;
            if (target != null) {
                if (target instanceof FrameLayout) focusFirstIn((FrameLayout) target);
                else target.requestFocus();
                target.post(() -> {
                    if (!target.hasFocus()) {
                        if (target instanceof FrameLayout) focusFirstIn((FrameLayout) target);
                        else target.requestFocus();
                    }
                });
            } else {
                focusFirstIn(gridCol);
                gridCol.post(() -> { if (!gridCol.hasFocus()) focusFirstIn(gridCol); });
            }
        }
    }

    private void buildAddPicker(List<TileSpec> current) {
        List<String> missing = new ArrayList<>();
        for (String id : ALL_IDS) {
            boolean found = false;
            for (TileSpec s : current) {
                if (s.id.equals(id)) { found = true; break; }
            }
            if (!found) missing.add(id);
        }
        if (missing.isEmpty()) {
            TextView empty = V.text(act, Tr.s(R.string.cc_all_added), 12, 500, U.alpha(V.TEXT, 0.75f));
            empty.setPadding(V.dp(10), V.dp(14), V.dp(10), V.dp(14));
            empty.setGravity(Gravity.CENTER);
            gridCol.addView(empty, new LinearLayout.LayoutParams(U.MATCH, U.WRAP));
            return;
        }
        for (int i = 0; i < missing.size(); i++) {
            final String id = missing.get(i);
            View row = wideTile(tileIcon(id), tileTint(id), tileTitle(id), tileSummary(id), null, () -> {
                current.add(new TileSpec(id, defaultSize(id)));
                saveSpecs(current);
                addPickerOpen = false;
                focusIdx = current.size() - 1;
                rebuildContent(true);
            }, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(U.MATCH, V.dp(54));
            if (i > 0) lp.topMargin = V.dp(8);
            gridCol.addView(row, lp);
        }
    }

    private void buildFooter() {
        footerRow.setGravity(Gravity.CENTER_VERTICAL);
        if (editGuideTv != null) {
            if (editMode && !addPickerOpen) {
                editGuideTv.setText(movingIdx >= 0 ? Tr.s(R.string.cc_edit_moving_guide) : Tr.s(R.string.cc_edit_guide));
                editGuideTv.setVisibility(View.VISIBLE);
            } else {
                editGuideTv.setVisibility(View.GONE);
            }
        }
        if (focusHint != null) {
            if (focusHint.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) focusHint.getParent()).removeView(focusHint);
            }
            footerRow.addView(focusHint, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        }
        if (!editMode) {
            footerRow.addView(iconPill(Icon.EDIT, Tr.s(R.string.cc_edit), () -> {
                editMode = true;
                movingIdx = -1;
                menuIdx = -1;
                addPickerOpen = false;
                focusIdx = 0;
                rebuildContent(true);
            }));
            return;
        }

        if (!addPickerOpen) {
            View addBtn = iconPill(Icon.PLUS, Tr.s(R.string.cc_add_control), () -> {
                addPickerOpen = true;
                movingIdx = -1;
                menuIdx = -1;
                rebuildContent(true);
            });
            footerRow.addView(addBtn);

            View resetBtn = iconPill(Icon.RESET, Tr.s(R.string.cc_reset), () -> {
                U.prefs(act).edit().putString(PREF_LAYOUT, TextUtils.join(",", DEFAULT_SPECS)).apply();
                movingIdx = -1;
                menuIdx = -1;
                focusIdx = 0;
                rebuildContent(true);
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(V.dp(28), V.dp(24));
            rlp.leftMargin = V.dp(6);
            footerRow.addView(resetBtn, rlp);
        }

        View doneBtn = iconPill(Icon.CHECK, Tr.s(R.string.cc_done), () -> {
            if (addPickerOpen) {
                addPickerOpen = false;
                rebuildContent(true);
            } else {
                editMode = false;
                movingIdx = -1;
                menuIdx = -1;
                focusIdx = 0;
                rebuildContent(true);
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(V.dp(28), V.dp(28));
        dlp.leftMargin = V.dp(6);
        footerRow.addView(doneBtn, dlp);
    }

    private View iconPill(int iconType, String label, Runnable onClick) {
        FrameLayout box = new FrameLayout(act);
        box.setFocusable(true);
        box.setFocusableInTouchMode(true);
        box.setContentDescription(label);
        box.setLayoutParams(new LinearLayout.LayoutParams(V.dp(24), V.dp(24)));
        final android.graphics.drawable.Drawable idleBg = tileBg(box, 99, false, 0x28FFFFFF, 0x30FFFFFF);
        final android.graphics.drawable.Drawable focBg = tileBg(box, 99, true, 0x52FFFFFF, 0xC8FFFFFF);
        box.setBackground(idleBg);
        Icon ic = new Icon(act, iconType);
        ic.setColor(U.alpha(V.TEXT, 0.92f));
        box.addView(ic, U.flp(V.dp(10), V.dp(10), Gravity.CENTER));
        box.setOnFocusChangeListener((v, has) -> {
            box.setBackground(has ? focBg : idleBg);
            V.focusShadow(box, has);
            box.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(V.FOCUS_MS).start();
            if (has) setBottomHint(label);
        });
        box.setOnClickListener(v -> onClick.run());
        return box;
    }

    private View smallPill(String label, Runnable onClick) {
        TextView tv = V.text(act, label, 8.2f, 600, U.alpha(V.TEXT, 0.94f));
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(V.dp(6), V.dp(2.5f), V.dp(6), V.dp(2.5f));
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        final android.graphics.drawable.Drawable idleBg = tileBg(tv, 99, false, 0x2A000000, 0x28FFFFFF);
        final android.graphics.drawable.Drawable focBg = tileBg(tv, 99, true, 0x44000000, 0xB8FFFFFF);
        tv.setBackground(idleBg);
        tv.setOnFocusChangeListener((v, has) -> {
            tv.setBackground(has ? focBg : idleBg);
            V.focusShadow(tv, has);
            tv.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(V.FOCUS_MS).start();
        });
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private View buildTile(List<TileSpec> specs, int idx, int size) {
        TileSpec spec = specs.get(idx);
        String id = spec.id;

        if (!editMode) {
            View tile = innerTile(id, size, tileAction(id), false);
            if ("wifi".equals(id)) {
                tile.setOnLongClickListener(v -> {
                    hide();
                    Apps.start(act, new Intent(Settings.ACTION_SOUND_SETTINGS));
                    return true;
                });
            } else if ("settings".equals(id)) {
                tile.setOnLongClickListener(v -> {
                    hide();
                    Apps.start(act, new Intent(Settings.ACTION_SETTINGS));
                    return true;
                });
            }
            return tile;
        }

        // Edit Mode wrapper: tvOS-style '-' badge, corner resize arc, jiggle, and grab-to-move
        final boolean isMoving = (idx == movingIdx);
        final boolean isMenu = (idx == menuIdx);
        final boolean canResize = allowedSizes(id).length > 1;

        FrameLayout wrap = new FrameLayout(act);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);

        View tile = innerTile(id, size, () -> {
            if (isMenu) return;
            if (isMoving) {
                focusIdx = idx;
                movingIdx = -1;
                rebuildContent(true);
            } else {
                menuIdx = -1;
                movingIdx = idx;
                focusIdx = idx;
                rebuildContent(true);
            }
        }, true);
        if (isMenu) {
            tile.setFocusable(false);
            tile.setAlpha(0f);
        }
        wrap.addView(tile, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        // Top-left '-' badge
        if (specs.size() > 1 && !isMenu) {
            MinusBadge minus = new MinusBadge(act);
            minus.setOnClickListener(v -> {
                specs.remove(idx);
                movingIdx = -1;
                menuIdx = -1;
                focusIdx = Math.max(0, idx - 1);
                saveSpecs(specs);
                rebuildContent(true);
            });
            minus.setFocusable(false);
            minus.setFocusableInTouchMode(false);
            wrap.addView(minus, U.flp(V.dp(16), V.dp(16), Gravity.TOP | Gravity.START, -4, -4, 0, 0));
        }

        // Bottom-right curved resize handle
        if (canResize && !isMenu) {
            ResizeHandle rh = new ResizeHandle(act);
            rh.setOnClickListener(v -> cycleTileSize(specs, idx));
            rh.setFocusable(false);
            rh.setFocusableInTouchMode(false);
            wrap.addView(rh, U.flp(V.dp(16), V.dp(16), Gravity.BOTTOM | Gravity.END, 0, 0, 3, 3));
        }

        final float editRad = size == SZ_2X2 ? 24 : (size == SZ_2X1 ? 28.5f : 99);
        final int baseBg = isMoving ? 0x521D4ED8 : 0x2A000000;
        final int baseStroke = isMoving ? 0xFFFFFFFF : 0x44FFFFFF;
        final android.graphics.drawable.Drawable idleEditBg = isMoving
                ? V.shape(baseBg, editRad, baseStroke)
                : tileBg(tile, editRad, false, baseBg, baseStroke);
        final android.graphics.drawable.Drawable focEditBg = isMoving
                ? V.shape(0x661D4ED8, editRad, 0xFFFFFFFF)
                : tileBg(tile, editRad, true, 0x44000000, 0xB8FFFFFF);
        if (isMenu) {
            wrap.setBackground(tileBg(wrap, editRad, false, 0x2A000000, 0x28FFFFFF));
        } else {
            tile.setBackground(idleEditBg);
        }
        if (isMoving) {
            wrap.setScaleX(1.06f);
            wrap.setScaleY(1.06f);
        }

        tile.setOnFocusChangeListener((v, has) -> {
            if (has) focusIdx = idx;
            tile.setBackground(has ? focEditBg : idleEditBg);
            if (!isMoving) {
                tile.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(V.FOCUS_MS).start();
            }
            if (has) {
                setBottomHint(tileTitle(id) + " \u00b7 " + sizeLabel(size));
            }
        });

        tile.setOnLongClickListener(v -> {
            movingIdx = -1;
            menuIdx = idx;
            focusIdx = idx;
            rebuildContent(true);
            return true;
        });

        tile.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (isMoving) {
                int dir = 0;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) dir = View.FOCUS_LEFT;
                else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) dir = View.FOCUS_RIGHT;
                else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) dir = View.FOCUS_UP;
                else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) dir = View.FOCUS_DOWN;
                if (dir != 0) {
                    int next = findGridNeighbor(idx, dir);
                    if (next >= 0 && next < specs.size() && next != idx) {
                        java.util.Collections.swap(specs, idx, next);
                        movingIdx = next;
                        focusIdx = next;
                        saveSpecs(specs);
                        rebuildContent(true);
                    }
                    return true;
                }
            }
            if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || keyCode == KeyEvent.KEYCODE_MENU) {
                if (canResize) {
                    cycleTileSize(specs, idx);
                    return true;
                }
            }
            if (keyCode == KeyEvent.KEYCODE_DEL || keyCode == KeyEvent.KEYCODE_FORWARD_DEL) {
                if (specs.size() > 1) {
                    specs.remove(idx);
                    movingIdx = -1;
                    menuIdx = -1;
                    focusIdx = Math.max(0, idx - 1);
                    saveSpecs(specs);
                    rebuildContent(true);
                    return true;
                }
            }
            return false;
        });

        // Inline overlay menu on long-press (works on any 5-button remote for Resize / Hide)
        if (isMenu) {
            LinearLayout menu = (size == SZ_1X1) ? U.col(act) : U.row(act);
            menu.setGravity(Gravity.CENTER);
            View sizeBtn = null, hideBtn = null;
            if (canResize) {
                sizeBtn = smallPill(sizeLabel(size), () -> {
                    menuIdx = idx;
                    cycleTileSize(specs, idx);
                });
                sizeBtn.setId(View.generateViewId());
                menu.addView(sizeBtn, new LinearLayout.LayoutParams(U.WRAP, U.WRAP));
            }
            if (specs.size() > 1) {
                hideBtn = smallPill(Tr.s(R.string.cc_tile_hide), () -> {
                    specs.remove(idx);
                    movingIdx = -1;
                    menuIdx = -1;
                    focusIdx = Math.max(0, idx - 1);
                    saveSpecs(specs);
                    rebuildContent(true);
                });
                hideBtn.setId(View.generateViewId());
                LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
                if (menu.getChildCount() > 0) {
                    if (size == SZ_1X1) hlp.topMargin = V.dp(3);
                    else hlp.leftMargin = V.dp(4);
                }
                menu.addView(hideBtn, hlp);
            }
            if (sizeBtn != null && hideBtn != null) {
                if (size == SZ_1X1) {
                    sizeBtn.setNextFocusDownId(hideBtn.getId());
                    sizeBtn.setNextFocusUpId(sizeBtn.getId());
                    sizeBtn.setNextFocusLeftId(sizeBtn.getId());
                    sizeBtn.setNextFocusRightId(sizeBtn.getId());
                    hideBtn.setNextFocusUpId(sizeBtn.getId());
                    hideBtn.setNextFocusDownId(hideBtn.getId());
                    hideBtn.setNextFocusLeftId(hideBtn.getId());
                    hideBtn.setNextFocusRightId(hideBtn.getId());
                } else {
                    sizeBtn.setNextFocusRightId(hideBtn.getId());
                    sizeBtn.setNextFocusLeftId(sizeBtn.getId());
                    sizeBtn.setNextFocusUpId(sizeBtn.getId());
                    sizeBtn.setNextFocusDownId(sizeBtn.getId());
                    hideBtn.setNextFocusLeftId(sizeBtn.getId());
                    hideBtn.setNextFocusRightId(hideBtn.getId());
                    hideBtn.setNextFocusUpId(hideBtn.getId());
                    hideBtn.setNextFocusDownId(hideBtn.getId());
                }
            } else {
                View only = sizeBtn != null ? sizeBtn : hideBtn;
                if (only != null) {
                    only.setNextFocusLeftId(only.getId());
                    only.setNextFocusRightId(only.getId());
                    only.setNextFocusUpId(only.getId());
                    only.setNextFocusDownId(only.getId());
                }
            }
            wrap.addView(menu, new FrameLayout.LayoutParams(U.MATCH, U.MATCH, Gravity.CENTER));
        } else if (!isMoving && !V.reducedMotion(act)) {
            float deg = (idx % 2 == 0) ? 1.1f : -1.1f;
            ObjectAnimator anim = ObjectAnimator.ofFloat(wrap, View.ROTATION, -deg, deg);
            anim.setDuration(140);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setRepeatMode(ValueAnimator.REVERSE);
            anim.setStartDelay((idx * 35L) % 120L);
            anim.start();
            jiggles.add(anim);
        }

        return wrap;
    }

    private int findGridNeighbor(int idx, int dir) {
        if (idx < 0 || idx >= gridX.length) return -1;
        int mx = gridX[idx], my = gridY[idx], mw = gridW[idx], mh = gridH[idx];
        float mcx = mx + mw / 2f, mcy = my + mh / 2f;
        int best = -1;
        float bestScore = Float.MAX_VALUE;
        for (int j = 0; j < gridX.length; j++) {
            if (j == idx) continue;
            int x = gridX[j], y = gridY[j], w = gridW[j], h = gridH[j];
            float cx = x + w / 2f, cy = y + h / 2f;
            float primary = -1f, cross = 0f;
            if (dir == View.FOCUS_LEFT && x + w <= mx) {
                primary = mx - (x + w);
                boolean overlap = Math.max(my, y) < Math.min(my + mh, y + h);
                cross = overlap ? Math.abs(cy - mcy) * 0.1f : Math.abs(cy - mcy) + 10f;
            } else if (dir == View.FOCUS_RIGHT && x >= mx + mw) {
                primary = x - (mx + mw);
                boolean overlap = Math.max(my, y) < Math.min(my + mh, y + h);
                cross = overlap ? Math.abs(cy - mcy) * 0.1f : Math.abs(cy - mcy) + 10f;
            } else if (dir == View.FOCUS_UP && y + h <= my) {
                primary = my - (y + h);
                boolean overlap = Math.max(mx, x) < Math.min(mx + mw, x + w);
                float edgeBias = (mx >= 2 ? -x : x) * 0.01f;
                cross = overlap ? Math.abs(cx - mcx) * 0.1f + edgeBias : Math.abs(cx - mcx) + 10f;
            } else if (dir == View.FOCUS_DOWN && y >= my + mh) {
                primary = y - (my + mh);
                boolean overlap = Math.max(mx, x) < Math.min(mx + mw, x + w);
                float edgeBias = (mx >= 2 ? -x : x) * 0.01f;
                cross = overlap ? Math.abs(cx - mcx) * 0.1f + edgeBias : Math.abs(cx - mcx) + 10f;
            }
            if (primary >= 0f) {
                float score = primary * 100f + cross;
                if (score < bestScore) {
                    bestScore = score;
                    best = j;
                }
            }
        }
        return best;
    }

    private void cycleTileSize(List<TileSpec> specs, int idx) {
        TileSpec spec = specs.get(idx);
        int[] allowed = allowedSizes(spec.id);
        if (allowed.length <= 1) return;
        int pos = 0;
        for (int k = 0; k < allowed.length; k++) {
            if (allowed[k] == spec.size) { pos = k; break; }
        }
        spec.size = allowed[(pos + 1) % allowed.length];
        focusIdx = idx;
        saveSpecs(specs);
        rebuildContent(true);
    }

    private View innerTile(String id, int size, Runnable action, boolean isEdit) {
        if (size == SZ_2X2) {
            if ("power".equals(id)) return powerOffTile(action);
            return heroTile(tileIcon(id), tileTitle(id), tileSummary(id), action);
        }
        if (size == SZ_2X1) {
            TextView[] out = ("recents".equals(id) || "evening".equals(id)) ? new TextView[1] : null;
            View tile = wideTile(tileIcon(id), tileTint(id), tileTitle(id), tileSummary(id), out, action, isEdit);
            if ("recents".equals(id) && out != null) {
                ramSub = out[0];
                if (ramSub != null && ramSub.getParent() instanceof LinearLayout) {
                    LinearLayout tx = (LinearLayout) ramSub.getParent();
                    FrameLayout track = new FrameLayout(act);
                    track.setBackground(V.shape(0x28FFFFFF, 2, 0));
                    ramFillBar = new View(act);
                    ramFillBar.setPivotX(0);
                    track.addView(ramFillBar, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
                    LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.MATCH, V.dp(2.5f));
                    tp.topMargin = V.dp(2);
                    tx.addView(track, tp);
                    refreshRam();
                }
            } else if ("evening".equals(id) && out != null) {
                eveningSub = out[0];
            }
            return tile;
        }
        return miniIconTile(tileIcon(id), tileTitle(id), action);
    }

    private Runnable tileAction(String id) {
        switch (id) {
            case "power":
                return () -> { hide(); Sleep.now(act, null); };
            case "wifi":
                return () -> { hide(); Apps.start(act, new Intent(Settings.ACTION_WIFI_SETTINGS)); };
            case "evening":
                return () -> {
                    host.toggleEvening();
                    if (eveningSub != null) eveningSub.setText(eveningSummary());
                };
            case "recents":
                return () -> { hide(); act.startActivity(new Intent(act, RecentsActivity.class)); };
            case "sleep":
                return () -> { hide(); host.openSleepMenu(); };
            case "notifications":
                return () -> { hide(); host.openNotifications(); };
            case "display_sound":
                return () -> {
                    hide();
                    if (!Apps.start(act, new Intent(Settings.ACTION_SOUND_SETTINGS))) {
                        Apps.start(act, new Intent(Settings.ACTION_SETTINGS));
                    }
                };
            case "accessibility":
                return () -> {
                    hide();
                    Apps.openAccessibility(act);
                };
            case "boost":
                return this::quickBoost;
            case "ambient":
                return () -> { hide(); host.enterAmbient(); };
            case "bluetooth":
                return () -> {
                    hide();
                    if (!Apps.start(act, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                            && !Apps.start(act, new Intent().setClassName("com.android.tv.settings", "com.android.tv.settings.slice.SliceActivity")
                            .putExtra("slice_uri", "content://com.android.tv.settings.accessories.sliceprovider/general"))) {
                        Apps.start(act, new Intent(Settings.ACTION_SETTINGS));
                    }
                };
            case "settings":
            default:
                return () -> { hide(); host.openLumiereSettings(); };
        }
    }

    private View tileIcon(String id) {
        switch (id) {
            case "power": return new PowerGlyph(act);
            case "wifi": return new WifiGlyph(act);
            case "boost": return new BoltGlyph(act);
            case "bluetooth": return new BluetoothGlyph(act);
            case "evening": return tintedIcon(Icon.SUN, 0xFF34D399);
            case "recents": return tintedIcon(Icon.APPS, 0xFF60A5FA);
            case "sleep": return tintedIcon(Icon.MOON, 0xFF2DD4BF);
            case "notifications": return tintedIcon(Icon.BELL, 0xFFF59E0B);
            case "display_sound": return tintedIcon(Icon.DISPLAY, 0xFFA78BFA);
            case "accessibility": return tintedIcon(Icon.ACCESSIBILITY, 0xFF38BDF8);
            case "ambient": return iconView(Icon.WALL);
            case "settings":
            default: return iconView(Icon.GEAR);
        }
    }

    private Icon tintedIcon(int type, int color) {
        Icon ic = new Icon(act, type);
        ic.setColor(color);
        return ic;
    }

    private int tileTint(String id) {
        switch (id) {
            case "wifi": return 0xFF38BDF8;
            case "evening": return 0xFF34D399;
            case "recents": return 0xFF60A5FA;
            case "sleep": return 0xFF2DD4BF;
            case "notifications": return 0xFFF59E0B;
            case "display_sound": return 0xFFA78BFA;
            case "accessibility": return 0xFF38BDF8;
            case "boost": return 0xFF34D399;
            case "bluetooth": return 0xFF60A5FA;
            default: return 0xFFE5E7EB;
        }
    }

    private String tileTitle(String id) {
        switch (id) {
            case "power": return Tr.s(R.string.hm_quick_off);
            case "wifi": return Tr.s(R.string.hm_quick_wifi);
            case "evening": return Tr.s(R.string.set_layout_evening);
            case "recents": return String.format(Locale.US, "%s \u00b7 %s", Tr.s(R.string.rec_recent_tag), "RAM");
            case "sleep": return Tr.s(R.string.hm_sleep_timer);
            case "notifications": return Tr.s(R.string.notif_title);
            case "display_sound": return Tr.s(R.string.cc_display_sound);
            case "accessibility": return Tr.s(R.string.cc_accessibility);
            case "boost": return Tr.s(R.string.cc_boost);
            case "ambient": return Tr.s(R.string.remote_job_ambient);
            case "bluetooth": return Tr.s(R.string.cc_bluetooth);
            case "settings":
            default: return Tr.s(R.string.hm_settings);
        }
    }

    private String tileSummary(String id) {
        switch (id) {
            case "wifi": return wifiSummary();
            case "evening": return eveningSummary();
            case "recents": return ramSummary();
            case "sleep": return sleepSummary();
            case "notifications": {
                if (!TvNotifications.hasAccess(act)) return Tr.s(R.string.off);
                int c = TvNotifications.count(act);
                return c > 0 ? Tr.s(R.string.notif_new_count, c) : Tr.s(R.string.notif_empty);
            }
            case "display_sound":
            case "accessibility":
            case "bluetooth":
            case "settings": return Tr.s(R.string.cc_settings_sub);
            default: return "";
        }
    }

    private static int defaultSize(String id) {
        switch (id) {
            case "power": return SZ_2X2;
            case "boost":
            case "ambient":
            case "bluetooth":
            case "settings": return SZ_1X1;
            default: return SZ_2X1;
        }
    }

    private static int[] allowedSizes(String id) {
        switch (id) {
            case "power":
            case "wifi":
                return new int[]{SZ_1X1, SZ_2X1, SZ_2X2};
            default:
                return new int[]{SZ_1X1, SZ_2X1};
        }
    }

    private static String sizeLabel(int size) {
        if (size == SZ_2X2) return "2\u00d72";
        if (size == SZ_2X1) return "2\u00d71";
        return "1\u00d71";
    }

    private List<TileSpec> loadSpecs() {
        String def = TextUtils.join(",", DEFAULT_SPECS);
        String raw = U.prefs(act).getString(PREF_LAYOUT, def);
        if (TextUtils.isEmpty(raw)) raw = def;
        List<TileSpec> out = new ArrayList<>();
        List<String> valid = Arrays.asList(ALL_IDS);
        for (String part : raw.split(",")) {
            String[] kv = part.trim().split("[:|]");
            if (kv.length == 0 || TextUtils.isEmpty(kv[0]) || !valid.contains(kv[0])) continue;
            int sz = defaultSize(kv[0]);
            if (kv.length > 1) {
                if ("2x2".equals(kv[1])) sz = SZ_2X2;
                else if ("2x1".equals(kv[1])) sz = SZ_2X1;
                else if ("1x1".equals(kv[1])) sz = SZ_1X1;
            }
            boolean dup = false;
            for (TileSpec e : out) if (e.id.equals(kv[0])) { dup = true; break; }
            if (!dup) out.add(new TileSpec(kv[0], sz));
        }
        if (out.isEmpty()) {
            for (String part : DEFAULT_SPECS) {
                String[] kv = part.split("[:|]");
                out.add(new TileSpec(kv[0], "2x2".equals(kv[1]) ? SZ_2X2 : ("2x1".equals(kv[1]) ? SZ_2X1 : SZ_1X1)));
            }
        }
        return out;
    }

    private void saveSpecs(List<TileSpec> specs) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < specs.size(); i++) {
            if (i > 0) sb.append(',');
            TileSpec s = specs.get(i);
            sb.append(s.id).append(':').append(s.size == SZ_2X2 ? "2x2" : (s.size == SZ_2X1 ? "2x1" : "1x1"));
        }
        U.prefs(act).edit().putString(PREF_LAYOUT, sb.toString()).apply();
    }

    private static View firstFocusable(android.view.ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.isFocusable()) return c;
            if (c instanceof android.view.ViewGroup) {
                View inner = firstFocusable((android.view.ViewGroup) c);
                if (inner != null) return inner;
            }
        }
        return null;
    }

    private static boolean focusFirstIn(android.view.ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.isFocusable() && c.requestFocus()) return true;
            if (c instanceof android.view.ViewGroup && focusFirstIn((android.view.ViewGroup) c)) return true;
        }
        return false;
    }

    private View powerOffTile(Runnable onClick) {
        LinearLayout t = U.col(act);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setContentDescription(Tr.s(R.string.hm_quick_off));
        final android.graphics.drawable.Drawable idleBg = tileBg(t, 24, false, 0x2A000000, 0x28FFFFFF);
        final android.graphics.drawable.Drawable focBg = tileBg(t, 24, true, 0x44000000, 0xB8FFFFFF);
        t.setBackground(idleBg);

        PowerGlyph pg = new PowerGlyph(act);
        t.addView(pg, new LinearLayout.LayoutParams(V.dp(48), V.dp(48)));

        TextView tv = V.text(act, Tr.s(R.string.hm_quick_off), 10.8f, 500, V.TEXT);
        tv.setIncludeFontPadding(false);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        tp.topMargin = V.dp(6);
        t.addView(tv, tp);

        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(has ? focBg : idleBg);
            t.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(V.FOCUS_MS).start();
            if (has) setBottomHint(Tr.s(R.string.hm_quick_off));
        });
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private View heroTile(View ic, String title, String sub, Runnable onClick) {
        LinearLayout t = U.col(act);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setPadding(V.dp(10), V.dp(10), V.dp(10), V.dp(10));
        t.setContentDescription(title);
        final android.graphics.drawable.Drawable idleBg = tileBg(t, 22, false, 0x2A000000, 0x28FFFFFF);
        final android.graphics.drawable.Drawable focBg = tileBg(t, 22, true, 0x44000000, 0xB8FFFFFF);
        t.setBackground(idleBg);

        t.addView(ic, new LinearLayout.LayoutParams(V.dp(34), V.dp(34)));

        TextView tv = V.text(act, title, 12.5f, 700, V.TEXT);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(U.WRAP, U.WRAP);
        tp.topMargin = V.dp(8);
        t.addView(tv, tp);

        if (!TextUtils.isEmpty(sub)) {
            TextView sv = V.text(act, sub, 10.5f, 500, U.alpha(V.TEXT, 0.68f));
            sv.setMaxLines(1);
            sv.setEllipsize(TextUtils.TruncateAt.END);
            t.addView(sv);
        }

        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(has ? focBg : idleBg);
            V.focusShadow(t, has);
            t.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(V.FOCUS_MS).start();
            if (has) setBottomHint(title);
        });
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private View wideTile(View ic, int iconTint, String title, String sub, TextView[] subOut, Runnable onClick, boolean isEdit) {
        LinearLayout t = U.row(act);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setContentDescription(title + (TextUtils.isEmpty(sub) ? "" : ", " + sub));
        t.setPadding(V.dp(9), V.dp(4), V.dp(9), V.dp(4));
        final android.graphics.drawable.Drawable idleBg = tileBg(t, 28.5f, false, 0x2A000000, 0x28FFFFFF);
        final android.graphics.drawable.Drawable focBg = tileBg(t, 28.5f, true, 0x44000000, 0xB8FFFFFF);
        t.setBackground(idleBg);

        FrameLayout badge = new FrameLayout(act);
        badge.setBackground(V.shape(U.alpha(iconTint, 0.24f), 99, 0));
        FrameLayout.LayoutParams icP = new FrameLayout.LayoutParams(V.dp(14), V.dp(14));
        icP.gravity = Gravity.CENTER;
        badge.addView(ic, icP);
        t.addView(badge, new LinearLayout.LayoutParams(V.dp(25), V.dp(25)));

        LinearLayout tx = U.col(act);
        tx.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = V.text(act, title, 9.8f, 600, V.TEXT);
        tv.setIncludeFontPadding(false);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(tv);
        if (!TextUtils.isEmpty(sub) || subOut != null) {
            TextView sv = V.text(act, sub, 8.8f, 400, U.alpha(V.TEXT, 0.72f));
            sv.setIncludeFontPadding(false);
            sv.setMaxLines(1);
            sv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            svp.topMargin = V.dp(1);
            tx.addView(sv, svp);
            if (subOut != null) subOut[0] = sv;
        }
        LinearLayout.LayoutParams txp = new LinearLayout.LayoutParams(0, U.WRAP, 1f);
        txp.leftMargin = V.dp(7);
        t.addView(tx, txp);

        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(has ? focBg : idleBg);
            V.focusShadow(t, has);
            t.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(V.FOCUS_MS).start();
            if (has && !isEdit) setBottomHint(title);
        });
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private void setBottomHint(String text) {
        if (focusHint == null) return;
        if (text == null || text.isEmpty()) {
            focusHint.setText(Tr.s(R.string.cc_title));
            focusHint.animate().alpha(0.62f).setDuration(120).start();
        } else {
            focusHint.setText(text);
            focusHint.animate().alpha(1f).setDuration(140).start();
        }
    }

    private View iconView(int iconType) {
        Icon ic = new Icon(act, iconType);
        ic.setColor(U.alpha(V.TEXT, 0.92f));
        return ic;
    }

    private View miniIconTile(View ic, String label, Runnable onClick) {
        FrameLayout t = new FrameLayout(act);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setContentDescription(label);
        final android.graphics.drawable.Drawable idleBg = tileBg(t, 99, false, 0x2A000000, 0x28FFFFFF);
        final android.graphics.drawable.Drawable focBg = tileBg(t, 99, true, 0x44000000, 0xB8FFFFFF);
        t.setBackground(idleBg);

        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(V.dp(22), V.dp(22));
        ip.gravity = Gravity.CENTER;
        t.addView(ic, ip);

        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(has ? focBg : idleBg);
            V.focusShadow(t, has);
            t.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(V.FOCUS_MS).start();
            if (has) setBottomHint(label);
        });
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private android.graphics.drawable.Drawable tileBg(View t, float radiusDp, boolean has, int bg, int stroke) {
        android.graphics.drawable.Drawable frost = new Glass.Panel(t, radiusDp, has ? 0x6E182030 : 0x520E121B, has ? 225 : 210);
        return Finish.onPicture(t, V.dpf(radiusDp), has, frost);
    }

    private static final class MinusBadge extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        MinusBadge(Context c) {
            super(c);
            bg.setColor(0xD83A3F4B);
            fg.setColor(0xFFFFFFFF);
            fg.setStyle(Paint.Style.STROKE);
            fg.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float r = Math.min(w, h) * 0.45f;
            c.drawCircle(w / 2f, h / 2f, r, bg);
            fg.setStrokeWidth(Math.max(1.5f, r * 0.24f));
            c.drawLine(w * 0.30f, h / 2f, w * 0.70f, h / 2f, fg);
        }
    }

    private static final class ResizeHandle extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        ResizeHandle(Context c) {
            super(c);
            p.setColor(0xCCFFFFFF);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setStrokeWidth(Math.max(1.6f, w * 0.14f));
            float pad = w * 0.18f;
            arc.set(-w * 0.35f, -h * 0.35f, w - pad, h - pad);
            c.drawArc(arc, 12f, 66f, false, p);
        }
    }

    private static final class WifiGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        WifiGlyph(Context c) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xFF38BDF8);
            dot.setColor(0xFF38BDF8);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h * 0.80f;
            p.setStrokeWidth(Math.max(1.6f, w * 0.11f));
            float[] rs = {w * 0.72f, w * 0.46f};
            for (float r : rs) {
                arc.set(cx - r, cy - r, cx + r, cy + r);
                c.drawArc(arc, -135f, 90f, false, p);
            }
            c.drawCircle(cx, cy - w * 0.04f, Math.max(1.5f, w * 0.09f), dot);
        }
    }

    private static final class BoltGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        BoltGlyph(Context c) {
            super(c);
            p.setColor(0xF2FFFFFF);
            p.setStyle(Paint.Style.FILL);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            path.reset();
            path.moveTo(w * 0.56f, h * 0.08f);
            path.lineTo(w * 0.22f, h * 0.54f);
            path.lineTo(w * 0.48f, h * 0.54f);
            path.lineTo(w * 0.42f, h * 0.92f);
            path.lineTo(w * 0.78f, h * 0.46f);
            path.lineTo(w * 0.52f, h * 0.46f);
            path.close();
            c.drawPath(path, p);
        }
    }

    private static final class BluetoothGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        BluetoothGlyph(Context c) {
            super(c);
            p.setColor(0xF2FFFFFF);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setStrokeWidth(Math.max(1.6f, w * 0.095f));
            path.reset();
            path.moveTo(w * 0.28f, h * 0.30f);
            path.lineTo(w * 0.72f, h * 0.68f);
            path.lineTo(w * 0.48f, h * 0.88f);
            path.lineTo(w * 0.48f, h * 0.12f);
            path.lineTo(w * 0.72f, h * 0.32f);
            path.lineTo(w * 0.28f, h * 0.70f);
            c.drawPath(path, p);
        }
    }

    private static final class PowerGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        PowerGlyph(Context c) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xD8FFFFFF);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h) * 0.09f;
            p.setStrokeWidth(s);
            float r = Math.min(w, h) * 0.34f;
            float cx = w / 2f, cy = h / 2f + s * 0.3f;
            oval.set(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(oval, -52f, 284f, false, p);
            c.drawLine(cx, cy - r - s * 0.45f, cx, cy - s * 0.1f, p);
        }
    }

    void refreshRam() {
        MemStats.Snapshot s = MemStats.snap(act, false);
        if (ramSub != null) ramSub.setText(ramSummary());
        if (ramFillBar != null) {
            int barColor = s.pct >= 85 ? 0xFFFF5A5F : (s.pct >= 65 ? 0xFFF5A623 : 0xFF34D399);
            ramFillBar.setBackground(V.shape(barColor, 2, 0));
            ramFillBar.setScaleX(Math.max(0.03f, Math.min(1f, s.pct / 100f)));
        }
    }

    private String ramSummary() {
        MemStats.Snapshot s = MemStats.snap(act, false);
        return s.pct + "% \u00b7 " + (s.availMb >= 1024 ? String.format(Locale.US, "%.1fG", s.availMb / 1024f) : s.availMb + "M");
    }

    private String wifiSummary() {
        try {
            ConnectivityManager cm = (ConnectivityManager) act.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network net = cm.getActiveNetwork();
                NetworkCapabilities nc = net != null ? cm.getNetworkCapabilities(net) : null;
                if (nc == null) return "Offline";
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    WifiManager wm = (WifiManager) act.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                    WifiInfo wi = wm != null ? wm.getConnectionInfo() : null;
                    String ssid = wi != null ? wi.getSSID() : null;
                    if (ssid != null) {
                        ssid = ssid.replaceAll("^\"|\"$", "");
                        if (!ssid.isEmpty() && !"<unknown ssid>".equalsIgnoreCase(ssid)) return ssid;
                    }
                    return "Connected";
                }
            }
        } catch (Throwable ignored) {}
        return Tr.s(R.string.cc_settings_sub);
    }

    private String sleepSummary() {
        long at = U.prefs(act).getLong("sleep_at_ms", 0L);
        return at > System.currentTimeMillis() ? Tr.s(R.string.on) : Tr.s(R.string.off);
    }

    private String eveningSummary() {
        return U.prefs(act).getBoolean("evening", true) ? Tr.s(R.string.on) : Tr.s(R.string.off);
    }

    private void quickBoost() {
        U.IO.execute(() -> {
            long freedKb = MemStats.freeUp(act.getApplicationContext());
            MemStats.trimCaches(act.getApplicationContext());
            U.MAIN.post(() -> {
                if (act.isFinishing() || act.isDestroyed()) return;
                if (ramSub != null) ramSub.setText(ramSummary());
                host.onRamChanged();
                host.onRamBoosted();
                String msg = freedKb >= 1024 ? Tr.s(R.string.rec_freed, MemStats.mb(freedKb)) : Tr.s(R.string.rec_cleared);
                Say.show(act, msg, Toast.LENGTH_SHORT);
            });
        });
    }
}
