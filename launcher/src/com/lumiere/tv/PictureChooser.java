package com.lumiere.tv;

import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** State machine for browsing & picking an alternate TMDB backdrop behind a title's name. */
final class PictureChooser {
    interface House {
        void show(String address, boolean own, Consumer<Boolean> came);
        void where(int at, int all);
        void ahead(String address);
        void keep(String address);
        void asItWas();
    }

    static final long HELD_MS = 220;

    private final House house;
    private final List<String> pictures;
    private int at;
    private String seen;
    private boolean here, wanted, over;
    private int turn;
    private long steppedAt;

    PictureChooser(House house, List<String> pictures, int from, boolean up) {
        this.house = house;
        this.pictures = new ArrayList<>(pictures);
        at = Math.max(0, Math.min(from, pictures.size() - 1));
        if (up) {
            seen = this.pictures.get(at);
            here = true;
            house.where(at, pictures.size());
            ahead(1);
        } else {
            ask(1);
        }
    }

    boolean over() { return over; }

    boolean key(int action, int code, int repeat, long now) {
        if (Ambient.press(action, code, repeat) == Ambient.GOES_ON) return false;
        if (over || action != KeyEvent.ACTION_DOWN) return true;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (repeat > 0 && now - steppedAt < HELD_MS) return true;
                steppedAt = now;
                step(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER: case KeyEvent.KEYCODE_BUTTON_A:
                if (repeat > 0) return true;
                wanted = true;
                if (here) keep();
                return true;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE: case KeyEvent.KEYCODE_BUTTON_B:
                if (repeat == 0) leave();
                return true;
            default:
                return true;
        }
    }

    private void step(int by) {
        if (at + by < 0 || at + by >= pictures.size()) return;
        at += by;
        ask(by);
    }

    private void ask(final int by) {
        final int mine = ++turn;
        final String want = pictures.get(at);
        here = wanted = false;
        house.where(at, pictures.size());
        house.show(want, at == 0, came -> {
            if (over || mine != turn) return;
            if (came) {
                seen = want;
            } else {
                wanted = false;
                boolean own = at == 0;
                if (!own) pictures.remove(at);
                if (want.equals(seen)) seen = null;
                at = seen == null ? 0 : pictures.lastIndexOf(seen);
                if (seen == null && !own) {
                    ask(1);
                    return;
                }
                house.where(at, pictures.size());
            }
            here = seen != null;
            if (wanted) keep();
            else if (came) ahead(by);
        });
    }

    private void ahead(int by) {
        if (at + by >= 0 && at + by < pictures.size()) house.ahead(pictures.get(at + by));
    }

    private void keep() {
        over = true;
        house.keep(at == 0 ? null : pictures.get(at));
    }

    void leave() {
        if (over) return;
        over = true;
        house.asItWas();
    }
}
