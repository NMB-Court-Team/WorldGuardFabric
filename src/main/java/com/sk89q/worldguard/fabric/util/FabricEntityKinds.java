package com.sk89q.worldguard.fabric.util;

import com.sk89q.worldedit.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecartContainer;

import javax.annotation.Nullable;

/**
 * 按 WorldGuard 的分类判断实体类型。
 *
 * <p>上游的 {@code Entities} 基于 Bukkit 的 {@code EntityType} 与具体实体类做
 * 判断；这里改用原版接口与基类。敌对生物用 {@link Enemy} 接口（原版里只有生物
 * 实现该接口），环境生物用 {@link AmbientCreature}。</p>
 */
public final class FabricEntityKinds {

    private FabricEntityKinds() {
    }

    /**
     * 判断实体类型是否为载具。
     *
     * @param type 实体类型
     * @return 是否为载具
     */
    public static boolean isVehicle(@Nullable EntityType type) {
        if (type == null) {
            return false;
        }
        String id = type.id();
        return id.contains("minecart")
                || id.endsWith("_boat")
                || id.endsWith("_raft")
                || id.equals("minecraft:boat")
                || id.equals("minecraft:raft");
    }

    /**
     * 判断实体是否为敌对生物。
     *
     * @param entity 实体
     * @return 是否敌对
     */
    public static boolean isHostile(Entity entity) {
        return entity instanceof Enemy;
    }

    /**
     * 判断实体是否为环境生物（例如蝙蝠）。
     *
     * @param entity 实体
     * @return 是否为环境生物
     */
    public static boolean isAmbient(Entity entity) {
        return entity instanceof AmbientCreature;
    }

    /**
     * 判断实体是否为非敌对的可伤害生物。
     *
     * @param entity 实体
     * @return 是否为非敌对生物
     */
    public static boolean isNonHostile(Entity entity) {
        return entity instanceof LivingEntity
                && !(entity instanceof Enemy)
                && !(entity instanceof AmbientCreature);
    }

    /**
     * 判断实体是否为村民类。
     *
     * @param entity 实体
     * @return 是否为村民
     */
    public static boolean isVillager(Entity entity) {
        return entity instanceof AbstractVillager;
    }

    /**
     * 判断实体是否为动物。
     *
     * @param entity 实体
     * @return 是否为动物
     */
    public static boolean isAnimal(Entity entity) {
        return entity instanceof Animal;
    }

    /**
     * 判断实体是否按建造行为保护。
     *
     * <p>与上游 Entities.isConsideredBuildingIfUsed 一致。BlockAttachedEntity
     * 包含普通与发光展示框、画、拴绳结。</p>
     *
     * @param entity 实体
     * @return 是否按搭建行为处理
     */
    public static boolean isConsideredBuildingIfUsed(Entity entity) {
        return entity instanceof BlockAttachedEntity
                || entity instanceof ArmorStand
                || entity instanceof EndCrystal
                || entity instanceof Allay
                || entity instanceof AbstractMinecartContainer;
    }

}
