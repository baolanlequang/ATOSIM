package org.palladiosimulator.blockchainsystems.core.behavior;

import org.palladiosimulator.blockchainsystems.core.block.abstractions.Block;
import org.palladiosimulator.blockchainsystems.core.block.abstractions.BlockAppendingResult;
import org.palladiosimulator.blockchainsystems.core.block.abstractions.BlockAppendingResultType;
import org.palladiosimulator.blockchainsystems.core.block.abstractions.BlockType;
import org.palladiosimulator.blockchainsystems.core.propagation.block.BlockPropagationStrategy;
import org.palladiosimulator.blockchainsystems.core.system.abstractions.BlockchainSystemNodeContext;

import java.util.HashSet;
import java.util.Set;

public class BehaviorUtils {

    public static final BehaviorUtils INSTANCE = new BehaviorUtils();

    /** Height (genesis = 1) of the block with this hash in the node's chain, or -1 if the node does not hold it. */
    public long heightOf(String hash, BlockchainSystemNodeContext context) {
        if (hash == null) return -1;
        Block b = context.getBlockchain().getBlock(hash);
        return b != null ? context.getBlockchain().getPositionOfBlock(b) : -1;
    }

    /**
     * AK_v2 B.3 option (ii), at the switch to honest mining: drop every block the attacker still withholds.
     * The blocks are not published, distributed or appended anywhere (not even locally); they simply cease
     * to exist. The private state is cleared, so the attacker mines on the public tip from now on. The
     * measured attempt is resolved only once it holds no withheld block, so the dropped blocks can only
     * belong to a later attempt.
     *
     * @return the number of dropped blocks
     */
    public int dropWithheldBlocks(AttackForkState state) {
        int dropped = state.getPrivateChain().size();
        while (!state.getPrivateChain().isEmpty()) {
            state.removeFirstPending();
        }
        state.clearContestOnly();
        state.setDeficit(0);
        state.setOwnTipHash(null);
        return dropped;
    }

    public boolean appendBlockToBlockchain(Block block, BlockchainSystemNodeContext context) {
        AppendOutcome outcome = appendBlockToBlockchainDetailed(block, context);
        return outcome == AppendOutcome.INCLUDED || outcome == AppendOutcome.FORKING;
    }

    public AppendOutcome appendBlockToBlockchainDetailed(Block block, BlockchainSystemNodeContext context) {
        return appendBlockToBlockchainInternal(block, context, new HashSet<>());
    }

    private AppendOutcome appendBlockToBlockchainInternal(
            Block block,
            BlockchainSystemNodeContext context,
            Set<String> visited
    ) {
        if (visited.contains(block.getHash())) return AppendOutcome.ALREADY_APPENDED;
        visited.add(block.getHash());

        BlockAppendingResult blockAppendingResult = context.getBlockchain().appendBlock(block);

        if (blockAppendingResult.getType() == BlockAppendingResultType.Appended) {
            Set<Block> orphanBlocks = context.getOrphanBlockPool().takeBlocksByPreviousBlockHash(block.getHash());
            for (Block orphanBlock : orphanBlocks) {
                AppendOutcome orphanOutcome = appendBlockToBlockchainInternal(orphanBlock, context, visited);
                if (orphanOutcome == AppendOutcome.INCLUDED || orphanOutcome == AppendOutcome.FORKING) {
                    context.getBlockPropagationStrategy().distribute(orphanBlock);
                }
            }

            BlockType blockType = blockAppendingResult.getBlockType();
            if (blockType == BlockType.IncludedBlock) return AppendOutcome.INCLUDED;
            if (blockType == BlockType.ForkingBlock) return AppendOutcome.FORKING;
            if (blockType == BlockType.StaleBlock) return AppendOutcome.STALE;
            return AppendOutcome.NOT_APPENDED;

        } else if (blockAppendingResult.getType() == BlockAppendingResultType.NotAppendedBecauseOrphanBlock) {
            // Ancestor fill (AC_fix_plan item 1.4): the gossip layer no longer re-delivers a block
            // this node has already received (BlockPropagationStrategy's known-block set), so a
            // parent the behaviour received but deliberately did not store (an attacker holding a
            // hidden lead) would otherwise never arrive and this block would stay an orphan for
            // good. Take the parent's body from the node's own store and append it first, without
            // calling the behaviour -- no strategy decision is re-triggered. Only the behaviour's
            // own decision to append a descendant reaches this point.
            Block parent = knownParentFromNetwork(block, context);
            if (parent != null && !visited.contains(parent.getHash())) {
                AppendOutcome parentOutcome = appendBlockToBlockchainInternal(parent, context, visited);
                if (parentOutcome == AppendOutcome.INCLUDED || parentOutcome == AppendOutcome.FORKING) {
                    context.getBlockPropagationStrategy().distribute(parent);
                }
                if (context.getBlockchain().hasBlockWithHash(parent.getHash())) {
                    visited.remove(block.getHash());
                    return appendBlockToBlockchainInternal(block, context, visited);
                }
            }
            context.getOrphanBlockPool().storeBlock(block);
            return AppendOutcome.ORPHAN;

        } else if (blockAppendingResult.getType() == BlockAppendingResultType.AlreadyAppended) {
            return AppendOutcome.ALREADY_APPENDED;

        } else {
            return AppendOutcome.NOT_APPENDED;
        }
    }

    // The parent's body, if this node received it over the network before and has not stored it
    // in its chain or orphan pool. A block this node mined itself is never filled in: an attacker's
    // own hidden block must only become public through the behaviour's own publication logic.
    private Block knownParentFromNetwork(Block block, BlockchainSystemNodeContext context) {
        String previousHash = block.getPreviousHash();
        if (previousHash == null) return null;
        if (!(context.getBlockPropagationStrategy() instanceof BlockPropagationStrategy blockPropagation)) return null;
        Block parent = blockPropagation.getKnownBlock(previousHash);
        if (parent == null) return null;
        if (context.getBlockchain().hasBlockWithHash(previousHash)
                || context.getOrphanBlockPool().hasBlockWithHash(previousHash)) return null;
        if (parent.getOriginId() != null && parent.getOriginId().equals(context.getId())) return null;
        return parent;
    }
}
