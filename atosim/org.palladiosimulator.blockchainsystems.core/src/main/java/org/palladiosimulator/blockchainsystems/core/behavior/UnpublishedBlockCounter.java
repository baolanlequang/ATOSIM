package org.palladiosimulator.blockchainsystems.core.behavior;

/**
 * Read-only view of an attack behaviour's private-branch progress, used by the simulation
 * monitor's end rule (AC_fix_plan item 2, decisions Q2/Q3) and by the per-replication
 * diagnostics. Implementations only expose state they already keep; nothing here influences a
 * strategy decision. Honest behaviours do not implement it and count as "nothing held".
 */
public interface UnpublishedBlockCounter {

    /** Sentinel for {@link #getBranchStartTime()} when no private branch has been started. */
    long NO_BRANCH = Long.MIN_VALUE;

    /** Number of mined attacker blocks that have not been published yet. */
    int getUnpublishedBlockCount();

    /**
     * Mined timestamp of the first block of the current private branch (the block that set the
     * branch's fork point), or {@link #NO_BRANCH}. An open contest and a trailing deficit belong
     * to this same branch.
     */
    long getBranchStartTime();

    /** True while a publicly visible contest (tie) created by the attacker is still open. */
    boolean hasOpenContest();

    /** Blocks the attacker trails the public chain by, as the behaviour tracks it (0 if not trailing). */
    int getTrailingDeficit();

    /**
     * Hidden blocks dropped because their publication appended as STALE or ALREADY_APPENDED, i.e.
     * they could no longer become public (AD_trail_check 5.5). Only the trail-stubborn behaviour
     * drops blocks; a non-zero count is a finding, not normal behaviour.
     */
    default long getDroppedUnpublishableBlockCount() {
        return 0;
    }

    /**
     * AK_v2_plan A.1: the round's first attack attempt in which this attacker mined an own block (the
     * measured attempt), or null before that. The simulation monitor decides status, depths and the
     * end rule from it.
     */
    default AttackAttempt getMeasuredAttempt() {
        return null;
    }

    /**
     * AK_v2 B.3 option (ii): from now on mine honestly on the public tip. Any block still withheld is
     * dropped without being published, distributed or appended, so no withheld branch remains. The
     * monitor calls this only once the measured attempt is resolved, which requires that the measured
     * attempt holds no withheld block; dropped blocks therefore belong to a later attempt.
     * Default: no-op.
     *
     * @return the number of withheld blocks dropped
     */
    default int switchToHonestMining(org.palladiosimulator.blockchainsystems.core.system.abstractions.BlockchainSystemNodeContext context) {
        return 0;
    }

    /** True once {@link #switchToHonestMining} was called. */
    default boolean isMiningHonestly() {
        return false;
    }

    /** True while the measured attempt is still the current one and has unpublished blocks. */
    default boolean measuredAttemptHasWithheldBlocks() {
        return false;
    }

    /**
     * Legacy end-rule test (v1, decisions Q2/Q3), no longer used by the simulation monitor (v2 decides
     * from the measured attempt). Q2/Q3: the attacker holds the round open iff its current private branch started at or
     * before the last recorded reorganization and still has unpublished blocks, an open contest
     * or a trailing deficit. A branch started after the last reorganization is a new attempt and
     * does not hold the round open.
     */
    default boolean holdsRoundOpen(long lastReorgTimestamp) {
        long start = getBranchStartTime();
        if (start == NO_BRANCH || start > lastReorgTimestamp) return false;
        return getUnpublishedBlockCount() > 0 || hasOpenContest() || getTrailingDeficit() > 0;
    }
}
