/**
 * Reports and charts (requirement 068, ADR-035): letting, rents and arrears, costs and finances, computed on request
 * from the tables of the other modules (read only, row-level security as everywhere); no tables of its own. The
 * calculations are pure functions ({@link org.opentenancy.reports.Letting}, {@link
 * org.opentenancy.reports.YearSplit}) so that they can be checked with examples calculated by hand.
 */
package org.opentenancy.reports;
