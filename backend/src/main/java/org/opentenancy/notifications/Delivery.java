package org.opentenancy.notifications;

/** How a user learns of a kind of notification besides the bell (decision 382). */
public enum Delivery {
    /** An email right away; occasions of the same kind within a few minutes are bundled. */
    IMMEDIATE,
    /** The daily summary at 7:00 Europe/Berlin. */
    DAILY,
    /** The bell only. */
    OFF
}
