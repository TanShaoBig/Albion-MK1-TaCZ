package cn.tanshao.albionmk1;

import com.tacz.guns.client.model.BedrockAttachmentModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;

import java.util.ArrayList;
import java.util.List;

/** Only the selected digits write vertices to the division buffer. */
final class OpticReadout {
    private static final String[] SYMBOLS = symbols();
    private static final BedrockPart[] GLYPHS = new BedrockPart[SYMBOLS.length];
    private static BedrockAttachmentModel last;
    private static BedrockPart screen;

    private static String[] symbols() {
        List<String> names = new ArrayList<>(List.of("zoom_3", "zoom_7", "ammo_unit", "ammo_low",
                "ammo_empty", "range_unit", "range_miss"));
        for (String column : List.of("ammo_0_", "ammo_1_", "range_0_", "range_1_", "range_2_"))
            for (int i = 0; i <= 9; i++) names.add(column + i);
        return names.toArray(String[]::new);
    }

    static boolean visible(int index, int power, int ammo, int metres) {
        boolean count = ammo >= 0 && ammo <= 99;
        return switch (index) {
            case 0 -> power == 3;
            case 1 -> power == 7;
            case 2 -> count && ammo > 5;
            case 3 -> ammo > 0 && ammo <= 5;
            case 4 -> ammo == 0;
            case 5 -> metres >= 0;
            case 6 -> metres == 0;
            default -> {
                int column = (index-7)/10;
                int digit = (index-7)%10;
                int value = column < 2 ? ammo : metres;
                int divisor = switch (column) { case 0, 2 -> 1; case 1, 3 -> 10; default -> 100; };
                yield (column < 2 ? count : metres > 0) && value/divisor%10 == digit;
            }
        };
    }

    static void display(BedrockAttachmentModel model, int power, int ammo, int metres) {
        if (last != model) {
            last = model;
            screen = model.getNode("division_3");
            for (int i = 0; i < SYMBOLS.length; i++) GLYPHS[i] = model.getNode(SYMBOLS[i] + "_illuminated");
        }
        if (screen != null) {
            screen.visible = power > 0;
            if (!screen.visible) return;
        }
        for (int i = 0; i < GLYPHS.length; i++) {
            if (GLYPHS[i] != null) GLYPHS[i].visible = visible(i, power, ammo, metres);
        }
    }

    static void clear() {
        last = null;
        screen = null;
        java.util.Arrays.fill(GLYPHS, null);
    }
}
