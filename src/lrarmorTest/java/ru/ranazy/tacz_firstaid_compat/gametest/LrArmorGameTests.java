package ru.ranazy.tacz_firstaid_compat.gametest;

import ichttt.mods.firstaid.api.enums.EnumPlayerPart;
import ichttt.mods.firstaid.common.damagesystem.PlayerDamageModel;
import ichttt.mods.firstaid.common.util.CommonUtils;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import ru.ranazy.tacz_firstaid_compat.TaCZFirstAidCompat;

import static ru.ranazy.tacz_firstaid_compat.gametest.ProjectileGameTests.*;

@GameTestHolder(TaCZFirstAidCompat.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LrArmorGameTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void everyLrArmorItemProtectsItsSlot(GameTestHelper helper) {
        ServerPlayer target = createTarget(helper);
        int checked = 0;
        try {
            for (var item : ForgeRegistries.ITEMS.getValues()) {
                var id = ForgeRegistries.ITEMS.getKey(item);
                if (!id.getNamespace().equals("lrarmor") || !(item instanceof ArmorItem armor)) continue;
                EquipmentSlot slot = armor.getEquipmentSlot();
                Vec3 point = switch (slot) {
                    case HEAD -> new Vec3(0, 1.65, -2);
                    case CHEST -> new Vec3(0.25, 1.1, -2);
                    case LEGS -> new Vec3(0.1, 0.4, -2);
                    case FEET -> new Vec3(0.1, 0.075, -2);
                    default -> throw new IllegalStateException();
                };
                EnumPlayerPart part = switch (slot) {
                    case HEAD -> EnumPlayerPart.HEAD;
                    case CHEST -> EnumPlayerPart.LEFT_ARM;
                    case LEGS -> EnumPlayerPart.LEFT_LEG;
                    case FEET -> EnumPlayerPart.LEFT_FOOT;
                    default -> throw new IllegalStateException();
                };
                ItemStack stack = new ItemStack(item);
                equip(target, slot, stack);
                resetHealth(target);
                fire(helper, target.position().add(point), new Vec3(0, 0, 4), 10, 1);
                float loss = 100 - CommonUtils.getDamageModel(target).getFromEnum(part).currentHealth;
                helper.assertTrue(loss >= 2.49 && loss <= 10.001, id + " incorrect damage=" + loss);
                helper.assertTrue(armor.getDefense() <= 0 || loss < 9.999, id + " armor does not protect");
                helper.assertTrue(stack.getDamageValue() > 0, id + " does not wear");
                equip(target, slot, ItemStack.EMPTY);
                checked++;
            }
            helper.assertTrue(checked >= 60, "Expected LRarmor items, got " + checked);
            helper.succeed();
        } finally {
            target.discard();
        }
    }

    @GameTest(template = "empty")
    public static void defenderExtraReduction(GameTestHelper helper) {
        ServerPlayer target = createTarget(helper);
        try {
            suit(target, "defender");
            var effect = me.xjqsh.lesraisinsarmor.init.ModEffects.HEAVY_ARMOR.get();
            helper.assertTrue(target.hasEffect(effect), "Full Defender must activate heavy armor");
            resetHealth(target);
            fire(helper, target.position().add(0.25, 1.1, -2), new Vec3(0, 0, 4), 10, 1);
            float with = 100 - CommonUtils.getDamageModel(target).LEFT_ARM.currentHealth;
            target.removeEffect(effect);
            resetHealth(target);
            fire(helper, target.position().add(0.25, 1.1, -2), new Vec3(0, 0, 4), 10, 1);
            float without = 100 - CommonUtils.getDamageModel(target).LEFT_ARM.currentHealth;
            helper.assertTrue(Math.abs(with - without * 0.85f) < 0.001,
                    "Defender 15% reduction missing: with=" + with + " without=" + without);
            helper.succeed();
        } finally {
            target.discard();
        }
    }

    @GameTest(template = "empty")
    public static void medicRescueActivatesAndHeals(GameTestHelper helper) {
        ServerPlayer target = createTarget(helper);
        var naturalRegen = helper.getLevel().getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION);
        boolean previousRegen = naturalRegen.get();
        naturalRegen.set(false, helper.getLevel().getServer());
        try {
            suit(target, "medical");
            var rescue = me.xjqsh.lesraisinsarmor.init.ModEffects.RESCUE.get();
            var cooldown = me.xjqsh.lesraisinsarmor.init.ModEffects.RESCUE_COOLDOWN.get();
            helper.assertTrue(target.hasEffect(rescue), "Full Medic must activate rescue");
            resetHealth(target);
            CommonUtils.getDamageModel(target).deserializeNBT(new PlayerDamageModel().serializeNBT());
            CommonUtils.getDamageModel(target).forEach(part -> part.currentHealth = part.getMaxHealth() * 0.25f);
            CommonUtils.getDamageModel(target).tick(target.level(), target);
            helper.assertTrue(target.getHealth() <= 6, "Medic target must be below 30% HP, got " + target.getHealth());
            fire(helper, target.position().add(0.25, 1.1, -2), new Vec3(0, 0, 4), 1, 1);
            boolean nativeRescue = target.hasEffect(cooldown) && target.hasEffect(MobEffects.REGENERATION);
            float before = CommonUtils.getDamageModel(target).LEFT_ARM.currentHealth;
            for (int i = 0; i < 100; i++) {
                target.tick();
                target.doTick();
            }
            float after = CommonUtils.getDamageModel(target).LEFT_ARM.currentHealth;
            int remainingCooldown = target.getEffect(cooldown).getDuration();
            target.invulnerableTime = 0;
            fire(helper, target.position().add(0.25, 1.1, -2), new Vec3(0, 0, 4), 0.1f, 1);
            helper.assertTrue(target.getEffect(cooldown).getDuration() == remainingCooldown,
                    "Repeated hit must not restart Medic cooldown");
            helper.assertTrue(!target.hasEffect(rescue), "Medic cannot rearm while cooldown is active");
            helper.assertTrue(nativeRescue, "Medic rescue did not activate through actual bullet events");
            helper.assertTrue(after > before, "Medic regeneration did not heal First Aid limb");
            helper.succeed();
        } finally {
            naturalRegen.set(previousRegen, helper.getLevel().getServer());
            target.discard();
        }
    }

    @GameTest(template = "empty")
    public static void defenderProtectsExplosionsFallsAndSpilloverOnce(GameTestHelper helper) {
        ServerPlayer target = createTarget(helper);
        try {
            suit(target, "defender");
            var effect = me.xjqsh.lesraisinsarmor.init.ModEffects.HEAVY_ARMOR.get();
            for (boolean explosion : new boolean[]{false, true}) {
                float[] losses = new float[2];
                for (int index = 0; index < 2; index++) {
                    resetHealth(target);
                    if (index == 0) target.addEffect(new MobEffectInstance(effect, 100));
                    else target.removeEffect(effect);
                    if (explosion) {
                        Vec3 center = target.position().add(0.3, 1.1, 0);
                        helper.getLevel().explode(null, center.x, center.y, center.z, 1, Level.ExplosionInteraction.NONE);
                    } else {
                        target.hurt(target.damageSources().fall(), 10);
                    }
                    float remaining = 0;
                    for (var part : CommonUtils.getDamageModel(target)) remaining += part.currentHealth;
                    losses[index] = 800 - remaining;
                }
                helper.assertTrue(losses[1] > 0 && Math.abs(losses[0] - losses[1] * 0.85f) < 0.001,
                        "Defender reduction once, explosion=" + explosion + " losses=" + java.util.Arrays.toString(losses));
            }
            resetHealth(target);
            target.addEffect(new MobEffectInstance(effect, 100));
            CommonUtils.getDamageModel(target).LEFT_ARM.currentHealth = 1;
            fire(helper, target.position().add(0.25, 1.1, -2), new Vec3(0, 0, 4), 10, 1);
            DamageGameTests.assertHealth(helper, CommonUtils.getDamageModel(target), EnumPlayerPart.BODY, 98.08f);
            helper.succeed();
        } finally {
            target.discard();
        }
    }

    private static void suit(ServerPlayer player, String name) {
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        String[] suffixes = {"helmet", "chestplate", "leggings", "boots"};
        for (int i = 0; i < slots.length; i++) {
            equip(player, slots[i], new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("lrarmor", name + "_" + suffixes[i]))));
        }
        for (int i = 0; i < 20; i++) player.doTick();
        player.tick();
    }
}
