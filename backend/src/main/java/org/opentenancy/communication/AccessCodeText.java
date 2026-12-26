package org.opentenancy.communication;

import java.util.regex.Pattern;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.security.Permission;

/**
 * Hides access codes of the portal in texts of letters and emails: whoever knows a code can open the portal access of
 * its recipient, so only users who may invite to the portal see it.
 */
final class AccessCodeText {

    private static final Pattern CODE = Pattern.compile("PM-[0-9A-Z]{4}-[0-9A-Z]{4}");
    private static final String HIDDEN = "PM-••••-••••";

    private AccessCodeText() {
    }

    static boolean contains(String text) {
        return text != null && CODE.matcher(text).find();
    }

    static String shown(String text, UserAuthentication authentication) {
        return text == null || authentication.user().has(Permission.PORTAL_INVITE) ? text
                : CODE.matcher(text).replaceAll(HIDDEN);
    }
}
