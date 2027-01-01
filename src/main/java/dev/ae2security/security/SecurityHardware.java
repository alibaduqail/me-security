package dev.ae2security.security;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.security.IActionHost;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.IFacadeItem;
import appeng.blockentity.networking.CableBusBlockEntity;
import appeng.core.AppEng;
import appeng.items.materials.UpgradeCardItem;
import appeng.items.tools.powered.ColorApplicatorItem;
import appeng.me.cluster.IAEMultiBlock;
import appeng.me.helpers.IGridConnectedBlockEntity;
import appeng.parts.AEBasePart;
import appeng.util.InteractionUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/** Shared membership resolution for AE2 grid hardware, native or add-on, including non-exposed nodes. */
public final class SecurityHardware {
    private SecurityHardware() {}

    static final class Networks {
        final Set<IGrid> grids = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean unresolved;

        void add(IGridNode node) {
            if (node == null) unresolved = true;
            else grids.add(node.getGrid());
        }

        boolean protectedNetwork() {
            return unresolved || grids.stream().anyMatch(grid -> !grid.getService(ISecurityGrid.class).terminalIds().isEmpty());
        }
    }

    /**
     * Any block entity hosting an AE2 grid node is network hardware, whichever mod registered it: full blocks of
     * AE2 add-ons are protected like native ones. Add-on parts already live in AE2's own cable bus.
     */
    public static boolean gridHost(BlockEntity host) {
        return host instanceof IInWorldGridNodeHost || host instanceof IGridConnectedBlockEntity
                || host instanceof CableBusBlockEntity;
    }

    /** The networks of a block and, for a formed multiblock such as a crafting CPU, of every other member. */
    static Networks networks(BlockEntity host) {
        var result = new Networks();
        if (!gridHost(host)) return result;
        collect(host, result);
        // Every member reports the same cluster, so it is walked once here and never again per member: an open
        // crafting CPU screen asks this several times a tick, and a CPU can have thousands of blocks.
        if (host instanceof IAEMultiBlock<?> multiblock && multiblock.getCluster() != null) {
            var members = multiblock.getCluster().getBlockEntities();
            while (members.hasNext()) {
                var member = members.next();
                if (member != host && gridHost(member)) collect(member, result);
            }
        }
        return result;
    }

    private static void collect(BlockEntity host, Networks result) {
        if (host instanceof CableBusBlockEntity cableBus) {
            var center = cableBus.getPart(null);
            if (center != null) collect(center, result);
            for (var side : Direction.values()) {
                var part = cableBus.getPart(side);
                if (part != null) collect(part, result);
            }
        } else if (host instanceof IGridConnectedBlockEntity connected) {
            result.add(connected.getMainNode().getNode());
            for (var side : Direction.values()) {
                var node = connected.getGridNode(side);
                if (node != null) result.add(node);
            }
        } else if (host instanceof IInWorldGridNodeHost generic) {
            collectSides(generic, result);
        }
    }

    /**
     * A host outside AE2's networked block-entity hierarchy reports its nodes per side. A host that reports no
     * node at all has not joined a grid yet and is unresolved, like a native host whose main node is missing.
     */
    private static void collectSides(IInWorldGridNodeHost host, Networks result) {
        boolean found = host instanceof IActionHost actionHost && addPresent(actionHost.getActionableNode(), result);
        for (var side : Direction.values()) found |= addPresent(host.getGridNode(side), result);
        if (!found) result.unresolved = true;
    }

    private static boolean addPresent(IGridNode node, Networks result) {
        if (node == null) return false;
        result.add(node);
        return true;
    }

    static void collect(IPart part, Networks result) {
        // A missing node is only unresolved for parts that own one; a Cable Anchor never does.
        if (!nodeless(part)) result.add(part.getGridNode());
        var external = part.getExternalFacingNode();
        if (external != null) result.add(external);
    }

    /** AE2's Cable Anchor implements IPart directly and has no grid node at any time. */
    static boolean nodeless(IPart part) {
        return !(part instanceof AEBasePart) && part.getGridNode() == null;
    }

    /** A node-less part belongs to the cable it sits on, exactly like a facade. */
    static void collect(IPart part, IPartHost host, Networks result) {
        collect(part, result);
        var center = host.getPart(null);
        if (center != null && center != part && nodeless(part)) collect(center, result);
    }

    static boolean allowBuild(Networks networks, Player player) {
        return allow(networks, player, Permission.BUILD);
    }

    private static boolean allow(Networks networks, Player player, Permission permission) {
        if (player.level().isClientSide()) return true;
        if (networks.unresolved) {
            SecurityAccess.notice(player, AccessDecision.UNRESOLVED);
            return false;
        }
        for (var grid : networks.grids) {
            if (!SecurityAccess.allow(grid, player, permission, false)) return false;
        }
        return true;
    }

    public static boolean allowBuild(BlockEntity host, Player player) {
        return allowBuild(networks(host), player);
    }

    /** Moving an item by hand into or out of a machine without a screen takes Insert or Extract, as in a terminal. */
    public static boolean allowItemMove(BlockEntity host, Player player, Permission permission) {
        return allow(networks(host), player, permission);
    }

    public static boolean allowBuild(IPart part, Player player) {
        var networks = new Networks();
        collect(part, networks);
        return allowBuild(networks, player);
    }

    public static boolean loaded(Level level, BlockPos pos) {
        return level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static boolean protectedBlock(Level level, BlockPos pos) {
        return loaded(level, pos) && networks(level.getBlockEntity(pos)).protectedNetwork();
    }

    /** Capability wrappers also reject stale references after unload or block replacement. */
    public static boolean cellAutomationAllowed(BlockEntity host) {
        var level = host.getLevel();
        return level != null && !level.isClientSide() && !host.isRemoved() && loaded(level, host.getBlockPos())
                && level.getBlockEntity(host.getBlockPos()) == host && !networks(host).protectedNetwork();
    }

    private static boolean configures(ItemStack stack, Player player) {
        // Sneak-using an upgrade card installs it directly, without opening a menu.
        boolean upgrade = stack.getItem() instanceof UpgradeCardItem && InteractionUtil.isInAlternateUseMode(player);
        return upgrade || stack.getItem() instanceof IMemoryCard || stack.getItem() instanceof IFacadeItem
                || stack.getItem() instanceof ColorApplicatorItem
                || InteractionUtil.canWrenchRotate(stack) || InteractionUtil.canWrenchDisassemble(stack);
    }

    /** Runs before AE2's own tool-use event, including multipart memory-card operations. */
    public static void toolUse(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        if (event.isCanceled() || event.getLevel().isClientSide()) return;
        // AE2 15 applies the memory card or wrench in the main hand whichever hand was used, so an off-hand click
        // has to be judged by both.
        var stack = configures(player.getMainHandItem(), player) ? player.getMainHandItem() : event.getItemStack();
        if (!configures(stack, player)) return;
        if (!loaded(event.getLevel(), event.getPos())) return;
        var host = event.getLevel().getBlockEntity(event.getPos());
        boolean allowed;
        if (host instanceof CableBusBlockEntity cableBus
                && InteractionUtil.isInAlternateUseMode(player) && InteractionUtil.canWrenchDisassemble(stack)) {
            // Owners must be able to remove their own terminal to recover a conflicting grid.
            allowed = SecurityBreak.allowWrench(cableBus, player, event.getHitVec());
        } else if (host instanceof CableBusBlockEntity cableBus) {
            // Selection must use the same facade visibility and player context as AE2.
            AppEng.instance().setPartInteractionPlayer(player);
            appeng.api.parts.SelectedPart selected;
            try {
                selected = cableBus.getCableBus().selectPartWorld(event.getHitVec().getLocation());
            } finally {
                AppEng.instance().setPartInteractionPlayer(null);
            }
            if (selected.part != null) {
                var networks = new Networks();
                collect(selected.part, cableBus, networks);
                allowed = allowBuild(networks, player);
            } else if (selected.facade != null) {
                allowed = SecurityBreak.allowWrench(cableBus, player, event.getHitVec());
            } else {
                // The client reports where it clicked. AE2 puts a facade on the clicked face even when nothing is
                // there, so an empty spot needs Build on everything in the block.
                allowed = allowBuild(cableBus, player);
            }
        } else {
            allowed = allowBuild(host, player);
        }
        if (!allowed) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            SecurityPlacement.resyncPosition(player, event.getPos());
        }
    }
}
