package org.palladiosimulator.blockchainsystems.core.behavior;

/**
 * One attack attempt of an attacker node (AK_v2_plan A.1). An attempt opens at the attacker's first deviation from
 * honest mining while no attempt is open: its first own block mined while synced, or (trail-stubborn, reading A) the
 * refusal of a public block while synced. Its fork point F and start time are fixed when it opens; later blocks of the
 * same attempt, a race, trailing and a catch-up never move them (unlike the old per-branch start time, AK finding 1).
 *
 * The attacker lineage of the attempt is every block that descends from {@link #getFirstBlockHash()}, the attacker's
 * first own block of the attempt (null until the attacker has mined one). The attempt is closed by the behaviour:
 * ABANDONED when the attacker adopts a public block that does not descend from that lineage, ADOPTED when it adopts a
 * public block that does. An attempt without an own block is discarded instead of closed (decision T-5).
 *
 * Pure bookkeeping: no strategy decision reads it. The simulation monitor reads the round's first attempt with an own
 * block (the measured attempt) for status, depths and the end rule.
 */
public class AttackAttempt {

    public enum State { OPEN, ABANDONED, ADOPTED }

    private final int _id;
    private final String _forkPointHash;
    private final long _forkPointHeight;
    private final long _startTime;
    private String _firstBlockHash;
    private State _state = State.OPEN;
    private long _closeTime = Long.MIN_VALUE;

    public AttackAttempt(int id, String forkPointHash, long forkPointHeight, long startTime) {
        _id = id;
        _forkPointHash = forkPointHash;
        _forkPointHeight = forkPointHeight;
        _startTime = startTime;
    }

    public int getId() { return _id; }
    /** F: the block the attempt forks from. */
    public String getForkPointHash() { return _forkPointHash; }
    /** Height of F (genesis = 1), or -1 if the attacker did not know it when the attempt opened. */
    public long getForkPointHeight() { return _forkPointHeight; }
    public long getStartTime() { return _startTime; }
    /** The attacker's first own block of the attempt, i.e. the root of its lineage; null while it has none. */
    public String getFirstBlockHash() { return _firstBlockHash; }
    public State getState() { return _state; }
    public boolean isOpen() { return _state == State.OPEN; }
    /** Time the behaviour closed the attempt, or Long.MIN_VALUE while open. */
    public long getCloseTime() { return _closeTime; }

    void setFirstBlockHash(String hash) {
        if (_firstBlockHash == null) _firstBlockHash = hash;
    }

    void close(State state, long time) {
        if (_state != State.OPEN) return;
        _state = state;
        _closeTime = time;
    }
}
