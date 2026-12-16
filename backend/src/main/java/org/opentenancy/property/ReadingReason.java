package org.opentenancy.property;

/** Why a meter was read (requirement 013). */
enum ReadingReason {
    REGULAR,
    MOVE_IN,
    MOVE_OUT,
    METER_REPLACEMENT,
    SPECIAL
}
