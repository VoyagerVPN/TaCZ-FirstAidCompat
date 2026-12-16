package ru.ranazy.tacz_firstaid_compat.compat.firstaid;

import ichttt.mods.firstaid.api.enums.EnumPlayerPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Utility for converting world-space hit vectors to player-local coordinate space.
 * Handles player rotation and posture (standing/crawling).
 */
public class CoordinateTransform {

    public static Vec3 worldToLocal(Vec3 worldHit, Player player) {
        Vec3 relative = worldHit.subtract(player.position());

        boolean crawling = isCrawling(player);
        float yaw = -(crawling ? player.yBodyRot : player.getYRot()) * Mth.DEG_TO_RAD;
        float cos = Mth.cos(yaw);
        float sin = Mth.sin(yaw);

        double localX = relative.x * cos - relative.z * sin;
        double localZ = relative.x * sin + relative.z * cos;

        if (crawling) {
            Vec3 upright = new Vec3(localX, relative.y, localZ).xRot(crawlAngle(player));
            return player.isVisuallySwimming() ? upright.add(0, 1, 0.3) : upright;
        }
        return new Vec3(localX, relative.y, localZ);
    }

    private static boolean isCrawling(Player player) {
        return !player.isPassenger() && player.getSwimAmount(1) > 0;
    }

    private static float crawlAngle(Player player) {
        return player.getSwimAmount(1) * (90 + (player.isInWater() ? player.getXRot() : 0)) * Mth.DEG_TO_RAD;
    }

    public static Vec3 getPartWorldPosition(Player player, EnumPlayerPart part) {
        Vec3 localCenter = BodypartHitbox.getPartCenter(part);
        return localToWorld(localCenter, player);
    }

    public static Vec3 localToWorld(Vec3 local, Player player) {
        boolean crawling = isCrawling(player);
        Vec3 adjusted;
        if (crawling) {
            adjusted = (player.isVisuallySwimming() ? local.add(0, -1, -0.3) : local).xRot(-crawlAngle(player));
        } else {
            adjusted = local;
        }

        float yaw = (crawling ? player.yBodyRot : player.getYRot()) * Mth.DEG_TO_RAD;
        float cos = Mth.cos(yaw);
        float sin = Mth.sin(yaw);

        double worldX = adjusted.x * cos - adjusted.z * sin;
        double worldZ = adjusted.x * sin + adjusted.z * cos;

        return player.position().add(worldX, adjusted.y, worldZ);
    }
}
