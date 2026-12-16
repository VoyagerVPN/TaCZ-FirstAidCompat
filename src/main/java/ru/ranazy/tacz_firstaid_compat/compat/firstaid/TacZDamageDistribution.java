package ru.ranazy.tacz_firstaid_compat.compat.firstaid;

import com.mojang.serialization.Codec;
import ichttt.mods.firstaid.FirstAid;
import ichttt.mods.firstaid.FirstAidConfig;
import ichttt.mods.firstaid.api.damagesystem.AbstractDamageablePart;
import ichttt.mods.firstaid.api.damagesystem.AbstractPlayerDamageModel;
import ichttt.mods.firstaid.api.distribution.IDamageDistributionAlgorithm;
import ichttt.mods.firstaid.api.enums.EnumPlayerPart;
import ichttt.mods.firstaid.common.network.MessageUpdatePart;
import ichttt.mods.firstaid.common.util.ArmorUtils;
import ichttt.mods.firstaid.common.util.CommonUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * Custom damage distribution algorithm for TacZ bullets.
 * Uses precise 3D hitbox detection instead of FirstAid's default random/height-based distribution.
 */
public class TacZDamageDistribution implements IDamageDistributionAlgorithm {

    public static final Codec<TacZDamageDistribution> CODEC = Codec.unit(() -> new TacZDamageDistribution(Vec3.ZERO));

    private final Vec3 hitLocation;
    private final EnumPlayerPart capturedPart;

    public TacZDamageDistribution(Vec3 hitLocation) {
        this(hitLocation, null);
    }

    public TacZDamageDistribution(Vec3 hitLocation, @Nullable EnumPlayerPart capturedPart) {
        this.hitLocation = hitLocation;
        this.capturedPart = capturedPart;
    }

    @Override
    public float distributeDamage(
        float damage,
        Player player,
        DamageSource source,
        boolean addStat
    ) {
        AbstractPlayerDamageModel damageModel = CommonUtils.getDamageModel(player);
        if (damageModel == null) {
            return damage;
        }

        float currentDamage = damage;

        EnumPlayerPart hitPart = capturedPart;
        if (hitPart == null) {
            Vec3 localHit = CoordinateTransform.worldToLocal(hitLocation, player);
            hitPart = BodypartHitbox.getHitPart(localHit);
            if (hitPart == null) {
                hitPart = BodypartHitbox.getClosestPart(localHit);
            }
        }

        EquipmentSlot armorSlot = getMappedSlot(hitPart);

        currentDamage = ArmorUtils.applyArmor(player, player.getItemBySlot(armorSlot), source, currentDamage, armorSlot);
        if (currentDamage <= 0F) {
            return 0F;
        }

        currentDamage = ArmorUtils.applyEnchantmentModifiers(player, armorSlot, source, currentDamage);
        if (currentDamage > 0F) {
            currentDamage = ForgeHooks.onLivingDamage(player, source, currentDamage);
        }
        if (currentDamage <= 0F) {
            return 0F;
        }

        AbstractDamageablePart part = damageModel.getFromEnum(hitPart);
        float minHealth = (part.canCauseDeath && FirstAidConfig.SERVER.useFriendlyRandomDistribution.get()) ? 1.0f : 0f;

        float undelivered = part.damage(currentDamage, player, addStat, minHealth);

        if (player instanceof ServerPlayer serverPlayer) {
            FirstAid.NETWORKING.send(
                PacketDistributor.PLAYER.with(() -> serverPlayer),
                new MessageUpdatePart(part)
            );
        }

        if (undelivered > 0 && hitPart != EnumPlayerPart.BODY && hitPart != EnumPlayerPart.HEAD) {
            SpilloverHandler.applySpillover(player, hitPart, undelivered, false);
        }

        return 0f;
    }

    private EquipmentSlot getMappedSlot(EnumPlayerPart part) {
        return switch (part) {
            case HEAD -> EquipmentSlot.HEAD;
            case BODY, LEFT_ARM, RIGHT_ARM -> EquipmentSlot.CHEST;
            case LEFT_LEG, RIGHT_LEG -> EquipmentSlot.LEGS;
            case LEFT_FOOT, RIGHT_FOOT -> EquipmentSlot.FEET;
        };
    }

    @Override
    public Codec<? extends IDamageDistributionAlgorithm> codec() {
        return CODEC;
    }
}
