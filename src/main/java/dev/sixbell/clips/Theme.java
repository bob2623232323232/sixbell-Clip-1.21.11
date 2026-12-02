package dev.sixbell.clips;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Colour themes, the same ones as the Sixbell Studios panel. Each theme has a background effect (Kind) drawn by FX.
 * Colours are ARGB.
 */
public record Theme(String id, String name, String sub, int bg, int card, int line, int accent, int accent2, Kind kind) {

    /** Background effect drawn behind the panel by FX. */
    public enum Kind { NONE, STARS, VOID, RAIN, SNOW, PETAL, EMBER, BUBBLES, LEAF, DIGITAL, GOLD, FOG, FIREFLY, GRID }

    private static final List<Theme> BASE = List.of(
            new Theme("ember",    "Ember",     "Warm coal glow",        0xFF1A1210, 0xFF2A1E1A, 0xFF3D2C26, 0xFFF2762B, 0xFFFFD23F, Kind.EMBER),
            new Theme("midnight", "Midnight",  "Stars over a dark sky", 0xFF0C1020, 0xFF161C33, 0xFF252D4D, 0xFF6C8CFF, 0xFFB38CFF, Kind.STARS),
            new Theme("void",     "Void",      "Drifting deep space",   0xFF07060C, 0xFF13111C, 0xFF221E30, 0xFF9B5CFF, 0xFF5CE1FF, Kind.VOID),
            new Theme("storm",    "Storm",     "Rain and lightning",    0xFF10161C, 0xFF1B242D, 0xFF2B3744, 0xFF4FB3E8, 0xFFA6E3FF, Kind.RAIN),
            new Theme("frost",    "Frost",     "Gentle snowfall",       0xFF121A22, 0xFF1E2A36, 0xFF2F3F50, 0xFF8FD3FF, 0xFFFFFFFF, Kind.SNOW),
            new Theme("sakura",   "Sakura",    "Falling petals",        0xFF1E1418, 0xFF2E1F25, 0xFF473039, 0xFFFF8FB8, 0xFFFFD1E0, Kind.PETAL),
            new Theme("ocean",    "Ocean",     "Rising bubbles",        0xFF081A1E, 0xFF10282E, 0xFF1C3D45, 0xFF1BC9B0, 0xFF5CE1FF, Kind.BUBBLES),
            new Theme("forest",   "Forest",    "Drifting leaves",       0xFF0F1810, 0xFF1A271B, 0xFF2B3D2C, 0xFF58D26F, 0xFFC6E86B, Kind.LEAF),
            new Theme("slate",    "Slate",     "Plain and calm",        0xFF16171A, 0xFF222428, 0xFF33363C, 0xFFE0E0E0, 0xFF9AA0A6, Kind.NONE)
    );

    // name, blurb, accent, accent2, bgTop, bgBot, kind  (the extra Ess Codes themes)
    private static final Object[][] EXTRA = {
            {"Inferno", "Flames and embers", 0xFFFF7A1A, 0xFFFFC53D, 0xFF2A140A, 0xFF120905, Kind.EMBER},
            {"Emerald", "Digital rain", 0xFF34D399, 0xFFA3E635, 0xFF0C2018, 0xFF06110C, Kind.RAIN},
            {"Luxe Gold", "Art deco gold shimmer", 0xFFFBBF24, 0xFFFDE68A, 0xFF241C0A, 0xFF110D04, Kind.STARS},
            {"Synthwave", "Neon grid and CRT", 0xFFEC4899, 0xFF22D3EE, 0xFF241038, 0xFF0F0618, Kind.STARS},
            {"Nebula", "Spiral galaxy and stardust", 0xFFC084FC, 0xFFF0ABFC, 0xFF1C1030, 0xFF0B0616, Kind.STARS},
            {"Cyberpunk", "Circuit traces and data", 0xFF22D3EE, 0xFFFDE047, 0xFF101A24, 0xFF060A10, Kind.RAIN},
            {"Blood Moon", "A red moon and drifting fog", 0xFFEF4444, 0xFFFB923C, 0xFF2A0C0C, 0xFF120505, Kind.FOG},
            {"Toxic", "Bubbling radioactive goo", 0xFFA3E635, 0xFF84CC16, 0xFF152008, 0xFF0A1004, Kind.BUBBLES},
            {"Cotton Candy", "Soft pastel lava lamp", 0xFFF9A8D4, 0xFF93C5FD, 0xFF2A1A2E, 0xFF140C18, Kind.SNOW},
            {"Firefly Forest", "Fireflies in the moonlight", 0xFFBEF264, 0xFFFDE68A, 0xFF0F1E12, 0xFF060E08, Kind.FIREFLY},
            {"Noir", "Clean monochrome, no noise", 0xFFE5E7EB, 0xFF9CA3AF, 0xFF1A1A1A, 0xFF0A0A0A, Kind.NONE},
            {"Aurora", "Green and blue night lights", 0xFF4ADE80, 0xFF60A5FA, 0xFF0B1F24, 0xFF050F12, Kind.STARS},
            {"Rose Gold", "Warm pink shimmer", 0xFFFDA4AF, 0xFFFCD9B6, 0xFF2A1A1E, 0xFF140C0F, Kind.STARS},
            {"Desert Dune", "Wind-blown sand", 0xFFFBBF24, 0xFFFB923C, 0xFF2A2010, 0xFF140F07, Kind.FOG},
            {"Neon Tokyo", "Rainy neon streets", 0xFFF0ABFC, 0xFF22D3EE, 0xFF1B0F2E, 0xFF09051A, Kind.RAIN},
            {"Vaporwave", "Pastel drifting haze", 0xFFC084FC, 0xFF5EEAD4, 0xFF221336, 0xFF0E0719, Kind.FOG},
            {"Twilight", "Indigo dusk and early stars", 0xFF818CF8, 0xFFF9A8D4, 0xFF181630, 0xFF0A0916, Kind.STARS},
            {"Crimson", "Deep red embers", 0xFFDC2626, 0xFFFCA5A5, 0xFF230A0C, 0xFF0F0405, Kind.EMBER},
            {"Steel", "Brushed metal, no noise", 0xFF94A3B8, 0xFF38BDF8, 0xFF161B24, 0xFF0A0D12, Kind.NONE},
            {"Gold Rush", "Rising gold sparks", 0xFFEAB308, 0xFFFEF08A, 0xFF221C08, 0xFF110E04, Kind.EMBER},
    };

    /** Every theme: the Studio ones first, then the extra ones. */
    public static final List<Theme> ALL = build();

    private static List<Theme> build() {
        List<Theme> out = new ArrayList<>(BASE);
        for (Object[] d : EXTRA) {
            String name = (String) d[0];
            boolean dup = false;
            for (Theme t : BASE) if (t.name.equalsIgnoreCase(name)) dup = true;
            if (dup) continue;
            int accent = (Integer) d[2], bgTop = (Integer) d[4], bgBot = (Integer) d[5];
            int bg = blend(bgBot, bgTop, 0.55);
            out.add(new Theme("x_" + name.toLowerCase().replaceAll("[^a-z0-9]+", "_"), name, (String) d[1],
                    bg, blend(bg, 0xFFFFFFFF, 0.07), blend(bg, accent, 0.28), accent, (Integer) d[3], (Kind) d[6]));
        }
        return Collections.unmodifiableList(out);
    }

    private static int blend(int a, int b, double t) {
        int r = (int) ((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = (int) ((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** Finds a theme by its saved id, falling back to the first one. */
    public static Theme byId(String id) {
        if (id != null) for (Theme t : ALL) if (t.id.equalsIgnoreCase(id.trim())) return t;
        return ALL.get(0);
    }
}
