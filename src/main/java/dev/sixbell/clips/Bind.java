package dev.sixbell.clips;

import net.minecraft.class_310;
import org.lwjgl.glfw.GLFW;

/**
 * Key binds. They are polled straight from GLFW, so they can be changed in Settings > Keybinds without touching the
 * vanilla controls screen. Codes are GLFW key codes; -1 means unbound.
 */
public enum Bind {
    PLAY("Play / pause", GLFW.GLFW_KEY_SPACE, true),
    BACK("Step back", GLFW.GLFW_KEY_LEFT, true),
    FWD("Step forward", GLFW.GLFW_KEY_RIGHT, true),
    SLOWER("Slower", GLFW.GLFW_KEY_LEFT_BRACKET, true),
    FASTER("Faster", GLFW.GLFW_KEY_RIGHT_BRACKET, true),
    CAM("Next camera", GLFW.GLFW_KEY_C, true),
    BOXES("Hitboxes", GLFW.GLFW_KEY_H, true),
    TRAILS("Trails", GLFW.GLFW_KEY_T, true),
    NEXT("Next player", GLFW.GLFW_KEY_TAB, true);

    public final String label;
    public final int def;
    /** true = only used inside the replay viewer. */
    public final boolean viewer;
    private boolean was;

    Bind(String label, int def, boolean viewer) {
        this.label = label;
        this.def = def;
        this.viewer = viewer;
    }

    public int key() {
        Integer k = Cfg.keys.get(name());
        return k == null ? def : k;
    }

    public void set(int key) {
        Cfg.keys.put(name(), key);
    }

    public static void resetAll() {
        Cfg.keys.clear();
    }

    /** A key code already used by another bind of the same scope (so the settings page can warn about it). */
    public static Bind conflict(Bind b, int key) {
        if (key < 0) return null;
        for (Bind o : values()) if (o != b && o.viewer == b.viewer && o.key() == key) return o;
        return null;
    }

    // ---- polling ----
    private static long handle() {
        return class_310.method_1551().method_22683().method_4490();
    }

    /** Is a physical key held right now? Works for any GLFW key code. */
    public static boolean held(int key) {
        if (key < 0) return false;
        try {
            return GLFW.glfwGetKey(handle(), key) == GLFW.GLFW_PRESS;
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean down() {
        return held(key());
    }

    /** True once per key press (not while held). Call every tick/frame. */
    public boolean pressed() {
        boolean d = down();
        boolean p = d && !was;
        was = d;
        return p;
    }

    public static String name(int k) {
        if (k < 0) return "None";
        switch (k) {
            case GLFW.GLFW_KEY_SPACE: return "Space";
            case GLFW.GLFW_KEY_TAB: return "Tab";
            case GLFW.GLFW_KEY_ENTER: return "Enter";
            case GLFW.GLFW_KEY_ESCAPE: return "Esc";
            case GLFW.GLFW_KEY_BACKSPACE: return "Backspace";
            case GLFW.GLFW_KEY_DELETE: return "Delete";
            case GLFW.GLFW_KEY_INSERT: return "Insert";
            case GLFW.GLFW_KEY_HOME: return "Home";
            case GLFW.GLFW_KEY_END: return "End";
            case GLFW.GLFW_KEY_PAGE_UP: return "Page Up";
            case GLFW.GLFW_KEY_PAGE_DOWN: return "Page Down";
            case GLFW.GLFW_KEY_LEFT: return "Left";
            case GLFW.GLFW_KEY_RIGHT: return "Right";
            case GLFW.GLFW_KEY_UP: return "Up";
            case GLFW.GLFW_KEY_DOWN: return "Down";
            case GLFW.GLFW_KEY_LEFT_SHIFT: return "L Shift";
            case GLFW.GLFW_KEY_RIGHT_SHIFT: return "R Shift";
            case GLFW.GLFW_KEY_LEFT_CONTROL: return "L Ctrl";
            case GLFW.GLFW_KEY_RIGHT_CONTROL: return "R Ctrl";
            case GLFW.GLFW_KEY_LEFT_ALT: return "L Alt";
            case GLFW.GLFW_KEY_RIGHT_ALT: return "R Alt";
            case GLFW.GLFW_KEY_CAPS_LOCK: return "Caps";
            case GLFW.GLFW_KEY_LEFT_BRACKET: return "[";
            case GLFW.GLFW_KEY_RIGHT_BRACKET: return "]";
            case GLFW.GLFW_KEY_GRAVE_ACCENT: return "`";
            default:
        }
        if (k >= GLFW.GLFW_KEY_F1 && k <= GLFW.GLFW_KEY_F25) return "F" + (k - GLFW.GLFW_KEY_F1 + 1);
        if (k >= GLFW.GLFW_KEY_KP_0 && k <= GLFW.GLFW_KEY_KP_9) return "Num " + (k - GLFW.GLFW_KEY_KP_0);
        try {
            String n = GLFW.glfwGetKeyName(k, 0);
            if (n != null && !n.isEmpty()) return n.toUpperCase();
        } catch (Throwable ignored) {
        }
        return "Key " + k;
    }
}
