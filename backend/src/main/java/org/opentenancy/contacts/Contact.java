package org.opentenancy.contacts;

/** A contact as stored; {@code displayName} is "Last name, first name" or the company name. */
record Contact(long id, ContactData data, String displayName, int version) {

    @Override
    public String toString() {
        return "Contact[id=" + id + ", version=" + version + "]";
    }
}
