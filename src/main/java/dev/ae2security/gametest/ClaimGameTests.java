package dev.ae2security.gametest;

import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.block.IOwnerAwareBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import dev.ae2security.MESecurity;
import dev.ae2security.part.SecurityTerminalPart;
import dev.ae2security.security.Permission;
import dev.ae2security.security.SecurityAccess;
import dev.ae2security.security.SecuritySavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Only whoever built most of a network may secure it, or bridge their protected grid into it. */
@GameTestHolder(MESecurity.ID)
@PrefixGameTestTemplate(false)
public final class ClaimGameTests {
    private static final BlockPos CENTER = new BlockPos(2, 2, 2);

    private ClaimGameTests() {}

    /**
     * A real (non-fake) ServerPlayer with a fresh profile and a mock connection, beside the fixture so it never
     * blocks placement. It is removed from the player list straight away: a connected player left in the world
     * would receive AE2 effect packets from concurrently running tests and fail them.
     */
    private static ServerPlayer player(GameTestHelper helper, BlockPos pos) {
        var player = helper.makeMockServerPlayerInLevel();
        helper.getLevel().getServer().getPlayerList().remove(player);
        player.setPos(Vec3.atCenterOf(pos.offset(0, 0, 3)));
        return player;
    }

    private static void cable(ServerLevel level, BlockPos pos, ServerPlayer owner) {
        if (PartHelper.setPart(level, pos, null, owner, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT)) == null) {
            throw new IllegalStateException("Could not place GameTest cable");
        }
    }

    private static void drive(ServerLevel level, BlockPos pos, ServerPlayer owner) {
        level.setBlockAndUpdate(pos, AEBlocks.DRIVE.block().defaultBlockState());
        ((IOwnerAwareBlockEntity) level.getBlockEntity(pos)).setOwner(owner);
    }

    private static InteractionResult use(ServerLevel level, ServerPlayer player, ItemStack stack, BlockPos pos,
            Direction face) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(face.getStepX() * .49, face.getStepY() * .49,
                face.getStepZ() * .49), face, pos, false);
        return stack.getItem().useOn(new UseOnContext(level, player, InteractionHand.MAIN_HAND, stack, hit));
    }

    private static ItemStack terminalStack() {
        return MESecurity.TERMINAL_ITEM.get().getDefaultInstance();
    }

    private static ItemStack cableStack() {
        return AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT).asItem().getDefaultInstance();
    }

    private static boolean hasTerminal(ServerLevel level, BlockPos pos) {
        return PartHelper.getPart(level, pos, Direction.UP) != null;
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
    public static void strangerCannotSecureSomeoneElsesNetwork(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(CENTER);
        var builder = player(helper, center);
        var stranger = player(helper, center);
        cable(level, center, builder);
        cable(level, center.east(), builder);
        helper.runAfterDelay(20, () -> {
            var stack = terminalStack();
            helper.assertValueEqual(InteractionResult.FAIL, use(level, stranger, stack, center, Direction.UP),
                    "a stranger cannot secure a network they did not build");
            helper.assertTrue(stack.getCount() == 1 && !hasTerminal(level, center),
                    "a denied claim keeps the item and installs nothing");
            helper.assertTrue(use(level, builder, terminalStack(), center, Direction.UP).consumesAction()
                            && hasTerminal(level, center), "the builder may secure their own network");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
    public static void ownerlessNetworkCanBeSecuredByAnyone(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(CENTER);
        var anyone = player(helper, center);
        cable(level, center, null);
        cable(level, center.east(), null);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(use(level, anyone, terminalStack(), center, Direction.UP).consumesAction()
                            && hasTerminal(level, center), "a grid with no recorded owner has no one to lock out");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
    public static void addingCablesDoesNotLetAStrangerTakeOverABase(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(CENTER);
        var builder = player(helper, center);
        var stranger = player(helper, center);
        cable(level, center, builder);
        drive(level, center.east(), builder);
        helper.runAfterDelay(20, () -> {
            for (var side : new Direction[]{Direction.WEST, Direction.NORTH, Direction.SOUTH}) {
                helper.assertTrue(use(level, stranger, cableStack(), center, side).consumesAction(),
                        "precondition: anyone may add a cable to an unprotected network");
            }
            helper.runAfterDelay(5, () -> {
                helper.assertValueEqual(InteractionResult.FAIL, use(level, stranger, terminalStack(), center, Direction.UP),
                        "owning more cables than the builder does not make the base theirs");
                helper.assertFalse(hasTerminal(level, center), "a denied claim installs nothing");
                helper.assertTrue(use(level, builder, terminalStack(), center, Direction.UP).consumesAction()
                                && hasTerminal(level, center), "whoever built the drive may still secure the base");
                helper.succeed();
            });
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
    public static void whoeverBuiltMoreDevicesSecuresASharedNetwork(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(CENTER);
        var first = player(helper, center);
        var second = player(helper, center);
        cable(level, center, first);
        drive(level, center.east(), first);
        drive(level, center.west(), second);
        helper.runAfterDelay(20, () -> {
            helper.assertValueEqual(InteractionResult.FAIL, use(level, first, terminalStack(), center, Direction.UP),
                    "one device each: neither built more than the other");
            helper.assertValueEqual(InteractionResult.FAIL, use(level, second, terminalStack(), center, Direction.UP),
                    "one device each: neither built more than the other");
            drive(level, center.north(), second);
            helper.runAfterDelay(5, () -> {
                helper.assertValueEqual(InteractionResult.FAIL, use(level, first, terminalStack(), center, Direction.UP),
                        "the player with fewer devices cannot secure it");
                helper.assertTrue(use(level, second, terminalStack(), center, Direction.UP).consumesAction()
                                && hasTerminal(level, center), "the player with more devices can");
                helper.succeed();
            });
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
    public static void anOperatorBypassingChecksCanSecureAnyNetwork(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(CENTER);
        var builder = player(helper, center);
        var operator = player(helper, center);
        cable(level, center, builder);
        drive(level, center.east(), builder);
        helper.runAfterDelay(20, () -> {
            var players = level.getServer().getPlayerList();
            players.getOps().add(new ServerOpListEntry(operator.getGameProfile(), 2, false));
            try {
                helper.assertValueEqual(InteractionResult.FAIL, use(level, operator, terminalStack(), center, Direction.UP),
                        "an operator who is not bypassing follows the same rule");
                bypass(level, operator);
                helper.assertTrue(SecurityAccess.bypassing(operator), "precondition: the bypass is on");
                helper.assertTrue(use(level, operator, terminalStack(), center, Direction.UP).consumesAction()
                                && hasTerminal(level, center), "the bypass covers this check like every other one");
            } finally {
                if (SecurityAccess.bypassing(operator)) bypass(level, operator);
                players.getOps().remove(operator.getGameProfile());
            }
            helper.succeed();
        });
    }

    private static void bypass(ServerLevel level, ServerPlayer operator) {
        level.getServer().getCommands().performPrefixedCommand(
                operator.createCommandSourceStack().withSuppressedOutput(), "mesecurity bypass");
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
    public static void cableCannotBridgeOwnTerminalIntoForeignNetwork(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(CENTER);
        var mine = player(helper, center);
        var theirs = player(helper, center);
        cable(level, center, mine);
        PartHelper.setPart(level, center, Direction.UP, mine, MESecurity.TERMINAL_ITEM.get());
        cable(level, center.east(2), theirs);
        cable(level, center.east(2).above(), theirs);
        // One part of their network is mine, which is not enough to take over the rest.
        cable(level, center.east(2).below(), mine);
        helper.runAfterDelay(20, () -> {
            var bridge = cableStack();
            helper.assertValueEqual(InteractionResult.FAIL, use(level, mine, bridge, center, Direction.EAST),
                    "bridging a protected grid into someone else's network is a claim");
            helper.assertTrue(bridge.getCount() == 1 && level.isEmptyBlock(center.east()),
                    "a denied bridge keeps the cable item and places nothing");
            helper.assertTrue(use(level, mine, cableStack(), center, Direction.WEST).consumesAction(),
                    "extending one's own protected network stays allowed");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 100)
    public static void aBuilderCanConnectWhatTheOwnerBuilt(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(CENTER);
        var owner = player(helper, center);
        var builder = player(helper, center);
        cable(level, center, owner);
        var terminal = (SecurityTerminalPart) PartHelper.setPart(level, center, Direction.UP, owner,
                MESecurity.TERMINAL_ITEM.get());
        cable(level, center.east(2), owner);
        helper.runAfterDelay(20, () -> {
            helper.assertValueEqual(InteractionResult.FAIL, use(level, builder, cableStack(), center, Direction.EAST),
                    "a stranger cannot connect anything to a protected network");
            var data = SecuritySavedData.get(level.getServer());
            var id = terminal.terminalId();
            data.update(id, data.policy(id).trust(owner.getUUID(), builder.getUUID(), Permission.BUILD.bit()));
            helper.assertTrue(use(level, builder, cableStack(), center, Direction.EAST).consumesAction(),
                    "a trusted builder connects the owner's own unprotected section to the owner's network");
            helper.succeed();
        });
    }
}
