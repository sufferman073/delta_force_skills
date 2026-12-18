package com.rzy.dealt_force_skills.client;

import com.mojang.math.Axis;
import com.rzy.dealt_force_skills.character.philosopher.Physique;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import static com.rzy.dealt_force_skills.character.philosopher.Philosopher.*;
import static com.rzy.dealt_force_skills.client.PhilosopherClient.*;
import static com.rzy.dealt_force_skills.client.PhilosopherGuide.*;

final class Nippori extends Screen {
    private static final String[] TABS = {"形态", "练习", "成长", "传承", "工艺"};
    private static final String[] GOALS = {"初始", "搬运实体 /15", "镐铲挖掘 /128", "涉水熔岩冰冻秒 /120", "疾跑格 /2000", "收获作物 /64", "放置 /256", "修理回收酿造 /10"};
    private static final String[] GIFTS = {"", "动物运输", "粉碎研磨", "水下救援", "蓄力纵跃", "农业协作", "铺设搬运", "维修回收"};
    private static final String[] PRACTICE = {"招牌连段", "徒手起势", "抓取摔投", "格挡反制", "墙体潜伏", "核心终结", "施工搬运", "材料加工"};
    private static final String[][] DRILLS = {
        {"punch", "空手 [F] 发力 → [C] 重拳", "瞄准原目标 [C] 追身抓取", "[C] 抱摔 / 后退 [C] 背摔"},
        {"heavy", "对准近身敌人 [G]", "[A] 抱摔 / [B]+[A] 背摔", "或按住 [F]+[J] 打桩"},
        {"guard", "空手按住 [F]", "受击前按 [U] 正面防御", "受身后 1.2 秒内 [C] 反制"},
        {"enter", "面向有出口的实墙", "按住 [F] 后 [G] 入墙", "[J] 穿越 / [A] 冲击 / [G] 返回"},
        {"drop", "空闲时 [C] 肉体解放", "近身 [G] 抓住敌人", "上方留空 · [C] 风暴炸弹摔"},
        {"build", "吾作 · 持建材对地 [G] 铺设", "[S]+空手 [G] 选邻排", "松潜行 [G] 放下 / 潜行取消"},
        {"grind", "主手原料 · 工艺页查看产物", "[S]+[G] 开始 · 保持静止", "再按 [G] 取消 · 材料保留"}
    };
    private int tab, clock, lesson, focus = Math.max(0, Math.min(7, snapshot().getInt("form")));
    private int left, top, wide, tall, rail, body, room, zoom = 1;
    private Button apply;
    Nippori() { super(Component.literal("新日暮里")); }
    @Override public boolean isPauseScreen() { return false; }
    CompoundTag preview = snapshot().copy();
    private int refresh, catalogPage;
    private final List<Craft> catalog = craftCatalog();
    private int catalogPages() { return (catalog.size() + 9) / 10; }
    private String[] catalogRows() {
        List<String> lines = new ArrayList<>();
        lines.add("固定工艺  " + catalogPage + "/" + catalogPages() + " · 潜行掌握 · 不要求已持有");
        lines.add("银阁：副手放材料修理，空副手按剩余耐久回收");
        int start = (catalogPage - 1) * 10;
        for (Craft recipe : catalog.subList(start, Math.min(start + 10, catalog.size()))) {
            String input = Component.translatable(recipe.input()).getString();
            String output = Component.translatable(recipe.output()).getString();
            String result = recipe.branch() == 7 ? " · 材料 " + output : " → " + output + " ×" + recipe.amount();
            lines.add(Physique.FORMS[recipe.branch()] + " " + recipe.rank() + "  " + input + result);
        }
        lines.add("工位与工业配方请用随身查询 · 目录不含随机奖励");
        return lines.toArray(String[]::new);
    }
    @Override public void tick() {
        clock++;
        if (tab == 4) {
            if (refresh++ % 20 == 0) send(12);
        } else refresh = 0;
    }
    private String skill(int branch) { return Physique.FORMS[branch] + " Lv." + preview.getInt("skill" + branch); }
    private String[] production() {
        if (catalogPage > 0) return catalogRows();
        String output = preview.contains("product") ? Component.translatable(preview.getString("product")).getString()
                + " ×" + preview.getInt("quantity") + " · 余物 " + preview.getInt("remains") : "—";
        String stock = "随身配方 · 主手同类 " + preview.getInt("stock") + " 份 · 每秒更新";
        String cost = preview.contains("previewCost") ? String.format(Locale.ROOT, " · 体力 %.2f", preview.getDouble("previewCost")) : "";
        return new String[]{stock, preview.getString("recipe") + cost, "基础产物：" + output,
                preview.getString("reason")};
    }
    private String selectedSkills() {
        var names = new java.util.StringJoiner(" / ");
        for (int index = 1; index < 8; index++) if ((snapshot().getInt("legacy") & 1 << index) != 0) names.add(Physique.FORMS[index]);
        return names.length() == 0 ? "未选择" : names.toString();
    }

    private int accent() { return STYLES[focus].color(); }
    private boolean open(int index) { return index == snapshot().getInt("form") || snapshot().getBoolean("open" + index); }
    private String goal() {
        int count = snapshot().getInt("count" + focus);
        return (focus == 3 ? count / 20 : count) + " " + GOALS[focus]
                + (focus == 3 ? " 或群系 " + snapshot().getInt("biomes") + "/3" : focus == 5 ? " 或食物 " + snapshot().getInt("foods") + "/8" : "");
    }
    private Button button(String label, int x, int y, int span, int height, BooleanSupplier selected, Runnable click) {
        return addRenderableWidget(new Button(x, y, span, height, Component.literal(label), ignored -> click.run(), message -> message.get()) {
            @Override public void renderWidget(GuiGraphics graphics, int mx, int my, float partial) {
                boolean marked = selected.getAsBoolean();
                int fill = !active ? 0xFF1B2835 : marked ? accent() : isHoveredOrFocused() ? 0xFF40566A : 0xFF243647;
                graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), fill);
                String title = getMessage().getString();
                int inset = Math.max(3, (getWidth() - font.width(title)) / 2);
                fit(graphics, title, getX() + inset, getY() + (getHeight() - 8) / 2,
                        getWidth() - 6, !active ? MUTED : marked ? INK : PAPER);
                if (isHoveredOrFocused()) graphics.fill(getX(), getY() + getHeight() - 1, getX() + getWidth(), getY() + getHeight(), PAPER);
            }
        });
    }
    private void visit(int page) { tab = page; clock = refresh = 0; rebuildWidgets(); }
    @Override public void renderBackground(GuiGraphics graphics, int mx, int my, float partial) { }
    @Override protected void init() {
        zoom = minecraft.getWindow().getGuiScale() < 1.5 && width >= 640 && height >= 480 ? 2 : 1;
        wide = Math.min(width / zoom - 12, 458); tall = Math.min(height / zoom - 12, 272);
        left = (width / zoom - wide) / 2; top = (height / zoom - tall) / 2;
        rail = Math.min(114, wide / 4 + 2); body = left + rail + 14; room = wide - rail - 22;
        int stride = (wide - 14) / TABS.length;
        for (int index = 0; index < TABS.length; index++) {
            int page = index;
            button(TABS[index], left + 7 + stride * index, top + 26, stride - 2, 17, () -> tab == page, () -> visit(page));
        }
        button("×", left + wide - 23, top + 5, 15, 15, () -> false, this::onClose);
        apply = null;
        if (tab <= 2) {
            int step = (tall - 55) / 8;
            for (int index = 0; index < 8; index++) {
                int choice = index;
                String label = tab == 1 ? PRACTICE[index] : (index == snapshot().getInt("form") ? "◆ " : open(index) ? "" : "· ") + Physique.FORMS[index];
                button(label, left + 7, top + 49 + step * index, rail, step - 2,
                        () -> (tab == 1 ? lesson : focus) == choice, () -> {
                            if (tab == 1) lesson = choice;
                            else focus = choice;
                            clock = 0;
                        });
            }
            if (tab == 0) {
                button("练习连段", body, top + tall - 29, room / 2 - 2, 20, () -> false, () -> { lesson = 0; visit(1); });
                apply = button("切换形态", body + room / 2 + 2, top + tall - 29, room / 2 - 2, 20, () -> true, () -> {
                    if (canApply()) { send(FORM + focus); onClose(); }
                });
            } else if (tab == 1) {
                button("重播", body, top + tall - 28, 50, 18, () -> false, () -> clock = 0);
                button("下一招  >", body + room - 76, top + tall - 28, 76, 18, () -> false, () -> { lesson = (lesson + 1) % 8; clock = 0; });
            }
        } else if (tab == 3) {
            int cell = (wide - 24) / 2;
            for (int index = 1; index < 8; index++) {
                int branch = index;
                button(Physique.FORMS[branch] + "  /  " + GIFTS[branch], left + 10 + (index - 1) % 2 * cell,
                        top + 85 + (index - 1) / 2 * 25, cell - 4, 21, () -> (snapshot().getInt("legacy") & 1 << branch) != 0,
                        () -> send(30 + branch)).active = snapshot().getInt("total") == 40;
            }
        } else {
            button("随身", left + 10, top + tall - 27, 60, 18, () -> catalogPage == 0, () -> { catalogPage = refresh = 0; });
            button("目录 >", left + wide - 86, top + tall - 27, 76, 18, () -> catalogPage > 0, () -> catalogPage = catalogPage % catalogPages() + 1);
        }
    }
    private boolean canApply() {
        return open(focus) && focus != snapshot().getInt("form") && snapshot().getInt("switch") == 0
                && snapshot().getInt("pending") == 0 && !snapshot().getBoolean("wall") && !snapshot().getBoolean("grip") && !snapshot().getBoolean("held");
    }
    @Override public void render(GuiGraphics graphics, int mx, int my, float partial) {
        graphics.fill(0, 0, width, height, 0x9D040910);
        graphics.pose().pushPose();
        graphics.pose().scale(zoom, zoom, 1);
        graphics.fill(left - 2, top - 2, left + wide + 2, top + tall + 2, 0xFF405465);
        graphics.fillGradient(left, top, left + wide, top + tall, 0xFF182734, INK);
        graphics.fill(left, top, left + wide, top + 2, accent());
        fit(graphics, "新日暮里", left + 9, top + 9, 61, PAPER);
        fit(graphics, "◆  " + Physique.FORMS[snapshot().getInt("form")] + "    /    总等级 " + snapshot().getInt("total") + " / 40", left + 83, top + 9, wide - 113, accent());
        if (apply != null) {
            apply.active = canApply();
            apply.setMessage(Component.literal(focus == snapshot().getInt("form") ? "当前形态" : !open(focus) ? "尚未解锁" : apply.active ? "切换形态" : "暂不可换"));
        }
        if (tab == 0) profile(graphics);
        if (tab == 1) lesson(graphics, partial);
        if (tab == 2) growth(graphics);
        if (tab == 3) {
            fit(graphics, "技艺传承    /    " + selectedSkills(), left + 11, top + 55, wide - 22, accent());
            fit(graphics, "八人均达 Lv.5 后，可为当前形态选择两项 · 再按取消", left + 11, top + 69, wide - 22, PAPER);
            fit(graphics, "继承 Lv.2 生产技艺，不叠加战斗属性。", left + 11, top + 193, wide - 22, MUTED);
        }
        if (tab == 4) crafts(graphics);
        super.render(graphics, mx / zoom, my / zoom, partial);
        graphics.pose().popPose();
    }
    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return super.mouseClicked(mouseX / zoom, mouseY / zoom, button);
    }
    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(mouseX / zoom, mouseY / zoom, button);
    }
    private void profile(GuiGraphics graphics) {
        Style style = STYLES[focus];
        int points = snapshot().getInt("points" + focus), level = Physique.level(points);
        int banner = top + 50;
        graphics.fillGradient(body, banner, body + room, banner + 63, 0xFF283C50, 0xFF1A2836);
        graphics.fill(body, banner, body + 2, banner + 63, accent());
        fit(graphics, Physique.FORMS[focus] + "  Lv." + level, body + 10, banner + 9, room / 2 - 10, PAPER);
        fit(graphics, style.title(), body + room / 2, banner + 9, room / 2 - 8, accent());
        fit(graphics, style.trait(), body + 10, banner + 26, room - 18, MUTED);
        fit(graphics, keys("[C] 优先续招 · 无招时解放"), body + 10, banner + 44, room - 18, accent());
        int line = banner + 71;
        fit(graphics, "顿悟    " + points + " / 3000", body + 2, line, room, PAPER);
        graphics.fill(body, line + 13, body + room, line + 16, 0xFF334453);
        graphics.fill(body, line + 13, body + room * Math.min(points, 3000) / 3000, line + 16, accent());
        fit(graphics, "II  " + style.second() + "    IV  " + style.fourth(), body + 2, line + 24, room - 3, MUTED);
        fit(graphics, !open(focus) ? goal() : snapshot().getInt("switch") > 0 ? "转换等待  " + (snapshot().getInt("switch") + 19) / 20 + " 秒"
                : "转换 1 秒  /  脱战 5 秒  /  冷却 15 秒", body + 2, line + 42, room - 3, accent());
    }
    private void lesson(GuiGraphics graphics, float partial) {
        Style style = STYLES[focus];
        String[] drill = lesson == 0 ? new String[]{style.clip(), style.start(), style.link(), style.finish()} : DRILLS[lesson - 1];
        int stage = clock / 28 % 3;
        fit(graphics, Physique.FORMS[focus] + "  /  " + PRACTICE[lesson], body, top + 54, room, accent());
        graphics.fill(body, top + 72, body + 60, top + 161, 0xFF1D3040);
        mannequin(graphics, body + 30, top + 116, drill[0], (clock + partial) % 84 / 84F);
        for (int index = 0; index < 3; index++) {
            int row = top + 72 + index * 31;
            graphics.fill(body + 64, row, body + room, row + 27, stage == index ? 0xFF354A5D : 0xFF1D2A38);
            graphics.fill(body + 64, row, body + 66, row + 27, stage == index ? accent() : 0xFF394B5E);
            fit(graphics, "0" + (index + 1), body + 69, row + 9, 13, stage == index ? accent() : MUTED);
            fit(graphics, keys(drill[index + 1]), body + 86, row + 9, room - 90, stage == index ? PAPER : MUTED);
        }
        graphics.fill(body, top + 164, body + (clock % 84) * room / 84, top + 166, accent());
        String note = switch (lesson) {
            case 0 -> new String[]{"Lv.2 · 松开方向键，[U] 改投掷", "Lv.2 · 拖拽中按住 [U] 转绞锁", "Lv.3 铁矿 · Lv.4 金矿，原地潜行俯视可震荡", "Lv.4 · 墙内发力可沿墙换位", "Lv.4 · 80 动量开 5 秒连段 · 瞬身需 40", "Lv.4 · 交替累积 5 拍强化旋风", "Lv.4 · 先站稳再出手", "Lv.2 · 对准近身攻击者"}[focus];
            case 2 -> "发力后点放 [U] 强投，长按转绞锁";
            case 6 -> "空副手持镐铲，潜行低头整地、抬头回收";
            case 7 -> "副手配材料修理；空副手回收";
            default -> "＋ 同时按住    /    按顺序执行亮起的步骤";
        };
        fit(graphics, conflict().isEmpty() ? keys(note) : conflict(), body, top + 176, room, MUTED);
    }
    private void growth(GuiGraphics graphics) {
        Style style = STYLES[focus];
        int points = snapshot().getInt("points" + focus);
        fit(graphics, open(focus) ? Physique.FORMS[focus] + "   /   顿悟 " + points : goal(), body, top + 53, room, accent());
        String[] names = {style.title(), style.second(), "公共体术强化", style.fourth(), "专精完整形态", style.peak()};
        int[] marks = {0, 200, 650, 1500, 3000, 3000};
        int step = (tall - 82) / 6;
        for (int index = 0; index < 6; index++) {
            int row = top + 72 + index * step;
            boolean reached = open(focus) && points >= marks[index] && (index < 5 || snapshot().getInt("form") == focus && snapshot().getInt("rank") == 6);
            graphics.fill(body + 4, row, body + 6, row + step, reached ? accent() : 0xFF354A5D);
            graphics.fill(body + 1, row + 4, body + 9, row + 12, reached ? accent() : MUTED);
            fit(graphics, "Lv." + (index + 1), body + 16, row + 4, 28, reached ? accent() : MUTED);
            fit(graphics, names[index], body + 51, row + 4, room - 111, PAPER);
            fit(graphics, index == 5 ? "解放期间" : marks[index] + " 点", body + room - 54, row + 4, 53, MUTED);
        }
    }
    private void crafts(GuiGraphics graphics) {
        String[] rows = production();
        if (catalogPage == 0) {
            int first = left + 11, usable = wide - 22;
            graphics.fill(left + 7, top + 49, left + wide - 7, top + 102, 0xFF22374A);
            fit(graphics, rows[0], first, top + 54, usable, accent());
            fit(graphics, rows[1].isBlank() ? "未匹配工艺" : rows[1], first, top + 66, usable, PAPER);
            fit(graphics, rows[2], first, top + 78, usable, PAPER);
            fit(graphics, rows[3], first, top + 90, usable, MUTED);
            fit(graphics, keys("[S]+[G] 开始  /  再按 [G] 取消  /  [F] 批量拆解"), first, top + 108, usable, PAPER);
            fit(graphics, "可用技艺   /   0 表示尚未掌握", first, top + 124, usable, accent());
            int cell = usable / 2;
            for (int branch = 1; branch < 8; branch++) {
                int x = first + (branch - 1) % 2 * cell, y = top + 136 + (branch - 1) / 2 * 15;
                graphics.fill(x, y, x + cell - 3, y + 13, 0xFF203143);
                graphics.fill(x, y, x + 2, y + 13, STYLES[branch].color());
                fit(graphics, skill(branch), x + 6, y + 2, cell - 11, preview.getInt("skill" + branch) > 0 ? PAPER : MUTED);
            }
            return;
        }
        int step = (tall - 80) / rows.length;
        for (int index = 0; index < rows.length; index++) {
            int row = top + 49 + index * step;
            if (index % 2 == 0) graphics.fill(left + 8, row, left + wide - 8, row + step, 0xFF1F3040);
            fit(graphics, rows[index], left + 12, row + (step - 8) / 2, wide - 23, index == 0 || index == 3 && catalogPage == 0 ? accent() : PAPER);
        }
    }
    private void mannequin(GuiGraphics graphics, int center, int middle, String clip, float phase) {
        var tracks = PhilosopherPose.preview(clip);
        if (tracks == null) return;
        int frame = Math.min(48, (int)(48 * phase));
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(center, middle + 1 - tracks.get("actor_root_offset")[frame][1], 0);
        pose.mulPose(Axis.ZP.rotationDegrees(-tracks.get("actor_root")[frame][0]));
        limb(graphics, -4, -8, tracks.get("actor_arm_left")[frame][0], 0xFF66869F);
        limb(graphics, -3, 6, tracks.get("actor_leg_left")[frame][0], 0xFF66869F);
        limb(graphics, 2, 6, tracks.get("actor_leg_right")[frame][0], PAPER);
        graphics.fill(-6, -11, 6, 7, accent());
        graphics.fill(-6, -22, 5, -11, PAPER);
        graphics.fill(1, -19, 6, -16, INK);
        limb(graphics, 3, -8, tracks.get("actor_arm_right")[frame][0], PAPER);
        pose.popPose();
    }
    private void limb(GuiGraphics graphics, int x, int y, float angle, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(-angle));
        graphics.fill(-2, 0, 3, 16, color);
        graphics.fill(-2, 12, 3, 15, accent());
        graphics.pose().popPose();
    }
}
