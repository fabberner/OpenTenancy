/**
 * Jurisdiction of a property (requirement 064, ADR-033): the country of the property address decides which legal
 * rules apply. Germany is implemented; Austria, Switzerland and other countries are a framework – the functions work,
 * the German legal automatics answer "not covered". The rules themselves stay in the modules that own them, behind an
 * interface per legal area with one implementation per jurisdiction.
 */
package org.opentenancy.jurisdiction;
