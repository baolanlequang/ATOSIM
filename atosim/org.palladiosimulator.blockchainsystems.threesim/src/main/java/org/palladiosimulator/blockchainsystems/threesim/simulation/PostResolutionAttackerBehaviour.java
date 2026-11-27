package org.palladiosimulator.blockchainsystems.threesim.simulation;

/**
 * AK_v2 B.3: what the attacker does once the measured attempt is resolved (configuration key
 * postResolutionAttackerBehaviour).
 * HONEST (campaign default, option (ii)): it mines honestly from then on, publishing any block it still
 * withholds, and the round may not end while any attacker block is withheld.
 * CONTINUE (diagnostics only, option (i)): it keeps attacking; only the measured attempt holds the round open.
 */
public enum PostResolutionAttackerBehaviour {
    HONEST,
    CONTINUE;

    public static PostResolutionAttackerBehaviour fromConfig(String value) {
        if (value == null || value.isBlank()) return HONEST;
        return switch (value.strip().toLowerCase()) {
            case "honest" -> HONEST;
            case "continue" -> CONTINUE;
            default -> throw new IllegalArgumentException(
                    "postResolutionAttackerBehaviour must be \"honest\" or \"continue\", got \"" + value + "\"");
        };
    }
}
