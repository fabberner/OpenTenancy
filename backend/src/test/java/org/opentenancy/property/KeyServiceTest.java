package org.opentenancy.property;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.opentenancy.property.KeyRepository.KeyKind;
import org.opentenancy.property.KeyRepository.KeyType;
import org.opentenancy.property.KeyRepository.KeyTypeData;
import org.opentenancy.property.KeyRepository.Lock;
import org.junit.jupiter.api.Test;

/** The locks a lost key affects (requirement 176, decision 480). */
class KeyServiceTest {

    private static KeyType type(KeyKind kind, String... locks) {
        return new KeyType(1, 7, new KeyTypeData(3L, "Schlüssel", kind, null,
                List.of(locks).stream().map(l -> new Lock(l, null, null)).toList()), "Anlage", List.of(), 0);
    }

    @Test
    void aNormalKeyAffectsItsOwnLocks() {
        assertThat(KeyService.affectedLocks(type(KeyKind.APARTMENT, "Wohnung 3", "Haustür"),
                List.of("Wohnung 3", "Haustür", "Kellertür"))).containsExactly("Wohnung 3", "Haustür");
    }

    @Test
    void aMasterKeyAffectsAllLocksOfItsSystemOnce() {
        assertThat(KeyService.affectedLocks(type(KeyKind.MASTER, "Haustür"),
                List.of("Haustür", "Kellertür", "Wohnung 3"))).containsExactly("Haustür", "Kellertür", "Wohnung 3");
    }
}
