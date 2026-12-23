package com.sk89q.worldguard.fabric.listener;

import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.block.BlockTypes;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.fabric.FabricBoundaryEffects;
import com.sk89q.worldguard.fabric.FabricConfigurationManager;
import com.sk89q.worldguard.fabric.FabricPlayer;
import com.sk89q.worldguard.fabric.FabricDamagePolicy;
import com.sk89q.worldguard.fabric.FabricSpawnPolicy;
import com.sk89q.worldguard.fabric.FabricWorldConfiguration;
import com.sk89q.worldguard.fabric.util.FabricFakePlayers;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import com.sk89q.worldguard.fabric.cause.Cause;
import com.sk89q.worldguard.fabric.event.DelegateEvent;
import com.sk89q.worldguard.fabric.event.EventResult;
import com.sk89q.worldguard.fabric.event.WGEventBus;
import com.sk89q.worldguard.fabric.event.block.BreakBlockEvent;
import com.sk89q.worldguard.fabric.event.block.PlaceBlockEvent;
import com.sk89q.worldguard.fabric.event.block.UseBlockEvent;
import com.sk89q.worldguard.fabric.event.entity.DamageEntityEvent;
import com.sk89q.worldguard.fabric.event.entity.DestroyEntityEvent;
import com.sk89q.worldguard.fabric.event.entity.SpawnEntityEvent;
import com.sk89q.worldguard.fabric.event.entity.UseEntityEvent;
import com.sk89q.worldguard.fabric.internal.FabricMetadata;
import com.sk89q.worldguard.fabric.util.BlockRef;
import com.sk89q.worldguard.fabric.util.FabricBlockKinds;
import com.sk89q.worldguard.fabric.util.FabricEntityKinds;
import com.sk89q.worldguard.fabric.util.FabricWorldRules;
import com.sk89q.worldguard.fabric.util.FabricWorlds;
import com.sk89q.worldguard.config.WorldConfiguration;
import com.sk89q.worldguard.domains.Association;
import com.sk89q.worldguard.protection.association.Associables;
import com.sk89q.worldguard.protection.association.DelayedRegionOverlapAssociation;
import com.sk89q.worldguard.protection.association.RegionAssociable;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.flags.StateFlag.State;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.astrorbits.worldguard.flags.FabricFlags;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.SignBlockEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 区域保护规则的主监听器。
 *
 * <p>本类对应上游的 {@code RegionProtectionListener}，负责把「谁在什么地方
 * 做什么」翻译成区域 flag 查询。与上游的差异：Bukkit 事件换成模块内的抽象
 * 事件，判断用的方块／实体类型换成 WorldEdit 与原版类型，实体分类的判断集中
 * 在 {@link FabricEntityKinds}、方块分类集中在 {@link FabricBlockKinds}。</p>
 *
 * <p>本监听器只注册到 {@link WGEventBus}，由平台层在初始化时调用
 * {@link #register()} 完成挂接。事件来源分两类：破坏、使用方块、实体伤害由
 * Fabric 回调构造；放置、生成、移除与实体交互由 {@code ProtectionQuery} 构造，
 * 前者（放置）另有 Mixin 兜住原版流程。</p>
 */
public class RegionProtectionListener {

    private static final String DENY_MESSAGE_KEY = "worldguard.region.lastMessage";
    private static final int LAST_MESSAGE_DELAY = 500;

    /**
     * 把本监听器挂到事件总线上。
     */
    public void register() {
        WGEventBus.register(PlaceBlockEvent.class, this::onPlaceBlock);
        WGEventBus.register(BreakBlockEvent.class, this::onBreakBlock);
        WGEventBus.register(UseBlockEvent.class, this::onUseBlock);
        WGEventBus.register(SpawnEntityEvent.class, this::onSpawnEntity);
        WGEventBus.register(DestroyEntityEvent.class, this::onDestroyEntity);
        WGEventBus.register(UseEntityEvent.class, this::onUseEntity);
        WGEventBus.register(DamageEntityEvent.class, this::onDamageEntity);
    }

    /**
     * 方块被放置：检查 {@code BUILD}、{@code BLOCK_PLACE}、点火相关 flag。
     *
     * @param event 事件
     */
    public void onPlaceBlock(PlaceBlockEvent event) {
        if (event.getResult() == EventResult.ALLOW) {
            return;
        }
        if (!isRegionSupportEnabled(event.getWorld()) || isWhitelisted(event.getCause(), false)) {
            return;
        }

        BlockType type = event.getEffectiveType();
        RegionQuery query = createQuery();
        RegionAssociable associable = createRegionAssociable(event.getCause());

        if (event.getCause().getRootCause() instanceof BlockRef
                && FabricBlockKinds.isLiquid(type)
                && !getWorldConfig(event.getWorld()).checkLiquidFlow) {
            return;
        }

        event.filter(target -> {
            boolean canPlace;
            String what;

            if (FabricBlockKinds.isFire(type)) {
                BlockRef source = event.getCause().getFirstBlock();
                boolean fire = source != null && FabricBlockKinds.isFire(source.getType());
                boolean lava = source != null && FabricBlockKinds.isLava(source.getType());
                List<StateFlag> flags = new ArrayList<>();
                flags.add(Flags.BLOCK_PLACE);
                flags.add(Flags.LIGHTER);
                if (fire) {
                    flags.add(Flags.FIRE_SPREAD);
                }
                if (lava) {
                    flags.add(Flags.LAVA_FIRE);
                }
                canPlace = query.testBuild(target, associable,
                        combine(event, flags.toArray(new StateFlag[0])));
                what = "place fire";
            } else {
                canPlace = query.testBuild(target, associable, combine(event, Flags.BLOCK_PLACE));
                what = "place that block";
            }

            if (!canPlace) {
                tellErrorMessage(event, event.getCause(), target, what);
                return false;
            }
            return true;
        });
    }

    /**
     * 方块被破坏。
     *
     * <p>{@code regions.nether-portal-protection} 为 {@code true} 时，下界传送门方块直接拒绝，
     * 与区域是否启用无关。绕过区域的玩家，以及 {@code regions.fake-player-build-override}
     * 为 {@code true} 时的假玩家，不检查传送门，也不检查下面的区域标志。
     * 其余方块在区域启用时检查 {@code BUILD}、{@code BLOCK_BREAK}；TNT 或 TNT 矿车造成的破坏额外检查 {@code TNT}。</p>
     *
     * @param event 事件
     */
    public void onBreakBlock(BreakBlockEvent event) {
        if (event.getResult() == EventResult.ALLOW) {
            return;
        }
        boolean bypass = isWhitelisted(event.getCause(), false);
        boolean regions = isRegionSupportEnabled(event.getWorld()) && !bypass;
        boolean protectPortal = protectsNetherPortal(event.getWorld()) && !bypass;
        if (!regions && !protectPortal) {
            return;
        }

        RegionQuery query = createQuery();
        RegionAssociable associable = createRegionAssociable(event.getCause());
        boolean explosive = event.getCause().find(
                com.sk89q.worldedit.world.entity.EntityTypes.TNT,
                com.sk89q.worldedit.world.entity.EntityTypes.TNT_MINECART) != null;

        event.filter(target -> {
            if (protectPortal && isNetherPortal(target)) {
                tellErrorMessage(event, event.getCause(), target, "break that block");
                return false;
            }
            if (!regions) {
                return true;
            }
            boolean canBreak;
            String what;
            if (explosive) {
                canBreak = query.testBuild(target, associable, combine(event, Flags.BLOCK_BREAK, Flags.TNT));
                what = "use dynamite";
            } else {
                canBreak = query.testBuild(target, associable, combine(event, Flags.BLOCK_BREAK));
                what = "break that block";
            }
            if (!canBreak) {
                tellErrorMessage(event, event.getCause(), target, what);
                return false;
            }
            return true;
        });
    }

    /**
     * 方块被使用：按方块用途选择 {@code BUILD}、{@code CHEST_ACCESS}、
     * {@code USE_ANVIL}、{@code SLEEP}、{@code INTERACT} 等 flag。
     *
     * <p>目标方块命中 {@code event-handling.interaction-whitelist} 时直接放行。
     * 大型垂滴叶及其茎在 {@code use-dripleaf} 为拒绝时取消。允许或未设置都不提前放行，
     * 继续按开关类方块检查 {@code use} 与 {@code interact}。
     * 告示牌额外先查本模组的 {@code interact-sign}。染料染色与发光墨囊上发光
     * 属于同一次右键，没有单独标志。{@code deny} 直接取消这次右键（点击事件、
     * 文本编辑、染色与上发光一并挡住）；{@code allow} 且被点牌面存在服务端会
     * 执行的点击事件时放行整次右键，染色与上发光不再看 {@code interact}；
     * 未设置，或 {@code allow} 但该面没有这类事件时，继续走下列常规判定，
     * 因此 {@code build}/{@code interact} 的拒绝依旧生效。</p>
     *
     * @param event 事件
     */
    public void onUseBlock(UseBlockEvent event) {
        if (event.getResult() == EventResult.ALLOW) {
            return;
        }
        if (!isRegionSupportEnabled(event.getWorld()) || isWhitelisted(event.getCause(), false)) {
            return;
        }

        RegionQuery query = createQuery();
        RegionAssociable associable = createRegionAssociable(event.getCause());

        FabricWorldConfiguration worldConfig = getWorldConfig(event.getWorld());
        event.filter(target -> {
            BlockType type = blockTypeAt(event, target);
            if (type != null && worldConfig.interactionWhitelist.contains(type.id())) {
                return true;
            }
            boolean canUse;
            String what;
            if (type != null && FabricBlockKinds.isDripleaf(type)
                    && query.queryState(target, associable, Flags.USE_DRIPLEAF) == State.DENY) {
                tellErrorMessage(event, event.getCause(), target, "use that");
                return false;
            }

            if (type != null && FabricBlockKinds.isSign(type)) {
                // interact-sign 只压过区域 flag 组合。deny 取消这次右键，染色与上发光
                // 一并挡住。allow 且该面有服务端点击事件时放行整次右键，不再看 interact。
                // 未设置，或 allow 但没有这类事件时，继续走下面的常规判定。
                State signState = query.queryState(target, associable, FabricFlags.INTERACT_SIGN);
                if (signState == State.DENY) {
                    tellErrorMessage(event, event.getCause(), target, "use that");
                    return false;
                }
                if (signState == State.ALLOW && hasServerClickEvent(event, target)) {
                    return true;
                }
            }

            if (type == null) {
                canUse = query.testBuild(target, associable, combine(event));
                what = "use that";
            } else if (FabricBlockKinds.isConsideredBuildingIfUsed(type)) {
                canUse = query.testBuild(target, associable, combine(event));
                what = "use that";
            } else if (FabricBlockKinds.isInventoryBlock(type)) {
                canUse = query.testBuild(target, associable, combine(event, Flags.CHEST_ACCESS));
                what = "open that";
            } else if (FabricBlockKinds.isAnvil(type)) {
                canUse = query.testBuild(target, associable, combine(event, Flags.USE_ANVIL));
                what = "use that";
            } else if (FabricBlockKinds.isBed(type)) {
                canUse = query.testBuild(target, associable, combine(event, Flags.INTERACT, Flags.SLEEP));
                what = "sleep";
            } else if ("minecraft:respawn_anchor".equals(type.id())) {
                canUse = query.testBuild(target, associable, combine(event, Flags.INTERACT, Flags.RESPAWN_ANCHORS));
                what = "use anchors";
            } else if ("minecraft:tnt".equals(type.id())) {
                canUse = query.testBuild(target, associable, combine(event, Flags.INTERACT, Flags.TNT));
                what = "use explosives";
            } else if (FabricBlockKinds.isUseFlagApplicable(type)) {
                canUse = query.testBuild(target, associable, combine(event, Flags.INTERACT, Flags.USE));
                what = "use that";
            } else {
                canUse = query.testBuild(target, associable, combine(event, Flags.INTERACT));
                what = "use that";
            }

            if (!canUse) {
                tellErrorMessage(event, event.getCause(), target, what);
                return false;
            }
            return true;
        });
    }

    /**
     * 判断被右键的告示牌那一面是否存在服务端会执行的点击事件。
     *
     * <p>原版只执行命令、对话框与自定义动作三类点击事件，网址、复制与翻页
     * 只在客户端处理。因此这三类之外的事件不视为「有内容可点」，右键仍按
     * 原有规则处理，避免玩家借 {@code allow} 打开文本编辑器改字。</p>
     *
     * @param event  事件
     * @param target 被右键的方块位置
     * @return 是否存在服务端执行的点击事件
     */
    private static boolean hasServerClickEvent(UseBlockEvent event, Location target) {
        ServerPlayer player = event.getCause().getFirstPlayer();
        if (player == null) {
            return false;
        }
        BlockPos pos = new BlockPos(target.getBlockX(), target.getBlockY(), target.getBlockZ());
        if (!(player.level().getBlockEntity(pos) instanceof SignBlockEntity sign)) {
            return false;
        }
        boolean frontText = sign.isFacingFrontText(player);
        for (Component message : sign.getText(frontText).getMessages(player.isTextFilteringEnabled())) {
            ClickEvent click = message.getStyle().getClickEvent();
            if (click instanceof ClickEvent.RunCommand
                    || click instanceof ClickEvent.ShowDialog
                    || click instanceof ClickEvent.Custom) {
                return true;
            }
        }
        return false;
    }

    /**
     * 实体生成。
     *
     * <p>暂停期间，受检生物的生成直接取消，并向该世界里的玩家显示边界粒子。
     * 掉落物不在这里判断，{@code item-drop} 只由丢弃判定读取。经验球只看
     * {@code exp-drops} 和 {@code protection.disable-xp-orb-drops}，不叠加
     * {@code build}。生物走生成策略：自然生成看 {@code mob-spawning}，
     * 列出的类型看 {@code deny-spawn}。船、矿车和药水云在派发前已经放行，
     * 放置和喷溅不在这里判断。</p>
     *
     * <p>生成策略放行后，哪些生物事件还要查 {@code build} 见 {@link #needsBuildTest}：
     * 使用物品的生成按使用者判定，发射器刷怪蛋按非成员判定，拒绝时的提示动作是
     * {@code spawn that}。区域未启用或使用者绕过保护时不查。</p>
     *
     * @param event 事件
     */
    public void onSpawnEntity(SpawnEntityEvent event) {
        if (FabricWorldRules.denyHaltedSpawn(event)) {
            event.setCancelled(true);
            return;
        }
        if (event.getResult() == EventResult.ALLOW) {
            return;
        }

        com.sk89q.worldedit.world.entity.EntityType type = event.getEffectiveType();
        String typeId = type == null ? "" : type.id();
        if ("minecraft:item".equals(typeId)) {
            return;
        }
        if ("minecraft:experience_orb".equals(typeId)) {
            if (FabricWorldRules.denyExpSpawn(event.getTarget())) {
                event.setCancelled(true);
            }
            return;
        }
        boolean mob = event.isPreSpawn() || FabricSpawnPolicy.isCheckedMob(event);
        if (mob) {
            if (FabricSpawnPolicy.denies(event)) {
                tellErrorMessage(event, event.getCause(), event.getTarget(), "spawn that");
                event.setCancelled(true);
                return;
            }
            if (!needsBuildTest(event)) {
                return;
            }
        }
        if (!isRegionSupportEnabled(event.getWorld()) || isWhitelisted(event.getCause(), false)) {
            return;
        }

        RegionQuery query = createQuery();
        RegionAssociable associable = createRegionAssociable(event.getCause());
        Location target = event.getTarget();
        boolean canSpawn = query.testBuild(target, associable, combine(event));
        String what = mob ? "spawn that" : "place things";
        if (!canSpawn) {
            tellErrorMessage(event, event.getCause(), target, what);
            event.setCancelled(true);
        }
    }

    /**
     * 生成策略放行后，这次生物生成是否还要按区域 {@code build} 判定。
     *
     * <p>生成前检查到此结束。实体还不存在时，这是一次使用物品的生成，
     * 例如手持刷怪蛋。实体已经存在时，只有发射器刷怪蛋在
     * {@code event-handling.block-entity-spawns-with-untraceable-cause} 为 {@code true}
     * 时需要判定；手持刷怪蛋在使用时已经按使用者判定过。</p>
     *
     * @param event 生成事件
     * @return 需要按区域判定时返回 {@code true}
     */
    private static boolean needsBuildTest(SpawnEntityEvent event) {
        if (event.isPreSpawn()) {
            return false;
        }
        if (event.getEntity() == null) {
            return true;
        }
        return getWorldConfig(event.getWorld()).strictEntitySpawn
                && event.getSpawnReason() == EntitySpawnReason.DISPENSER;
    }

    /**
     * 实体被移除。
     *
     * <p>掉落物和经验球不在这里判断，{@code item-pickup} 只由拾取判定读取。
     * 画和物品展示框先看世界配置，区域启用后再看对应标志，标志未设置不算拒绝。
     * 物品展示框里的物品即将被打掉时派发的也是这一事件，判定与破坏展示框相同。
     * 盔甲架只看 {@code mobs.block-armor-stand-destroy}。载具只在
     * {@code vehicle-destroy} 为拒绝时取消。</p>
     *
     * @param event 事件
     */
    public void onDestroyEntity(DestroyEntityEvent event) {
        if (event.getResult() == EventResult.ALLOW) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity == null) {
            return;
        }
        String typeId = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        if ("minecraft:item".equals(typeId) || "minecraft:experience_orb".equals(typeId)) {
            return;
        }

        FabricWorldConfiguration worldConfig = getWorldConfig(event.getWorld());
        Location target = event.getTarget();
        if (entity instanceof net.minecraft.world.entity.decoration.painting.Painting
                && worldConfig.blockEntityPaintingDestroy) {
            tellErrorMessage(event, event.getCause(), target, "break paintings");
            event.setCancelled(true);
            return;
        }
        if (entity instanceof net.minecraft.world.entity.decoration.ItemFrame
                && worldConfig.blockEntityItemFrameDestroy) {
            tellErrorMessage(event, event.getCause(), target, "break item frames");
            event.setCancelled(true);
            return;
        }
        if (entity instanceof net.minecraft.world.entity.decoration.ArmorStand
                && worldConfig.blockEntityArmorStandDestroy) {
            tellErrorMessage(event, event.getCause(), target, "break armor stands");
            event.setCancelled(true);
            return;
        }
        if (!isRegionSupportEnabled(event.getWorld()) || isWhitelisted(event.getCause(), false)) {
            return;
        }

        RegionQuery query = createQuery();
        RegionAssociable associable = createRegionAssociable(event.getCause());
        if (entity instanceof net.minecraft.world.entity.decoration.painting.Painting) {
            if (query.queryState(target, associable, Flags.ENTITY_PAINTING_DESTROY) == State.DENY) {
                tellErrorMessage(event, event.getCause(), target, "break paintings");
                event.setCancelled(true);
            }
            return;
        }
        if (entity instanceof net.minecraft.world.entity.decoration.ItemFrame) {
            if (query.queryState(target, associable, Flags.ENTITY_ITEM_FRAME_DESTROY) == State.DENY) {
                tellErrorMessage(event, event.getCause(), target, "break item frames");
                event.setCancelled(true);
            }
            return;
        }
        if (entity instanceof net.minecraft.world.entity.decoration.ArmorStand) {
            return;
        }
        if (FabricEntityKinds.isVehicle(entityTypeOf(entity))) {
            if (query.queryState(target, associable, Flags.DESTROY_VEHICLE) == State.DENY) {
                tellErrorMessage(event, event.getCause(), target, "break vehicles");
                event.setCancelled(true);
            }
            return;
        }

        if (!query.testBuild(target, associable, combine(event))) {
            tellErrorMessage(event, event.getCause(), target, "break things");
            event.setCancelled(true);
        }
    }

    /**
     * 实体被使用：敌对／环境生物只看事件自带的 flag，装饰物按搭建行为判定，
     * 其余按 {@code INTERACT} 判定。已经放着物品的展示框只看
     * {@code item-frame-rotation}，未设置不取消这次旋转。
     *
     * @param event 事件
     */
    public void onUseEntity(UseEntityEvent event) {
        if (event.getResult() == EventResult.ALLOW) {
            return;
        }
        if (!isRegionSupportEnabled(event.getWorld()) || isWhitelisted(event.getCause(), false)) {
            return;
        }

        Entity entity = event.getEntity();
        Location target = event.getTarget();
        RegionQuery query = createQuery();
        RegionAssociable associable = createRegionAssociable(event.getCause());

        if (entity instanceof net.minecraft.world.entity.decoration.ItemFrame frame && !frame.getItem().isEmpty()) {
            if (query.queryState(target, associable, Flags.ITEM_FRAME_ROTATE) == State.DENY) {
                tellErrorMessage(event, event.getCause(), target, "use that");
                event.setCancelled(true);
            }
            return;
        }

        boolean canUse;
        String what;
        if (FabricEntityKinds.isHostile(entity) || FabricEntityKinds.isAmbient(entity) || entity instanceof ServerPlayer) {
            canUse = event.getRelevantFlags().isEmpty()
                    || query.queryState(target, associable, combine(event)) != State.DENY;
            what = "use that";
        } else if (FabricEntityKinds.isConsideredBuildingIfUsed(entity)) {
            canUse = query.testBuild(target, associable, combine(event));
            what = "change that";
        } else {
            canUse = query.testBuild(target, associable, combine(event, Flags.INTERACT));
            what = "use that";
        }

        if (!canUse) {
            tellErrorMessage(event, event.getCause(), target, what);
            event.setCancelled(true);
        }
    }

    /**
     * 实体受伤：命令直接造成的伤害放行，其余按目标与来源分成五条判定路径。
     *
     * <p>{@code /kill} 与不写 {@code by} 的 {@code /damage} 造成的伤害没有来源实体，
     * 世界配置和区域都不参与判定。没有来源的其它伤害在这里按非成员查询，
     * {@code BUILD} 为 deny 的区域里非敌对生物就吃不到这份伤害。</p>
     *
     * <ol>
     *   <li>玩家互打：攻击者与目标所在位置都要通过 {@code BUILD}，且两处
     *       {@code PVP} 都不能是 DENY；</li>
     *   <li>敌对或环境生物：伤害类型判定之后，再查询事件自带的 flag。
     *       列表为空时没有额外 flag，查询结果不是拒绝；</li>
     *   <li>玩家被非玩家伤害：同样查询事件自带的 flag。类型与配置判定
     *       已经先执行，空列表不会跳过它们；</li>
     *   <li>非敌对生物（动物等）：{@code BUILD} 加 {@code DAMAGE_ANIMALS}；</li>
     *   <li>其余实体：{@code BUILD} 加 {@code INTERACT}。</li>
     * </ol>
     *
     * @param event 事件
     */
    public void onDamageEntity(DamageEntityEvent event) {
        if (event.getResult() == EventResult.ALLOW) {
            return;
        }
        // 命令直接造成的伤害没有来源实体，不查询世界配置，也不查询区域。
        if (FabricDamagePolicy.isCommandDamage(event)) {
            return;
        }
        // 伤害类型和世界配置不依赖「相关 flag 列表是否为空」。区域未启用时配置仍然生效。
        if (FabricDamagePolicy.deny(event)) {
            event.setCancelled(true);
            return;
        }
        if (!isRegionSupportEnabled(event.getWorld())) {
            return;
        }

        Entity target = event.getEntity();
        ServerPlayer attacker = event.getCause().getFirstPlayer();
        boolean pvp = target instanceof ServerPlayer && attacker != null && attacker != target;
        if (isWhitelisted(event.getCause(), pvp)) {
            return;
        }

        RegionQuery query = createQuery();
        RegionAssociable associable = createRegionAssociable(event.getCause());
        Location location = event.getTarget();

        boolean canDamage;
        String what;
        if (pvp) {
            LocalPlayer localAttacker = FabricPlayer.wrap(attacker);
            canDamage = query.testBuild(location, associable, combine(event, Flags.PVP))
                    && query.queryState(location, localAttacker, combine(event, Flags.PVP)) != State.DENY
                    && query.queryState(toLocation(attacker), localAttacker, combine(event, Flags.PVP)) != State.DENY;
            what = "PvP";
        } else if (FabricEntityKinds.isHostile(target) || FabricEntityKinds.isAmbient(target)) {
            canDamage = query.queryState(location, associable, combine(event)) != State.DENY;
            what = "hit that";
        } else if (target instanceof ServerPlayer) {
            canDamage = query.queryState(location, associable, combine(event)) != State.DENY;
            what = "damage that";
        } else if (FabricEntityKinds.isNonHostile(target)) {
            canDamage = query.testBuild(location, associable, combine(event, Flags.DAMAGE_ANIMALS));
            what = "harm that";
        } else {
            canDamage = query.testBuild(location, associable, combine(event, Flags.INTERACT));
            what = "hit that";
        }

        if (!canDamage) {
            tellErrorMessage(event, event.getCause(), location, what);
            event.setCancelled(true);
        }
    }

    /**
     * 取得全局配置管理器。
     *
     * @return 配置管理器
     */
    private static FabricConfigurationManager getConfig() {
        return FabricWorldGuardPlatform.instance().getConfigurationManager();
    }

    /**
     * 取得某个世界的配置。
     *
     * @param world 世界
     * @return 世界配置
     */
    private static FabricWorldConfiguration getWorldConfig(World world) {
        return getConfig().get(world);
    }

    /**
     * {@code regions.nether-portal-protection} 为 {@code true} 时保护下界传送门方块。
     *
     * @param world 世界
     * @return 需要拦住传送门方块的破坏时返回 {@code true}
     */
    private static boolean protectsNetherPortal(World world) {
        return world != null && getWorldConfig(world).regionNetherPortalProtection;
    }

    /**
     * 目标方块是下界传送门时返回 {@code true}。
     *
     * @param target 被破坏的位置
     * @return 是下界传送门方块时返回 {@code true}
     */
    private static boolean isNetherPortal(Location target) {
        BlockType type = target.getExtent().getBlock(target.toVector().toBlockPoint()).getBlockType();
        return type == BlockTypes.NETHER_PORTAL;
    }

    /**
     * 判断世界是否启用了区域支持。
     *
     * @param world 世界
     * @return 是否启用
     */
    private static boolean isRegionSupportEnabled(World world) {
        return getWorldConfig(world).useRegions;
    }

    /**
     * 创建区域查询。
     *
     * @return 查询对象
     */
    private static RegionQuery createQuery() {
        return FabricWorldGuardPlatform.instance().getRegionContainer().createQuery();
    }

    /**
     * 根据原因链创建区域关联者。
     *
     * <p>根因是玩家时直接用它查询权限；根因是其它实体或方块时用「延迟区域重叠
     * 关联」，即在实际查询时按该位置所在区域决定成员身份。</p>
     *
     * @param cause 原因链
     * @return 区域关联者
     */
    private RegionAssociable createRegionAssociable(Cause cause) {
        if (!cause.isKnown()) {
            return Associables.constant(Association.NON_MEMBER);
        }

        Object rootCause = cause.getRootCause();
        if (rootCause instanceof ServerPlayer player) {
            return FabricPlayer.wrap(player);
        } else if (rootCause instanceof Entity entity) {
            RegionQuery query = createQuery();
            WorldConfiguration config = getWorldConfig(FabricWorlds.of(entity));
            return new DelayedRegionOverlapAssociation(query, toLocation(entity),
                    config.useMaxPriorityAssociation);
        } else if (rootCause instanceof BlockRef block) {
            RegionQuery query = createQuery();
            return new DelayedRegionOverlapAssociation(query, block.getLocation(),
                    getWorldConfig(block.getWorld()).useMaxPriorityAssociation);
        } else {
            return Associables.constant(Association.NON_MEMBER);
        }
    }

    /**
     * 判断原因是否应被忽略（绕过硬性保护）。
     *
     * <p>根因必须是 {@link ServerPlayer}，否则不忽略。PvP 不忽略。
     * {@code regions.fake-player-build-override} 为 true 时，NPC、Forge 假人 UUID
     * 和方括号名字的玩家会跳过放置、破坏、使用方块、使用实体、生成、移除，
     * 以及非 PvP 伤害的区域判定。</p>
     *
     * @param cause 原因链
     * @param pvp   是否为玩家对战
     * @return 是否忽略
     */
    private static boolean isWhitelisted(Cause cause, boolean pvp) {
        if (pvp || !(cause.getRootCause() instanceof ServerPlayer player)) {
            return false;
        }
        World world = FabricWorlds.of(player);
        if (world != null && getWorldConfig(world).fakePlayerBuildOverride && FabricFakePlayers.isFakePlayer(player)) {
            return true;
        }
        LocalPlayer localPlayer = FabricPlayer.wrap(player);
        return WorldGuard.getInstance().getPlatform().getSessionManager()
                .hasBypass(localPlayer, localPlayer.getWorld());
    }

    /**
     * 向事件根因玩家发送拒绝消息。
     *
     * <p>只在根因是玩家、事件不是静默、原因不是间接时发送，并按 500 毫秒节流，
     * 避免一次批量事件刷屏。边界粒子在节流之前发送，文字被节流时粒子仍会显示。
     * 全局 {@code use-particle-effects} 为 {@code false} 时不显示粒子。</p>
     *
     * @param event    事件
     * @param cause    原因链
     * @param location 触发位置
     * @param what     被拒绝的动作描述
     */
    @SuppressWarnings("deprecation")
    private void tellErrorMessage(DelegateEvent event, Cause cause, Location location, String what) {
        if (event.isSilent() || cause.isIndirect()) {
            return;
        }
        if (!(cause.getRootCause() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level() instanceof ServerLevel) {
            FabricBoundaryEffects.show(player, location);
        }

        long now = System.currentTimeMillis();
        Long lastTime = FabricMetadata.getIfPresent(player, DENY_MESSAGE_KEY, Long.class);
        if (lastTime != null && now - lastTime < LAST_MESSAGE_DELAY) {
            return;
        }

        LocalPlayer localPlayer = FabricPlayer.wrap(player);
        String message = createQuery().queryValue(location, localPlayer, Flags.DENY_MESSAGE);
        formatAndSendDenyMessage(what, localPlayer, message);
        FabricMetadata.put(player, DENY_MESSAGE_KEY, now);
    }

    /**
     * 替换宏与颜色代码后把拒绝消息发给玩家。
     *
     * @param what        被拒绝的动作描述
     * @param localPlayer 目标玩家
     * @param message     原始消息
     */
    private static void formatAndSendDenyMessage(String what, LocalPlayer localPlayer, @Nullable String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        String formatted = WorldGuard.getInstance().getPlatform().getMatcher().replaceMacros(localPlayer, message);
        formatted = com.sk89q.worldguard.commands.CommandUtils.replaceColorMacros(formatted);
        localPlayer.printRaw(formatted.replace("%what%", what));
    }

    /**
     * 把事件的相关 flag 追加到给定 flag 数组末尾。
     *
     * @param event 事件
     * @param flags 基础 flag
     * @return 合并后的数组
     */
    private static StateFlag[] combine(DelegateEvent event, StateFlag... flags) {
        List<StateFlag> extra = event.getRelevantFlags();
        StateFlag[] combined = Arrays.copyOf(flags, flags.length + extra.size());
        for (int i = 0; i < extra.size(); i++) {
            combined[flags.length + i] = extra.get(i);
        }
        return combined;
    }

    /**
     * 取得事件目标位置处的方块类型。
     *
     * <p>批量事件里不同位置的方块类型可能不同，因此先按坐标匹配；匹配不到时回退
     * 到列表里的第一个方块，列表为空则返回 {@code null}。</p>
     *
     * @param event  事件
     * @param target 目标位置
     * @return 方块类型，列表为空时返回 {@code null}
     */
    @Nullable
    private static BlockType blockTypeAt(UseBlockEvent event, Location target) {
        for (BlockRef block : event.getBlocks()) {
            if (block.getPosition().x() == target.getBlockX()
                    && block.getPosition().y() == target.getBlockY()
                    && block.getPosition().z() == target.getBlockZ()) {
                return block.getType();
            }
        }
        return event.getBlocks().isEmpty() ? null : event.getBlocks().get(0).getType();
    }

    /**
     * 把实体位置转换成 WorldEdit 位置。
     *
     * @param entity 实体
     * @return 位置
     */
    private static Location toLocation(Entity entity) {
        return new Location(FabricWorlds.of(entity), entity.getX(), entity.getY(), entity.getZ());
    }

    /**
     * 取得实体的 WorldEdit 实体类型。
     *
     * @param entity 实体
     * @return 实体类型
     */
    @Nullable
    private static com.sk89q.worldedit.world.entity.EntityType entityTypeOf(Entity entity) {
        return com.sk89q.worldedit.world.entity.EntityType.REGISTRY.get(
                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
    }

}
