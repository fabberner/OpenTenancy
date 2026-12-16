package org.opentenancy.tickets;

import static org.assertj.core.api.Assertions.assertThat;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Every task kind of the code is allowed by the check constraint of the table task. */
@IntegrationTest
class TaskKindConstraintIntegrationTest {

    @Autowired
    private TestDatabase database;

    @Test
    void theDatabaseAllowsEveryTaskKind() {
        String definition = database.asOwner().fetchSingle(
                "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'task_kind_check'")
                .get(0, String.class);

        for (TaskKind kind : TaskKind.values()) {
            assertThat(definition).as(kind.name()).contains("'" + kind.name() + "'");
        }
    }
}
