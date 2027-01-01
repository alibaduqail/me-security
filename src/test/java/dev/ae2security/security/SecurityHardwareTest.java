package dev.ae2security.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.me.cluster.IAECluster;
import appeng.me.cluster.IAEMultiBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import dev.ae2security.support.BootstrapMinecraft;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;

/** Membership of a multiblock covers every member and costs one walk of the cluster, whatever its size. */
@BootstrapMinecraft
class SecurityHardwareTest {
    /** Larger than a crafting CPU players usually build, and enough to overflow the stack if walked recursively. */
    private static final int MEMBERS = 4096;

    private static final class Cluster implements IAECluster {
        final List<Member> members = new ArrayList<>();
        int walks;

        @Override public BlockPos getBoundsMin() { return BlockPos.ZERO; }
        @Override public BlockPos getBoundsMax() { return BlockPos.ZERO; }
        @Override public void updateStatus(boolean updateGrid) {}
        @Override public void destroy() {}
        @Override public boolean isDestroyed() { return false; }
        @Override public Iterator<? extends BlockEntity> getBlockEntities() {
            walks++;
            return members.iterator();
        }
    }

    private static final class Member extends BlockEntity implements IInWorldGridNodeHost, IAEMultiBlock<Cluster> {
        private final Cluster cluster;
        int visits;

        Member(Cluster cluster) {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            this.cluster = cluster;
        }

        @Override public IGridNode getGridNode(Direction side) {
            if (side == Direction.UP) visits++;
            return null;
        }
        @Override public void disconnect(boolean update) {}
        @Override public Cluster getCluster() { return cluster; }
        @Override public boolean isValid() { return true; }
    }

    @Test
    void aClusterIsWalkedOnceAndEveryMemberIsVisitedOnce() {
        var cluster = new Cluster();
        for (int i = 0; i < MEMBERS; i++) cluster.members.add(new Member(cluster));

        var networks = SecurityHardware.networks(cluster.members.get(MEMBERS / 2));

        assertEquals(1, cluster.walks, "the cluster must be walked once, not once per member");
        assertTrue(cluster.members.stream().allMatch(member -> member.visits == 1), "every member counts exactly once");
        assertTrue(networks.unresolved, "a member without a node leaves the whole multiblock unresolved");
    }

    @Test
    void anUnformedMemberIsJudgedByItself() {
        var alone = new Member(null);
        assertTrue(SecurityHardware.networks(alone).unresolved);
        assertEquals(1, alone.visits);
    }

    @Test
    void aBlockThatIsNotGridHardwareHasNoNetworks() {
        var chest = new BlockEntity(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState()) {};
        var networks = SecurityHardware.networks(chest);
        assertFalse(networks.unresolved);
        assertTrue(networks.grids.isEmpty());
        assertFalse(SecurityHardware.networks(null).protectedNetwork());
    }
}
