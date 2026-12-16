package org.opentenancy.shared.validation;

import java.time.LocalDate;

/** Something valid from one date to another; both ends are optional (open). */
public interface Period {

    LocalDate validFrom();

    LocalDate validTo();
}
