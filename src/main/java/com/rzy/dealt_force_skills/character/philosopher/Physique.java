package com.rzy.dealt_force_skills.character.philosopher;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;

public final class Physique {
    public static final String[] FORMS = {"比利王", "VAN", "畑山培根", "魔男", "木吉和也", "香蕉君", "镰田吾作", "银阁"};
    static final String[] VOICES = {"billy", "van", "bacon", "manan", "kazuya", "banana", "gosaku", "ginkaku"};
    static final int[] GOALS = {0, 15, 128, 2400, 2000, 64, 256, 10};

    private Physique() { }

    public static boolean crushPick(int form, int rank, ItemStack mainHand) {
        return form == 2 && rank >= 2 && mainHand.is(ItemTags.PICKAXES);
    }

    static double cast(double size) { return size * 2.5; }
    static int reach(int distance) { return distance * 3; }
    static double reach(double distance) { return distance * 3; }
    static double reachSquared(double distance) { return reach(distance) * reach(distance); }

    public static int level(double points) {
        return points >= 3000 ? 5 : points >= 1500 ? 4 : points >= 650 ? 3 : points >= 200 ? 2 : 1;
    }

    static double strain(int total) { return 1 - (total - 8) * 0.015; }
    static double praise(int total) { return total / 160.0; }
    static double discipline(int total) { return 0.1 + total / 80.0; }
    static double tolerance(int total) { return total / 80.0; }
    static double repeat(int count) { return Math.max(0.1, 1 - count * 0.1); }

    static double attackRatio(String key) {
        int percent = switch (key) {
            case "choke", "whirlwind_palm" -> 80;
            case "low_kick", "slide_sweep" -> 100;
            case "heavy_punch", "pounce" -> 120;
            case "roll_counter", "wall_exit" -> 150;
            case "uppercut", "dash_elbow" -> 180;
            case "slam", "throw", "reversal" -> 200;
            case "bacon_quake", "gosaku_press" -> 220;
            case "ginkaku_break", "manan_dive" -> 250;
            case "suplex", "wall_slam", "diving_slam" -> 300;
            case "charged_strike", "flying_knee" -> 350;
            case "bacon_punch" -> 450;
            case "billy_wrestle", "express" -> 500;
            case "van_fantasy" -> 650;
            case "powerbomb" -> 800;
            case "piledriver" -> 1000;
            case "storm" -> 2500;
            default -> 80;
        };
        return Math.max(80, percent) / 100.0;
    }
}
