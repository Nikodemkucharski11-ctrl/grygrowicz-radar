package pl.grygrowicz.radar;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EquipmentSlot;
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

    /** Minimalny wynik, od którego gracz uznawany jest za "anarchicznego". */
    private static final int THRESHOLD = 10;
    /** Zasięg radaru w blokach. */
    private static final double RANGE = 128.0;
    /** Odstęp między kolejnymi /tpa w tickach (60 = 3 s). */
    private static final int COOLDOWN_TICKS = 60;
    private static final String HUD_TEXT = "grygrowicz radar";

    private static KeyBinding tpKey;
    private static int cooldown = 0;
    private static List<Target> targets = new ArrayList<>();

    private record Target(String name, int score, double dist) {}

    @Override
    public void onInitializeClient() {
        tpKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.grygrowiczradar.tpa", InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_LEFT_SHIFT, "category.grygrowiczradar"));

        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudRenderCallback.EVENT.register(this::renderHud);
    }

    private void tick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) {
            targets = new ArrayList<>();
            return;
        }
        if (cooldown > 0) cooldown--;

        List<Target> found = new ArrayList<>();
        for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player) continue;
            double d = p.distanceTo(mc.player);
            if (d > RANGE) continue;
            int score = score(p);
            if (score >= THRESHOLD) found.add(new Target(p.getGameProfile().getName(), score, d));
        }
        found.sort(Comparator.comparingDouble(Target::dist));
        targets = found;

        // wasPressed() zużywa kliknięcia, więc pętla opróżnia kolejkę
        boolean pressed = false;
        while (tpKey.wasPressed()) pressed = true;

        if (pressed && cooldown == 0 && !targets.isEmpty()) {
            mc.getNetworkHandler().sendChatCommand("tpa " + targets.get(0).name());
            cooldown = COOLDOWN_TICKS;
        }
    }

    private void renderHud(DrawContext ctx, net.minecraft.client.render.RenderTickCounter tc) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) return;
        int y = 5;
        ctx.drawTextWithShadow(mc.textRenderer, HUD_TEXT, 5, y, 0xFF55FF55);
        for (Target t : targets) {
            y += 11;
            String line = t.name() + "  [" + t.score() + "]  " + (int) t.dist() + "m";
            ctx.drawTextWithShadow(mc.textRenderer, line, 5, y, 0xFFFFFFFF);
            if (y > 100) break;
        }
        if (!targets.isEmpty()) {
            ctx.drawTextWithShadow(mc.textRenderer,
                    cooldown > 0 ? "cooldown " + (cooldown / 20 + 1) + "s" : "SHIFT = /tpa " + targets.get(0).name(),
                    5, y + 13, 0xFFAAAAAA);
        }
    }

    /** Ocena ekwipunku gracza widocznego na kliencie (zbroja + ręce). */
    private static int score(AbstractClientPlayerEntity p) {
        int s = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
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
            s += Math.min(sum, 8) / 2;   // enchanty też się liczą
            if (st.hasEnchantments() && st.getRarity() == net.minecraft.util.Rarity.EPIC) s += 1;
        }
        return s;
    }
}
