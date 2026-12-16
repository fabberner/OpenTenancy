package org.opentenancy.shared.crypto;

import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;

/**
 * A stored password or token cannot be decrypted, because APP_SECRET_KEY is missing or not the one it was stored with
 * (requirement 211). Whoever entered it must enter it again, or the installation needs the old key back.
 */
public class SecretUnreadableException extends ConflictException {

    SecretUnreadableException() {
        super(ProblemCodes.SECRET_UNREADABLE, "The stored password cannot be read (APP_SECRET_KEY missing or changed).");
    }
}
