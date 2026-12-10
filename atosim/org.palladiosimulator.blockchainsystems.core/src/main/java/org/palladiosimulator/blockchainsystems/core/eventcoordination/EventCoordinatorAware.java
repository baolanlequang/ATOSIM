package org.palladiosimulator.blockchainsystems.core.eventcoordination;

/**
 * Implemented by a termination condition that needs to inspect the round's event queue (AK_v2 B.1:
 * the simulation monitor's freeze-and-drain). SimulationRound binds the coordinator right after creating it.
 */
public interface EventCoordinatorAware {
    void bindEventCoordinator(EventCoordinatorImpl eventCoordinator);
}
