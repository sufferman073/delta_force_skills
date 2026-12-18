package com.rzy.dealt_force_skills.client;

import com.rzy.dealt_force_skills.character.philosopher.Physique;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

final class PhilosopherGuide {
    static final int INK = 0xFF101923, PAPER = 0xFFF4F5EF, MUTED = 0xFFB4C6D6;
    record Style(int color, String title, String trait, String second, String fourth, String peak, String clip,
                 String start, String link, String finish) { }
    static final Style[] STYLES = {
        new Style(0xFF8DE5BC, "森之妖精", "摔后收招快 · 跨系劳动", "妖精摔跤", "王之受身", "王之境界", "royal_roll",
                "[G] 近身抓取", "按住 [F]+[S] 站稳", "[A] 连摔 / [J] 后撤"),
        new Style(0xFFCE9BFF, "擒拿压制", "后退拖拽 · 成组搬运", "暗黑束缚", "深邃黑暗幻想", "暗黑领域", "exert",
                "[G] 抓住敌人", "按住 [F]+[B] 拖拽", "拖拽中长按 [U] 绞锁"),
        new Style(0xFFFF9462, "碎岩重击", "蓄力更快 · 地面冲击", "培根粉碎拳", "肌肉震荡", "肉体熔炉", "crush",
                "Lv.2 空手或持镐", "对准敌人或天然石材，按住 [F] 0.8 秒", "[A] 或 [C] 粉碎"),
        new Style(0xFF58D7FC, "极限适应", "墙内储能 · 水下救援", "魔男潜袭", "魔男之境", "超越极限", "exit",
                "面墙按住 [F]", "[G] 潜入实墙", "[A] 灌伤 / [J] 穿墙"),
        new Style(0xFF72ECF0, "鬼步借势", "保留惯性 · 连续借力", "鬼步瞬身", "极限鬼步连击", "无限鬼步", "elbow",
                "疾跑移动 · 25 动量入鬼步", "近身 [C] 肘击 / [F] 瞬身", "命中后 [C] 抓取 → [C] 摔"),
        new Style(0xFFFFD464, "自由节奏", "交替动作 · 节奏减耗", "香蕉旋风", "自由律动", "自由狂欢", "cyclone",
                "双手空置，避开抓取目标", "按住 [G] 起舞，可移动", "Lv.2 [F] 或 [C] 旋风"),
        new Style(0xFFB6DC70, "不动之躯", "扎根抗击退 · 推动横排", "不动之躯", "工程重压", "肉体巨构", "pressure",
                "空手 [S]+[F]", "静止 0.6 秒扎根", "[A] 正面重压 · [J] 解除"),
        new Style(0xFFABC5FF, "精准还击", "延长受身 · 借力破防", "结构破击", "借力还施", "极致精修", "parry",
                "空手按住 [F]", "迎击前按住 [U]", "受身后 [A] 破防 / [G] 反摔")
    };

    static KeyMapping binding(char key) {
        var options = Minecraft.getInstance().options;
        return switch (key) {
            case 'F' -> KeybindRegister.activeKey(2);
            case 'G' -> KeybindRegister.activeKey(1);
            case 'C' -> KeybindRegister.CORE_SKILL;
            case 'W' -> options.keyUp;
            case 'A' -> options.keyAttack;
            case 'U' -> options.keyUse;
            case 'J' -> options.keyJump;
            case 'S' -> options.keyShift;
            case 'B' -> options.keyDown;
            case 'L' -> options.keyLeft;
            case 'R' -> options.keyRight;
            case 'T' -> options.keySprint;
            default -> null;
        };
    }

    static String keys(String text) {
        int cursor = 0;
        StringBuilder result = new StringBuilder();
        while (cursor < text.length()) {
            int open = text.indexOf('[', cursor);
            if (open < 0 || open + 2 >= text.length()) break;
            KeyMapping mapping = binding(text.charAt(open + 1));
            result.append(text, cursor, open).append('[').append(mapping == null || mapping.isUnbound()
                    ? "未绑定" : mapping.getTranslatedKeyMessage().getString()).append(']');
            cursor = open + 3;
        }
        return result.append(text, cursor, text.length()).toString();
    }

    static String conflict() {
        String slots = "GFC";
        for (int index = 0; index < slots.length(); index++) {
            KeyMapping skill = binding(slots.charAt(index));
            if (skill == null || skill.isUnbound()) return "技能未绑定 · 请检查控制设置";
            for (char code : "GFCAUJSBLRTW".toCharArray()) {
                KeyMapping other = binding(code);
                if (skill != other && other != null && skill.same(other)) return "按键冲突 " + skill.getTranslatedKeyMessage().getString() + " · 请改键";
            }
        }
        return "";
    }

    private static String next(CompoundTag data, String route) {
        return switch (route) {
            case "bind" -> "拖拽中 · 长按 [U] 转绞锁";
            case "drag" -> "按住 [B]+[F] 拖拽  [J] 打桩";
            case "prepare" -> "站稳 [S]+[F] 妖精  [J] 打桩";
            case "enter" -> "面墙 [F]+[G] 啊踏浪";
            case "anchor" -> "保持 [S]+[F] 扎根";
            case "sidestep" -> "疾跑移动 + [F] 瞬身";
            case "pursuit" -> "[G] 追身抓取";
            case "dive" -> "快速游泳 · 对准目标 [F] 潜袭";
            case "fairy" -> "[A] 连摔  [U] 投掷  [J] 撤";
            case "slam" -> data.getBoolean("force") ? "[A] 强摔  长按 [U] 绞锁" : "[A] 抱摔  [B]+[A] 背摔";
            case "suplex" -> "[B]+[A] 背摔";
            case "wall_slam" -> "面墙 [F]+[A] 墙壁摔";
            case "tap" -> "松 [U] 投掷 / 长按绞锁";
            case "toss" -> "[U] 投掷";
            case "free", "carry" -> "[G] 放下";
            case "fantasy" -> "[F]+[S]+[U] 压制";
            case "choke" -> "松开 [U] 结束绞锁";
            case "storm" -> "[C] 风暴炸弹摔";
            case "bomb" -> "[C] 炸弹摔";
            case "driver" -> "[F]+[J] 打桩  长按 [U] 绞锁";
            case "wall" -> "[J] 穿墙  [A] 灌伤  [G] 返回";
            case "roll", "roll_counter" -> "[F]+[A] 翻滚反击";
            case "royal" -> "[S]+方向+[T] 王之受身";
            case "chain" -> "跑+[J] 膝撞 / [S] 滑扫 ×" + data.getInt("links");
            case "step" -> "近身 [C] 鬼步肘击";
            case "dance" -> "[F] 或 [C] 香蕉旋风";
            case "beat" -> "节奏 ×" + data.getInt("rhythm") + " · 换招减耗";
            case "reverse" -> "对准敌人 [G] 反摔";
            case "break", "ginkaku_break" -> "[A] 破防  [G] 借力反摔";
            case "guard" -> data.getInt("window") > 0 ? "按住 [U] 精准受身" : "按住 [U] 格挡";
            case "press", "gosaku_press" -> "已扎根  [A] 工程重压";
            case "bacon_punch" -> "[A] 粉碎拳";
            case "bacon_quake" -> "[A] 肌肉震荡";
            case "heavy_punch" -> "[A] 重拳  按住 [U] 格挡";
            case "low_kick" -> "[S]+[A] 下段扫踢";
            case "uppercut" -> "[A] 升龙拳";
            case "charged_strike" -> "[A] 蓄力重击";
            case "recover" -> data.getInt("window") <= 8 ? "收招 · 可预输入" : "收招中";
            default -> {
                String hint = data.getString("hint");
                if (data.getBoolean("held")) yield hint.contains("挣脱") ? "[F] 爆发挣脱" : hint;
                if (hint.isBlank()) yield data.getBoolean("force") ? "按住 [F] 蓄力" : "[G] 掌握  按住 [F] 发力";
                yield hint.replace("抓取", "[G] 抓取").replace("格挡", "[U] 格挡").replace("左键", "[A]").replace("右键", "[U]");
            }
        };
    }

    static void fit(GuiGraphics graphics, String text, int left, int top, int room, int color) {
        var font = Minecraft.getInstance().font;
        float scale = Math.min(1, room / (float)Math.max(1, font.width(text)));
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, text, 0, 0, color, false);
        graphics.pose().popPose();
    }

    private static void label(GuiGraphics graphics, String text, int top, int room, int color) {
        var font = Minecraft.getInstance().font;
        float scale = Math.min(1, room / (float)Math.max(1, font.width(text)));
        graphics.pose().pushPose();
        graphics.pose().translate(0, top, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, text, 0, 0, color, true);
        graphics.pose().popPose();
    }

    private record HudLayout(int left, int top, int width, float scale, float icons) {}

    private static HudLayout layout(GuiGraphics graphics, int anchorX, int anchorY, int slot) {
        float icons = ClientHudLayout.buttonScale();
        float scale = Mth.clamp(icons, 1F, 1.4F);
        if (Minecraft.getInstance().getWindow().getGuiScale() < 1.5) scale = 1.5F;
        int width = Math.min(90, (int)((graphics.guiWidth() - 8) / scale));
        int left = Mth.clamp(anchorX, 2, graphics.guiWidth() - (int)(width * scale) - 2);
        int bottom = Math.round(anchorY + slot - (slot + 9) * icons) - 2;
        int staminaLeft = Math.round(graphics.guiWidth() / 2 + 91 + ClientHudLayout.staminaXOffset()
                - StaminaBarRenderer.WIDTH * ClientHudLayout.staminaScale());
        int staminaTop = Math.round(graphics.guiHeight() - 48 + ClientHudLayout.staminaYOffset()
                + StaminaBarRenderer.HEIGHT * (1 - ClientHudLayout.staminaScale()));
        var player = Minecraft.getInstance().player;
        if (player != null && (player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER) || player.getAirSupply() < player.getMaxAirSupply())) staminaTop -= 10;
        if (player != null && player.isPassenger()) staminaTop -= 10;
        if (left + width * scale > staminaLeft && left < graphics.guiWidth() / 2 + 91 + ClientHudLayout.staminaXOffset()
                && bottom > staminaTop && bottom - 23 * scale < staminaTop + 7 * ClientHudLayout.staminaScale()) bottom = staminaTop - 2;
        int top = Mth.clamp(bottom - Math.round(23 * scale), 1, graphics.guiHeight() - Math.round(23 * scale));
        return new HudLayout(left, top, width, scale, icons);
    }

    static int chatBottom(GuiGraphics graphics, int chatX, int chatY, int anchorX, int anchorY, int slot) {
        var chat = Minecraft.getInstance().gui.getChat();
        var hud = layout(graphics, anchorX, anchorY, slot);
        if (chatX > hud.left + hud.width * hud.scale || chatX + chat.getWidth() + 8 < hud.left) return chatY;
        int baseline = graphics.guiHeight() - 40;
        int limit = hud.top - 4;
        if (limit < 12 || limit >= baseline || limit + 23 * hud.scale < baseline - chat.getHeight() * chat.getScale()) return chatY;
        return Math.min(chatY, baseline - (int)Math.ceil((baseline - limit) * chat.getScale()));
    }

    static void drawHud(GuiGraphics graphics, CompoundTag data, int elapsed, int anchorX, int anchorY, int slot) {
        if (Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.ChatScreen) return;
        int form = Mth.clamp(data.getInt("form"), 0, 7), color = STYLES[form].color();
        var hud = layout(graphics, anchorX, anchorY, slot);
        int width = hud.width, left = hud.left, top = hud.top;
        float scale = hud.scale, icons = hud.icons;
        int remaining = Math.max(0, data.getInt("window") - Math.max(0, elapsed));
        String route = data.getString("route");
        boolean expired = data.getInt("window") > 0 && remaining == 0;
        String hint = expired ? "" : data.contains("nextAction") && !route.equals("dance")
                ? keys("[C] ") + data.getString("nextTitle") : keys(next(data, route));
        if (route.isEmpty() && data.getString("hint").isEmpty() && !data.getBoolean("force") && !data.contains("nextAction")) hint = "";
        String warning = conflict();
        if (!warning.isEmpty()) hint = warning;
        if (data.getBoolean("queued")) hint = "已缓存 · " + hint;
        String timer = remaining > 0 ? ((remaining + 1) / 2 / 10) + "." + ((remaining + 1) / 2 % 10) + "s" : "";
        int span = Math.max(1, data.getInt("span"));
        float progress = remaining > 0 ? (float)remaining / span : data.getInt("full") > 0
                ? (float)data.getInt("wind") / data.getInt("full") : data.getInt("momentum") / 100F;
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        graphics.pose().scale(scale, scale, 1);
        String status = Physique.FORMS[form] + "  动量 " + data.getInt("momentum")
                + (data.getInt("rhythm") > 0 ? "  节拍 " + data.getInt("rhythm") : "");
        label(graphics, status, hint.isEmpty() ? 10 : 0, width, color);
        if (!hint.isEmpty()) label(graphics, hint + (timer.isEmpty() ? "" : "  " + timer), 10, width,
                remaining > 0 && remaining < 6 ? 0xFFFFBB8A : PAPER);
        int bar = Math.min(width, Math.round((slot * 3 + 24) * icons / scale));
        graphics.fill(0, 21, bar, 23, 0x990B1420);
        graphics.fill(0, 21, Math.round(bar * Mth.clamp(progress, 0, 1)), 23, color);
        graphics.pose().popPose();
    }
}
