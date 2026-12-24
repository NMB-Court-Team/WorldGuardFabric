package net.astrorbits.worldguard.test;

import com.mojang.authlib.GameProfile;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.fabric.FabricWorldGuardPlatform;
import com.sk89q.worldguard.fabric.util.FabricWorlds;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.EquipmentDispenseItemBehavior;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariants;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;

import static com.sk89q.worldguard.protection.flags.StateFlag.State.ALLOW;
import static com.sk89q.worldguard.protection.flags.StateFlag.State.DENY;
import static net.astrorbits.worldguard.flags.FabricFlags.ARMOR_STAND_EQUIPMENT;
import static net.astrorbits.worldguard.flags.FabricFlags.ENTITY_ARMOR_STAND_DESTROY;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;

/**
 * 在独立测试世界中通过服务端收包入口验证玩家从区域外攻击、右键区域内的实体。
 * 用 {@code ./gradlew -PgameTests runGameTest} 运行，可用 {@code -PfaweJar=...} 指定本地依赖。
 */
public final class EntityBuildGameTest {
    @GameTest(maxTicks = 80)
    public void protectEntityChanges(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos target = test.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(target.north(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(target.below(), Blocks.STONE.defaultBlockState());
        RegionManager manager = WorldGuard.getInstance().getPlatform().getRegionContainer().get(FabricWorlds.of(level));
        test.assertTrue(manager != null, "WorldGuard did not load the test world");
        BlockVector3 point = BlockVector3.at(target.getX(), target.getY(), target.getZ());
        var region = new ProtectedCuboidRegion("wg_entity_test_" + UUID.randomUUID(), point, point.add(0, 1, 0));
        region.setFlag(Flags.INTERACT, ALLOW);
        region.setFlag(Flags.DAMAGE_ANIMALS, ALLOW);
        manager.addRegion(region);

        // 原版模拟玩家固定为创造模式。用本地连接创建生存玩家，才能核对物品是否真的转移。
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "WGTestPlayer"), false);
        var server = level.getServer();
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        try {
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(target.south(2)));
            test.assertTrue(player.connection.hasClientLoaded() && player.level() == level, "Player not ready");
            test.assertTrue(!region.contains(player.blockPosition().getX(), player.blockPosition().getY(),
                    player.blockPosition().getZ()), "Player must be outside the protected region");
            checkFrame(test, player, region, new ItemFrame(level, target, Direction.SOUTH));
            checkFrame(test, player, region, new GlowItemFrame(level, target, Direction.SOUTH));
            checkStand(test, player, region, target);
            checkStandFlags(test, player, region, target);
            checkAllay(test, player, region, target);
            checkCart(test, player, region, target);
            var painting = new Painting(level, target, Direction.SOUTH,
                    level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT).getOrThrow(PaintingVariants.KEBAB));
            test.assertTrue(level.addFreshEntity(painting), "Could not spawn painting");
            region.setFlag(Flags.BUILD, DENY);
            attack(player, painting);
            test.assertTrue(!painting.isRemoved(), "Denied painting was broken");
            region.setFlag(Flags.BUILD, null);
            region.getMembers().addPlayer(player.getUUID());
            region.setFlag(Flags.ENTITY_PAINTING_DESTROY, DENY);
            attack(player, painting);
            test.assertTrue(!painting.isRemoved(), "Member bypassed painting destruction denial");
            region.setFlag(Flags.ENTITY_PAINTING_DESTROY, null);
            attack(player, painting);
            test.assertTrue(painting.isRemoved(), "Member could not break painting");
            region.getMembers().removePlayer(player.getUUID());
            var crystal = new EndCrystal(level, target.getX() + .5, target.getY(), target.getZ() + .5);
            test.assertTrue(level.addFreshEntity(crystal), "Could not spawn crystal");
            region.setFlag(Flags.BUILD, DENY);
            attack(player, crystal);
            test.assertTrue(!crystal.isRemoved(), "Denied end crystal was destroyed");
            crystal.discard();
        } finally {
            manager.removeRegion(region.getId());
            if (player.connection != null) server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
        test.succeed();
    }

    private static void checkFrame(GameTestHelper test, ServerPlayer player, ProtectedCuboidRegion region, ItemFrame frame) {
        ServerLevel level = test.getLevel();
        test.assertTrue(level.addFreshEntity(frame), "Could not spawn frame");
        region.setFlag(Flags.BUILD, null);
        attack(player, frame);
        test.assertTrue(!frame.isRemoved(), "Non-member broke an empty frame");
        region.setFlag(Flags.ITEM_FRAME_ROTATE, ALLOW);
        player.setItemInHand(OFF_HAND, new ItemStack(Items.DIAMOND));
        interact(player, frame);
        test.assertTrue(frame.getItem().isEmpty() && player.getOffhandItem().is(Items.DIAMOND),
                "Rotation permission allowed insertion");
        region.setFlag(Flags.BUILD, ALLOW);
        interact(player, frame);
        test.assertTrue(frame.getItem().is(Items.DIAMOND) && player.getOffhandItem().isEmpty(), "Allowed insertion failed");
        region.setFlag(Flags.ITEM_FRAME_ROTATE, DENY);
        interact(player, frame);
        test.assertTrue(frame.getRotation() == 0, "Rotation denial was ignored");
        region.setFlag(Flags.BUILD, DENY);
        region.setFlag(Flags.ITEM_FRAME_ROTATE, null);
        interact(player, frame);
        test.assertTrue(frame.getRotation() == 0, "Interact permission allowed rotation");
        region.setFlag(Flags.ITEM_FRAME_ROTATE, ALLOW);
        interact(player, frame);
        test.assertTrue(frame.getRotation() == 1, "Explicit rotation allowance failed");
        attack(player, frame);
        test.assertTrue(!frame.isRemoved() && frame.getItem().is(Items.DIAMOND), "Denied punch removed the item");
        Arrow arrow = new Arrow(level, player, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
        frame.hurtServer(level, level.damageSources().arrow(arrow, player), 2.0F);
        test.assertTrue(frame.getItem().is(Items.DIAMOND), "Denied projectile removed the item");
        region.setFlag(Flags.ITEM_FRAME_ROTATE, null);
        region.setFlag(Flags.BUILD, ALLOW);
        region.setFlag(Flags.ENTITY_ITEM_FRAME_DESTROY, DENY);
        attack(player, frame);
        test.assertTrue(frame.getItem().is(Items.DIAMOND), "Frame destruction denial did not protect its contents");
        region.setFlag(Flags.ENTITY_ITEM_FRAME_DESTROY, null);
        attack(player, frame);
        test.assertTrue(!frame.isRemoved() && frame.getItem().isEmpty(), "Allowed punch failed to remove only the item");
        attack(player, frame);
        test.assertTrue(frame.isRemoved(), "Allowed empty frame did not break");
    }

    private static void checkStand(GameTestHelper test, ServerPlayer player, ProtectedCuboidRegion region, BlockPos pos) {
        ServerLevel level = test.getLevel();
        var stand = new ArmorStand(level, pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        test.assertTrue(level.addFreshEntity(stand), "Could not spawn armor stand");
        player.setItemInHand(MAIN_HAND, new ItemStack(Items.IRON_CHESTPLATE));
        region.setFlag(Flags.BUILD, DENY);
        interact(player, stand);
        test.assertTrue(stand.getItemBySlot(EquipmentSlot.CHEST).isEmpty() && player.getMainHandItem().is(Items.IRON_CHESTPLATE),
                "Denied armor equip changed an inventory");
        region.setFlag(Flags.BUILD, ALLOW);
        interact(player, stand);
        test.assertTrue(stand.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE) && player.getMainHandItem().isEmpty(),
                "Allowed armor equip failed");
        region.setFlag(Flags.BUILD, DENY);
        player.setItemInHand(MAIN_HAND, new ItemStack(Items.DIAMOND_CHESTPLATE));
        interact(player, stand);
        test.assertTrue(stand.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)
                && player.getMainHandItem().is(Items.DIAMOND_CHESTPLATE), "Denied armor swap changed an inventory");
        player.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        interact(player, stand);
        test.assertTrue(stand.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE) && player.getMainHandItem().isEmpty(),
                "Denied armor removal changed an inventory");
        region.setFlag(Flags.BUILD, ALLOW);
        interact(player, stand);
        test.assertTrue(stand.getItemBySlot(EquipmentSlot.CHEST).isEmpty() && player.getMainHandItem().is(Items.IRON_CHESTPLATE),
                "Allowed armor removal failed");
        region.setFlag(Flags.BUILD, DENY);
        player.setItemInHand(MAIN_HAND, new ItemStack(Items.FISHING_ROD));
        pull(player, stand);
        test.assertTrue(stand.getDeltaMovement().lengthSqr() == 0, "Denied fishing pull moved the stand");
        region.setFlag(Flags.BUILD, ALLOW);
        pull(player, stand);
        test.assertTrue(stand.getDeltaMovement().lengthSqr() > 0, "Allowed fishing pull had no effect");
        player.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        region.setFlag(Flags.BUILD, DENY);
        attack(player, stand);
        attack(player, stand);
        test.assertTrue(!stand.isRemoved(), "Denied attacks broke the stand");
        region.setFlag(Flags.BUILD, ALLOW);
        attack(player, stand);
        if (!stand.isRemoved()) attack(player, stand);
        test.assertTrue(stand.isRemoved(), "Allowed stand did not break");
    }

    private static void checkStandFlags(GameTestHelper test, ServerPlayer player, ProtectedCuboidRegion region, BlockPos pos) {
        var values = WorldGuard.getInstance().getFlagRegistry().unmarshal(Map.of(
                "entity-armor-stand-destroy", "deny", "armor-stand-equipment", "allow"), false);
        test.assertTrue(values.get(ENTITY_ARMOR_STAND_DESTROY) == DENY && values.get(ARMOR_STAND_EQUIPMENT) == ALLOW,
                "Armor stand flags did not load by name");

        var level = test.getLevel();
        var stand = new ArmorStand(level, pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        stand.setShowArms(true);
        test.assertTrue(level.addFreshEntity(stand), "Could not spawn stand with arms");
        region.setFlag(Flags.BUILD, DENY);
        region.setFlag(ENTITY_ARMOR_STAND_DESTROY, ALLOW);
        region.setFlag(ARMOR_STAND_EQUIPMENT, ALLOW);
        attack(player, stand);
        attack(player, stand);
        test.assertTrue(!stand.isRemoved(), "Destroy allowance bypassed build");

        var tag = new ItemStack(Items.NAME_TAG);
        tag.set(DataComponents.CUSTOM_NAME, Component.literal("Display"));
        player.setItemInHand(OFF_HAND, tag);
        player.connection.handleInteract(new ServerboundInteractPacket(stand.getId(), OFF_HAND, Vec3.ZERO, false));
        test.assertTrue(!stand.hasCustomName() && !tag.isEmpty(), "Equipment permission allowed naming");
        player.setItemInHand(MAIN_HAND, new ItemStack(Items.IRON_CHESTPLATE));
        interact(player, stand);
        test.assertTrue(stand.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)
                && player.getMainHandItem().isEmpty(), "Equipment allowance did not override build");
        player.setItemInHand(MAIN_HAND, new ItemStack(Items.DIAMOND_CHESTPLATE));
        interact(player, stand);
        test.assertTrue(stand.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE)
                && player.getMainHandItem().is(Items.IRON_CHESTPLATE), "Allowed equipment swap failed");

        region.setFlag(Flags.BUILD, ALLOW);
        region.setFlag(ARMOR_STAND_EQUIPMENT, DENY);
        region.setFlag(ENTITY_ARMOR_STAND_DESTROY, DENY);
        player.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        interact(player, stand);
        attack(player, stand);
        attack(player, stand);
        test.assertTrue(!stand.isRemoved() && stand.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE)
                && player.getMainHandItem().isEmpty(), "Build allowance bypassed stand protections");
        player.connection.handleInteract(new ServerboundInteractPacket(stand.getId(), OFF_HAND, Vec3.ZERO, false));
        test.assertTrue(stand.hasCustomName(), "Equipment denial blocked naming");

        region.setFlag(Flags.BUILD, DENY);
        region.setFlag(ARMOR_STAND_EQUIPMENT, ALLOW);
        interact(player, stand);
        test.assertTrue(player.getMainHandItem().is(Items.DIAMOND_CHESTPLATE)
                && stand.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "Destroy denial blocked equipment changes");
        player.setItemInHand(OFF_HAND, new ItemStack(Items.STICK));
        player.connection.handleInteract(new ServerboundInteractPacket(stand.getId(), OFF_HAND, Vec3.ZERO, false));
        test.assertTrue(stand.getMainHandItem().is(Items.STICK) && player.getOffhandItem().isEmpty(),
                "Could not give a held item with the off hand");
        region.setFlag(Flags.BUILD, ALLOW);
        region.setFlag(ARMOR_STAND_EQUIPMENT, DENY);
        player.connection.handleInteract(new ServerboundInteractPacket(stand.getId(), OFF_HAND, Vec3.ZERO, false));
        test.assertTrue(stand.getMainHandItem().is(Items.STICK) && player.getOffhandItem().isEmpty(),
                "Off hand bypassed equipment denial");

        checkDispenser(test, region, pos.north(), stand);
        region.setFlag(Flags.BUILD, ALLOW);
        region.setFlag(ENTITY_ARMOR_STAND_DESTROY, ALLOW);
        region.setFlag(ARMOR_STAND_EQUIPMENT, DENY);
        player.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        var config = FabricWorldGuardPlatform.instance().getConfigurationManager().get(FabricWorlds.of(level));
        boolean original = config.blockEntityArmorStandDestroy;
        try {
            config.blockEntityArmorStandDestroy = true;
            attack(player, stand);
            attack(player, stand);
            test.assertTrue(!stand.isRemoved(), "Region flag bypassed world destruction protection");
        } finally {
            config.blockEntityArmorStandDestroy = original;
        }
        attack(player, stand);
        if (!stand.isRemoved()) attack(player, stand);
        test.assertTrue(stand.isRemoved(), "Equipment denial blocked authorized destruction");
        region.setFlag(ENTITY_ARMOR_STAND_DESTROY, null);
        region.setFlag(ARMOR_STAND_EQUIPMENT, null);
    }

    private static void checkDispenser(GameTestHelper test, ProtectedCuboidRegion region, BlockPos pos, ArmorStand stand) {
        var level = test.getLevel();
        var state = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.SOUTH);
        level.setBlockAndUpdate(pos, state);
        var source = new BlockSource(level, pos, state, (DispenserBlockEntity) level.getBlockEntity(pos));
        var helmet = new ItemStack(Items.IRON_HELMET);
        EquipmentDispenseItemBehavior.INSTANCE.dispense(source, helmet);
        test.assertTrue(stand.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && helmet.getCount() == 1,
                "Denied dispenser changed the stand or consumed an item");
        region.setFlag(Flags.BUILD, DENY);
        region.setFlag(ARMOR_STAND_EQUIPMENT, ALLOW);
        EquipmentDispenseItemBehavior.INSTANCE.dispense(source, helmet);
        test.assertTrue(stand.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && helmet.isEmpty(),
                "Allowed dispenser did not equip the stand");
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
    }

    private static void checkAllay(GameTestHelper test, ServerPlayer player, ProtectedCuboidRegion region, BlockPos pos) {
        var allay = new Allay(EntityTypes.ALLAY, test.getLevel());
        allay.setPos(Vec3.atBottomCenterOf(pos));
        test.assertTrue(test.getLevel().addFreshEntity(allay), "Could not spawn allay");
        region.setFlag(Flags.BUILD, DENY);
        player.setItemInHand(OFF_HAND, new ItemStack(Items.DIAMOND));
        interact(player, allay);
        test.assertTrue(allay.getMainHandItem().isEmpty(), "Interact permission allowed giving an item to an allay");
        region.setFlag(Flags.BUILD, ALLOW);
        interact(player, allay);
        test.assertTrue(allay.getMainHandItem().is(Items.DIAMOND), "Allowed allay item transfer failed");
        allay.discard();
    }

    private static void checkCart(GameTestHelper test, ServerPlayer player, ProtectedCuboidRegion region, BlockPos pos) {
        var cart = new MinecartChest(EntityTypes.CHEST_MINECART, test.getLevel());
        cart.setPos(Vec3.atBottomCenterOf(pos));
        test.assertTrue(test.getLevel().addFreshEntity(cart), "Could not spawn chest minecart");
        region.setFlag(Flags.BUILD, DENY);
        interact(player, cart);
        test.assertTrue(player.containerMenu == player.inventoryMenu, "Interact permission opened a chest minecart");
        region.setFlag(Flags.CHEST_ACCESS, ALLOW);
        interact(player, cart);
        test.assertTrue(player.containerMenu != player.inventoryMenu, "Chest access did not open a chest minecart");
        player.closeContainer();
        region.setFlag(Flags.CHEST_ACCESS, null);
        var source = test.getLevel().damageSources().playerAttack(player);
        cart.hurtServer(test.getLevel(), source, 5);
        test.assertTrue(!cart.isRemoved() && cart.getDamage() == 0, "Damage accumulated on protected minecart");
        region.setFlag(Flags.DESTROY_VEHICLE, ALLOW);
        cart.hurtServer(test.getLevel(), source, 5);
        test.assertTrue(cart.isRemoved(), "Explicit vehicle destruction allowance failed");
        region.setFlag(Flags.DESTROY_VEHICLE, null);
    }

    private static void pull(ServerPlayer player, ArmorStand stand) {
        class TestHook extends FishingHook {
            TestHook() { super(player, player.level(), 0, 0); }
            void hit() { onHitEntity(new EntityHitResult(stand)); }
        }
        var hook = new TestHook();
        hook.setPos(stand.position());
        player.level().addFreshEntity(hook);
        hook.hit();
        hook.retrieve(player.getMainHandItem());
    }

    private static void attack(ServerPlayer player, Entity entity) {
        player.connection.handleAttack(new ServerboundAttackPacket(entity.getId()));
    }

    private static void interact(ServerPlayer player, Entity entity) {
        boolean stand = entity instanceof ArmorStand;
        player.connection.handleInteract(new ServerboundInteractPacket(entity.getId(), stand ? MAIN_HAND : OFF_HAND,
                stand ? new Vec3(0, 1.2, 0) : Vec3.ZERO, false));
    }
}
