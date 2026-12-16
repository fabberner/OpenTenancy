package org.opentenancy.property;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The details of a property's house rules (requirement 079, decision 248), entered in the form and stored with each
 * version. Times as "HH:MM"; empty texts leave their sentence out.
 */
public record HouseRulesForm(
        @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Pattern(regexp = TIME) String quietNightFrom,
        @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Pattern(regexp = TIME) String quietNightTo,
        @Schema(requiredMode = RequiredMode.REQUIRED) boolean middayRest,
        @Pattern(regexp = TIME) String middayFrom,
        @Pattern(regexp = TIME) String middayTo,
        @Schema(requiredMode = RequiredMode.REQUIRED, description = "SERVICE or ROTA") @NotNull Duty cleaning,
        @Schema(requiredMode = RequiredMode.REQUIRED,
                description = "SERVICE, ROTA (only if the lease provides it) or NONE (not mentioned)") @NotNull
        Duty winterService,
        @Size(max = 300) String wasteLocation,
        @Schema(requiredMode = RequiredMode.REQUIRED) boolean wasteSeparation,
        @Size(max = 300) String bulkyWaste,
        @Size(max = 300) String laundryRoom,
        @Size(max = 300) String dryingRoom,
        @Schema(requiredMode = RequiredMode.REQUIRED) boolean balconyDrying,
        @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Grilling grilling,
        @Size(max = 300) String playAreas,
        @Size(max = 300) String bicycles,
        @Size(max = 300) String parking,
        @Schema(requiredMode = RequiredMode.REQUIRED) boolean frontDoorLockedAtNight,
        @Size(max = 300) String caretaker,
        @Size(max = 500) String emergency,
        @Size(max = 4000) String additions) {

    static final String TIME = "([01]\\d|2[0-3]):[0-5]\\d";

    /** Who does a duty: a service paid through the operating costs, the tenants in turns, or nobody named. */
    public enum Duty {
        SERVICE,
        ROTA,
        NONE
    }

    public enum Grilling {
        ELECTRIC_ONLY,
        ALLOWED,
        NOT_ALLOWED
    }

    /** The defaults of a first version: quiet at night 22:00–06:00, a cleaning service, waste separated. */
    static HouseRulesForm defaults() {
        return new HouseRulesForm("22:00", "06:00", false, "13:00", "15:00", Duty.SERVICE, Duty.SERVICE, null, true,
                null, null, null, true, Grilling.ELECTRIC_ONLY, null, null, null, true, null, null, null);
    }
}
