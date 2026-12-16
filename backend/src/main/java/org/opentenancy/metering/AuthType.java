package org.opentenancy.metering;

/** How the web service of a metering company is accessed; FILE: no web service, data come as files. */
enum AuthType {
    FILE,
    BASIC,
    OAUTH2
}
