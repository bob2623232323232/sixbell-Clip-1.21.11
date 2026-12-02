package dev.sixbell.clips;

import java.util.HashMap;
import java.util.Map;

/** Rough map colour for a block, worked out from its id (no Minecraft classes, so it is easy to test). */
public final class BlockColors {
    private static final Map<String, Integer> CACHE = new HashMap<>();

    private static final String[] COLOR_NAMES = {"white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime",
            "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink"};
    private static final int[] COLOR_RGB = {0xE9ECEC, 0x8E8E86, 0x3E4447, 0x141519, 0x724728, 0xA12722, 0xF07613, 0xF8C527, 0x70B919,
            0x546D1B, 0x158991, 0x3AAFD9, 0x35399D, 0x792AAC, 0xBD44B3, 0xED8DAC};

    /** Blocks the terrain scan looks straight through (air, plants, rails, panes ...). Matched on the whole id. */
    private static final java.util.Set<String> SKIP_EXACT = java.util.Set.of("air", "cave_air", "void_air", "light", "barrier",
            "structure_void", "fire", "soul_fire", "cobweb", "tripwire", "tripwire_hook", "string", "redstone_wire", "vine",
            "glow_lichen", "sculk_vein", "kelp", "kelp_plant", "seagrass", "tall_seagrass", "fern", "large_fern", "short_grass",
            "tall_grass", "dead_bush", "bush", "firefly_bush", "leaf_litter", "hanging_roots", "lily_pad", "ladder", "iron_bars",
            "scaffolding", "chain", "end_rod", "lightning_rod", "flower_pot", "cave_vines", "cave_vines_plant", "twisting_vines",
            "weeping_vines", "bubble_column", "piston_head", "nether_sprouts", "crimson_roots", "warped_roots", "crimson_fungus", "warped_fungus", "moving_piston");

    /** ...and anything whose id contains one of these (flowers, crops, signs, buttons ...). */
    private static final String[] SKIP_PART = {"sapling", "propagule", "torch", "button", "_sign", "banner", "pressure_plate", "_pane",
            "poppy", "dandelion", "orchid", "allium", "azure_bluet", "tulip", "oxeye", "cornflower", "lily_of_the_valley", "wither_rose",
            "sunflower", "lilac", "rose_bush", "peony", "pitcher", "torchflower", "wildflowers", "pink_petals", "rail", "lever", "bamboo_sapling",
            "sugar_cane", "wheat", "carrots", "potatoes", "beetroots", "sweet_berry_bush", "brown_mushroom", "red_mushroom", "coral_fan",
            "coral_wall_fan", "_door", "trapdoor", "_fence", "_fence_gate", "_roots", "spore_blossom", "pointed_dripstone", "amethyst_cluster", "_bud", "candle"};

    private BlockColors() { }

    /** True for blocks the terrain scan should look straight through. */
    public static boolean skip(String id) {
        if (id.contains("leaves") || id.endsWith("_block") || id.endsWith("_planks") || id.endsWith("stairs") || id.endsWith("slab")
                || id.equals("snow") || id.endsWith("_mosaic")) return false;
        if (SKIP_EXACT.contains(id)) return true;
        for (String s : SKIP_PART) if (id.contains(s)) return true;
        return false;
    }

    public static int of(String id) {
        Integer c = CACHE.get(id);
        if (c == null) {
            c = compute(id);
            CACHE.put(id, c);
        }
        return c;
    }

    private static int compute(String id) {
        if (id.contains("water") || id.equals("bubble_column")) return 0x3F76E4;
        if (id.contains("lava") || id.contains("magma")) return 0xE8590C;
        for (int i = 0; i < COLOR_NAMES.length; i++) {
            if (id.startsWith(COLOR_NAMES[i] + "_") && (id.contains("wool") || id.contains("concrete") || id.contains("terracotta")
                    || id.contains("stained_glass") || id.contains("carpet") || id.contains("shulker") || id.contains("bed") || id.contains("candle")))
                return id.contains("terracotta") ? mul(COLOR_RGB[i], 0.72f) : COLOR_RGB[i];
        }
        if (id.equals("grass_block")) return 0x5D9B3A;
        if (id.contains("mycelium")) return 0x6F6369;
        if (id.contains("podzol")) return 0x5B4A2A;
        if (id.contains("dirt") || id.contains("mud") || id.contains("rooted")) return 0x866043;
        if (id.contains("snow")) return 0xF3FAFA;
        if (id.contains("ice")) return 0x91B7F2;
        if (id.contains("red_sand")) return 0xBE6621;
        if (id.contains("sand") && !id.contains("stone")) return 0xDBCF9F;
        if (id.contains("sandstone")) return 0xD9CB95;
        if (id.contains("gravel")) return 0x857F7E;
        if (id.contains("bedrock")) return 0x3A3A3A;
        if (id.contains("deepslate")) return 0x4A4A50;
        if (id.contains("netherrack") || id.contains("nether_brick")) return 0x6F3735;
        if (id.contains("soul")) return 0x514135;
        if (id.contains("basalt") || id.contains("blackstone")) return 0x3C3A42;
        if (id.contains("end_stone")) return 0xDDDFA5;
        if (id.contains("obsidian")) return 0x150F26;
        if (id.contains("purpur")) return 0xA97DA9;
        if (id.contains("terracotta")) return 0x985E43;
        if (id.contains("leaves") || id.contains("azalea")) return id.contains("cherry") ? 0xE8A8C7 : 0x3E7B2E;
        if (id.contains("moss")) return 0x59712B;
        if (id.contains("cherry")) return 0xE3B5B0;
        if (id.contains("spruce")) return 0x6C4F2D;
        if (id.contains("birch")) return 0xD7CB8D;
        if (id.contains("jungle")) return 0xA07250;
        if (id.contains("acacia")) return 0xBA683B;
        if (id.contains("dark_oak")) return 0x4B3217;
        if (id.contains("mangrove")) return 0x773B34;
        if (id.contains("crimson")) return 0x8A3A57;
        if (id.contains("warped")) return 0x2D8A83;
        if (id.contains("log") || id.contains("wood") || id.contains("planks") || id.contains("oak")) return 0x9C7F4E;
        if (id.contains("coal") || id.contains("iron") || id.contains("copper") || id.contains("gold") || id.contains("redstone")
                || id.contains("lapis") || id.contains("diamond") || id.contains("emerald") || id.contains("ore")) return 0x7E7E7E;
        if (id.contains("glass")) return 0xB6D8E8;
        if (id.contains("brick")) return 0x966C5A;
        if (id.contains("tuff") || id.contains("andesite") || id.contains("calcite")) return 0x808078;
        if (id.contains("granite")) return 0x956756;
        if (id.contains("diorite")) return 0xBDBDBD;
        if (id.contains("stone") || id.contains("cobble")) return 0x7D7D7D;
        // anything else: a stable muted colour from the name
        int h = id.hashCode();
        float hue = ((h >>> 3) & 1023) / 1023f;
        return java.awt.Color.HSBtoRGB(hue, 0.35f, 0.7f) & 0xFFFFFF;
    }

    private static int mul(int rgb, float f) {
        return ((int) ((rgb >> 16 & 255) * f) << 16) | ((int) ((rgb >> 8 & 255) * f) << 8) | (int) ((rgb & 255) * f);
    }
}
