package org.opentenancy.contacts;

/** A bank account of a contact as stored; the IBAN is normalized (no spaces, upper case). */
record BankAccount(long id, String iban, String bic, String accountHolder, int version) {
}
