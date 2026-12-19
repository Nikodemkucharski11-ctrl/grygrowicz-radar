package pl.grygrowicz.radar;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import org.lwjgl.glfw.GLFW;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class RadarClient implements ClientModInitializer {

    private static final int COOLDOWN_TICKS = 60;
    private static final int VISIBLE_ROWS = 10;
    private static final String HUD_TEXT = "grygrowicz radar";

    private static final EquipmentSlot[] SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    private static final String[] LABELS = {
            "Helm", "Klata", "Spodnie", "Buty", "Reka", "Offhand"};

    private static KeyBinding nextKey;
    private static KeyBinding tpKey;
    private static int cooldown = 0;
    private static String selectedName = null;
    private static Target selected = null;
    private static List<Target> targets = new ArrayList<>();

    private record Target(String name, boolean inRange, int score, double dist, List<String> lines) {}

    @Override
    public void onInitializeClient() {
        nextKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.grygrowiczradar.next", InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT, "category.grygrowiczradar"));
        tpKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.grygrowiczradar.tpa", InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_LEFT_SHIFT, "category.grygrowiczradar"));

        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudRenderCallback.EVENT.register(this::renderHud);
    }

    private void tick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) {
            targets = new ArrayList<>();
            selected = null;
            selectedName = null;
            return;
        }
        if (cooldown > 0) cooldown--;

        String myName = mc.player.getGameProfile().getName();
        List<Target> found = new ArrayList<>();
        for (PlayerListEntry entry : mc.getNetworkHandler().getPlayerList()) {
            String name = entry.getProfile().getName();
            if (name == null || name.equals(myName)) continue;

            PlayerEntity p = mc.world.getPlayerByUuid(entry.getProfile().getId());
            if (p != null && p != mc.player) {
                found.add(new Target(name, true, score(p), p.distanceTo(mc.player), describe(p)));
            } else {
                found.add(new Target(name, false, -1, Double.MAX_VALUE, List.of()));
            }
        }
        found.sort(Comparator
                .comparing((Target t) -> !t.inRange())
                .thenComparingInt(t -> -t.score())
                .thenComparing(t -> t.name().toLowerCase()));
        targets = found;

        int presses = 0;
        while (nextKey.wasPressed()) presses++;
        boolean tp = false;
        while (tpKey.wasPressed()) tp = true;

        if (targets.isEmpty()) {
            selected = null;
            selectedName = null;
            return;
        }

        int idx = -1;
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).name().equals(selectedName)) { idx = i; break; }
        }
        if (idx < 0) idx = 0;
        else if (presses > 0) idx = (idx + presses) % targets.size();

        selected = targets.get(idx);
        selectedName = selected.name();

        if (tp && cooldown == 0) {
            mc.getNetworkHandler().sendChatCommand("tpa " + selected.name());
            cooldown = COOLDOWN_TICKS;
        }
    }

    private void renderHud(DrawContext ctx, net.minecraft.client.render.RenderTickCounter tc) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) return;

        int y = 5;
        ctx.drawTextWithShadow(mc.textRenderer, HUD_TEXT, 5, y, 0xFF55FF55);

        if (targets.isEmpty()) {
            ctx.drawTextWithShadow(mc.textRenderer, "brak innych graczy online", 5, y + 11, 0xFFAAAAAA);
            return;
        }

        int inRangeCount = 0;
        for (Target t : targets) if (t.inRange()) inRangeCount++;
        y += 11;
        ctx.drawTextWithShadow(mc.textRenderer,
                "online: " + targets.size() + " | w zasiegu: " + inRangeCount, 5, y, 0xFFAAAAAA);

        int selIdx = 0;
        for (int i = 0; i < targets.size(); i++) {
            if (selected != null && targets.get(i).name().equals(selected.name())) selIdx = i;
        }
        int start = Math.max(0, Math.min(selIdx - 4, targets.size() - VISIBLE_ROWS));
        int end = Math.min(targets.size(), start + VISIBLE_ROWS);

        for (int i = start; i < end; i++) {
            Target t = targets.get(i);
            y += 11;
            boolean sel = selected != null && t.name().equals(selected.name());
            String info = t.inRange()
                    ? "[" + t.score() + "]  " + (int) t.dist() + "m"
                    : "daleko";
            String line = (sel ? "> " : "  ") + t.name() + "  " + info;
            int color = sel ? 0xFFFFFF55 : (t.inRange() ? 0xFFFFFFFF : 0xFF888888);
            ctx.drawTextWithShadow(mc.textRenderer, line, 5, y, color);
        }

        if (selected != null) {
            y += 16;
            ctx.drawTextWithShadow(mc.textRenderer, "== " + selected.name() + " ==", 5, y, 0xFFFFAA00);
            if (selected.inRange()) {
                for (String l : selected.lines()) {
                    y += 11;
                    ctx.drawTextWithShadow(mc.textRenderer, l, 5, y, 0xFFFFFFFF);
                }
            } else {
                y += 11;
                ctx.drawTextWithShadow(mc.textRenderer,
                        "poza zasiegiem - brak danych o sprzecie", 5, y, 0xFFFF7777);
            }
            y += 15;
            String hint = cooldown > 0
                    ? "cooldown " + (cooldown / 20 + 1) + "s"
                    : "PRAWY SHIFT = nastepny | LEWY SHIFT = /tpa";
            ctx.drawTextWithShadow(mc.textRenderer, hint, 5, y, 0xFFAAAAAA);
        }
    }

    private static List<String> describe(PlayerEntity p) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < SLOTS.length; i++) {
            ItemStack st = p.getEquippedStack(SLOTS[i]);
            if (st.isEmpty()) {
                out.add(LABELS[i] + ": -");
                continue;
            }
            StringBuilder sb = new StringBuilder(LABELS[i]).append(": ").append(st.getName().getString());
            ItemEnchantmentsComponent ench = EnchantmentHelper.getEnchantments(st);
            if (!ench.isEmpty()) {
                sb.append(" (");
                boolean first = true;
                for (Object2IntMap.Entry<RegistryEntry<Enchantment>> e : ench.getEnchantmentEntries()) {
                    String path = e.getKey().getKey().map(k -> k.getValue().getPath()).orElse("?");
                    if (!first) sb.append(", ");
                    sb.append(path, 0, Math.min(4, path.length())).append(" ").append(e.getIntValue());
                    first = false;
                }
                sb.append(")");
            }
            out.add(sb.toString());
        }
        return out;
    }

    private static int score(PlayerEntity p) {
        int s = 0;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack st = p.getEquippedStack(slot);
            if (st.isEmpty()) continue;

            String id = Registries.ITEM.getId(st.getItem()).getPath();
            if (id.startsWith("netherite")) s += 2;
            else if (id.startsWith("diamond")) s += 1;

            if (st.isOf(Items.ELYTRA)) s += 3;
            if (st.isOf(Items.TOTEM_OF_UNDYING) || st.isOf(Items.END_CRYSTAL)
                    || st.isOf(Items.ENCHANTED_GOLDEN_APPLE) || st.isOf(Items.RESPAWN_ANCHOR)) s += 2;

            ItemEnchantmentsComponent ench = EnchantmentHelper.getEnchantments(st);
            int sum = 0;
            for (Object2IntMap.Entry<RegistryEntry<Enchantment>> e : ench.getEnchantmentEntries()) {
                sum += e.getIntValue();
            }
            s += Math.min(sum, 8) / 2;
            if (st.hasEnchantments() && st.getRarity() == net.minecraft.util.Rarity.EPIC) s += 1;
        }
        return s;
    }
}
