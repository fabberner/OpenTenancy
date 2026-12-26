package org.opentenancy.processes;

import static org.opentenancy.jooq.Tables.PROCESS_STEP;
import static org.assertj.core.api.Assertions.assertThat;
import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TASK;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Process templates and running processes (requirement 062): steps with deadlines and tasks, automatic completion by
 * the linked function, skipping, cancelling, own copies of shipped templates and schedules of a property.
 */
@IntegrationTest
class ProcessIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private TestUser clerk;
    private TestUser reader;
    private long propertyId;
    private long unit;
    private long tenantContact;
    private final LocalDate start = BusinessDays.today().plusMonths(1).withDayOfMonth(1);

    @BeforeEach
    void setUp() {
        long tenant = database.createOrganization("Processes " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        clerk = database.createUser(tenant, "CLERK");
        reader = database.createUser(tenant, "READONLY");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        unit = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        tenantContact = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Jonas", "lastName": "Schulz"}
                """));
    }

    private long draftLease() {
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STANDARD",
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 700.00}],
                 "deposit": {"type": "CASH", "amount": 2100.00}, "activate": false}
                """.formatted(propertyId, unit, start, tenantContact)));
    }

    private String start(TestUser user, String template, String type, long objectId) {
        MvcTestResult result = post(user, "/api/v1/processes", """
                {"templateCode": "%s", "objectType": "%s", "objectId": %d, "referenceDate": "%s"}
                """.formatted(template, type, objectId, start));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return body(result);
    }

    private String process(long id) {
        return body(get(manager, "/api/v1/processes/" + id));
    }

    private static String status(String process, int position) {
        return JsonPath.read(process, "$.steps[" + position + "].status");
    }

    private static long stepId(String process, int position) {
        return ((Number) JsonPath.read(process, "$.steps[" + position + "].id")).longValue();
    }

    @Test
    void aNewLettingRunsWithDeadlinesTasksAndAutomaticSteps() {
        long lease = draftLease();
        String started = start(clerk, "NEW_LETTING", "LEASE", lease);
        long process = ((Number) JsonPath.read(started, "$.id")).longValue();
        assertThat(JsonPath.<String>read(started, "$.name")).isEqualTo("Neuvermietung");
        assertThat(JsonPath.<Integer>read(started, "$.total")).isEqualTo(9);
        // Deadlines from the lease start: 14 days before, 7 days before, on the day, 14 days after.
        assertThat(JsonPath.<String>read(started, "$.steps[0].dueDate")).isEqualTo(start.minusDays(14).toString());
        assertThat(JsonPath.<String>read(started, "$.steps[2].dueDate")).isEqualTo(start.minusDays(7).toString());
        assertThat(JsonPath.<String>read(started, "$.steps[5].dueDate")).isEqualTo(start.plusDays(14).toString());
        // Every open step is a task of the lease.
        assertThat(JsonPath.<List<String>>read(body(get(manager, "/api/v1/tasks?leaseId=" + lease + "&size=50")),
                "$.items[*].kind")).hasSize(9).containsOnly("PROCESS_STEP");
        // The same process cannot run twice on the lease.
        assertThat(post(clerk, "/api/v1/processes", """
                {"templateCode": "NEW_LETTING", "objectType": "LEASE", "objectId": %d}
                """.formatted(lease))).hasStatus(HttpStatus.CONFLICT);
        // A lease template does not fit a property.
        assertThat(post(clerk, "/api/v1/processes", """
                {"templateCode": "NEW_LETTING", "objectType": "PROPERTY", "objectId": %d}
                """.formatted(propertyId))).hasStatus(HttpStatus.CONFLICT);
        assertThat(post(reader, "/api/v1/processes", """
                {"templateCode": "TERMINATION", "objectType": "LEASE", "objectId": %d}
                """.formatted(lease))).hasStatus(HttpStatus.FORBIDDEN);

        // The functions complete their steps: the contract upload, the activation, the deposit receipt.
        assertThat(mvc.post().uri("/api/v1/leases/" + lease + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).multipart()
                .file(new MockMultipartFile("file", "Vertrag.pdf", "application/pdf",
                        "%PDF-1.4 contract".getBytes(StandardCharsets.US_ASCII)))
                .param("category", "CONTRACT").exchange()).hasStatus(HttpStatus.CREATED);
        int version = JsonPath.read(body(get(manager, "/api/v1/leases/" + lease)), "$.version");
        assertThat(post(manager, "/api/v1/leases/" + lease + "/activate", "{\"version\": %d}".formatted(version)))
                .hasStatusOk();
        int depositVersion = JsonPath.read(body(get(manager, "/api/v1/leases/" + lease)), "$.deposit.version");
        assertThat(put(manager, "/api/v1/leases/" + lease + "/deposit", """
                {"type": "CASH", "amount": 2100.00, "receivedDate": "%s", "version": %d}
                """.formatted(start, depositVersion))).hasStatusOk();

        String afterSignals = process(process);
        assertThat(status(afterSignals, 0)).isEqualTo("DONE");
        assertThat(JsonPath.<String>read(afterSignals, "$.steps[0].completion")).isEqualTo("AUTOMATIC");
        assertThat(JsonPath.<String>read(afterSignals, "$.steps[0].resultType")).isEqualTo("DOCUMENT");
        assertThat(status(afterSignals, 2)).isEqualTo("DONE");
        assertThat(status(afterSignals, 3)).isEqualTo("DONE");
        assertThat(status(afterSignals, 4)).isEqualTo("OPEN");

        // Only optional steps can be skipped, and only with a reason.
        assertThat(post(clerk, "/api/v1/processes/" + process + "/steps/" + stepId(afterSignals, 4) + "/skip",
                "{\"reason\": \"Nicht nötig\"}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(clerk, "/api/v1/processes/" + process + "/steps/" + stepId(afterSignals, 1) + "/skip",
                "{\"reason\": \"\"}")).hasStatus(HttpStatus.BAD_REQUEST);
        String skipped = body(post(clerk, "/api/v1/processes/" + process + "/steps/" + stepId(afterSignals, 1)
                + "/skip", "{\"reason\": \"Keine geförderte Wohnung\"}"));
        assertThat(status(skipped, 1)).isEqualTo("SKIPPED");
        assertThat(JsonPath.<String>read(skipped, "$.steps[1].skipReason")).isEqualTo("Keine geförderte Wohnung");

        // Completing the step's task completes the step.
        long handoverTask = ((Number) JsonPath.read(skipped, "$.steps[4].taskId")).longValue();
        int taskVersion = JsonPath.read(body(get(manager, "/api/v1/tasks/" + handoverTask)), "$.version");
        assertThat(post(manager, "/api/v1/tasks/" + handoverTask + "/completion",
                "{\"version\": %d}".formatted(taskVersion))).hasStatusOk();
        String afterTask = process(process);
        assertThat(status(afterTask, 4)).isEqualTo("DONE");
        assertThat(JsonPath.<String>read(afterTask, "$.steps[4].completion")).isEqualTo("MANUAL");

        // The remaining steps by hand: the process is done.
        for (int position : List.of(5, 6, 7, 8)) {
            assertThat(post(clerk, "/api/v1/processes/" + process + "/steps/" + stepId(afterTask, position)
                    + "/completion", "{}")).hasStatusOk();
        }
        String done = process(process);
        assertThat(JsonPath.<String>read(done, "$.status")).isEqualTo("DONE");
        assertThat(JsonPath.<List<String>>read(body(get(manager, "/api/v1/tasks?leaseId=" + lease)),
                "$.items[*].kind")).doesNotContain("PROCESS_STEP");
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, "/api/v1/processes?status=DONE&leaseId=" + lease)),
                "$.items[*].id")).containsExactly((int) process);
    }

    @Test
    void anOpenStepIsGivenToAnotherUserAndItsTaskMovesAlong() {
        long lease = draftLease();
        String started = start(clerk, "NEW_LETTING", "LEASE", lease);
        long process = ((Number) JsonPath.read(started, "$.id")).longValue();
        long step = stepId(started, 0);
        long task = ((Number) JsonPath.read(started, "$.steps[0].taskId")).longValue();
        assertThat(status(started, 0)).isEqualTo("OPEN");

        String toClerk = body(put(manager, "/api/v1/processes/" + process + "/steps/" + step + "/assignee",
                "{\"assigneeId\": %d}".formatted(clerk.userId())));
        assertThat(JsonPath.<Number>read(toClerk, "$.steps[0].assigneeId").longValue()).isEqualTo(clerk.userId());
        // The same task, now with the clerk.
        assertThat(JsonPath.<Number>read(toClerk, "$.steps[0].taskId").longValue()).isEqualTo(task);
        assertThat(JsonPath.<Number>read(body(get(manager, "/api/v1/tasks/" + task)), "$.assigneeId").longValue())
                .isEqualTo(clerk.userId());

        // Given to nobody, and back: still one task for the step.
        String toNobody = body(put(manager, "/api/v1/processes/" + process + "/steps/" + step + "/assignee", "{}"));
        assertThat(JsonPath.<Object>read(toNobody, "$.steps[0].assigneeId")).isNull();
        assertThat(JsonPath.<Object>read(body(get(manager, "/api/v1/tasks/" + task)), "$.assigneeId")).isNull();
        assertThat(put(manager, "/api/v1/processes/" + process + "/steps/" + step + "/assignee",
                "{\"assigneeId\": %d}".formatted(manager.userId()))).hasStatusOk();
        assertThat(JsonPath.<List<String>>read(body(get(manager, "/api/v1/tasks?leaseId=" + lease + "&size=50")),
                "$.items[*].kind")).hasSize(9);
        assertThat(put(reader, "/api/v1/processes/" + process + "/steps/" + step + "/assignee", "{}"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void theOpenStepsMoveWithTheLeaseEndAndTheDoneOnesKeepTheirDates() {
        long lease = draftLease();
        int version = JsonPath.read(body(get(manager, "/api/v1/leases/" + lease)), "$.version");
        assertThat(post(manager, "/api/v1/leases/" + lease + "/activate", "{\"version\": %d}".formatted(version)))
                .hasStatusOk();
        LocalDate end = start.plusYears(2).minusDays(1);
        moveEnd(lease, end);
        // The reference date is taken from the lease.
        String started = body(post(manager, "/api/v1/processes", """
                {"templateCode": "TERMINATION", "objectType": "LEASE", "objectId": %d}
                """.formatted(lease)));
        long process = ((Number) JsonPath.read(started, "$.id")).longValue();
        assertThat(JsonPath.<String>read(started, "$.steps[5].dueDate")).isEqualTo(end.toString());
        assertThat(JsonPath.<String>read(started, "$.steps[2].dueDate")).isEqualTo(end.minusDays(30).toString());
        assertThat(post(manager, "/api/v1/processes/" + process + "/steps/" + stepId(started, 2) + "/completion",
                "{}")).hasStatusOk();

        moveEnd(lease, end.plusDays(30));
        String moved = process(process);
        assertThat(JsonPath.<String>read(moved, "$.steps[5].dueDate")).isEqualTo(end.plusDays(30).toString());
        assertThat(JsonPath.<String>read(moved, "$.steps[2].dueDate")).isEqualTo(end.minusDays(30).toString());
        long task = ((Number) JsonPath.read(moved, "$.steps[5].taskId")).longValue();
        String taskBody = body(get(manager, "/api/v1/tasks/" + task));
        assertThat(JsonPath.<String>read(taskBody, "$.dueDate")).isEqualTo(end.plusDays(30).toString());
        assertThat(JsonPath.<Integer>read(taskBody, "$.processId")).isEqualTo((int) process);
    }

    private void moveEnd(long lease, LocalDate end) {
        int version = JsonPath.read(body(get(manager, "/api/v1/leases/" + lease)), "$.version");
        assertThat(put(manager, "/api/v1/leases/" + lease, """
                {"unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s", "endDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STANDARD", "version": %d}
                """.formatted(unit, start, end, version))).hasStatusOk();
    }

    @Test
    void thePreviewAsksForTheDateWhenTheObjectHasNone() {
        // The meter reading has the reference "date": nothing on the property gives it.
        String missing = body(get(manager, "/api/v1/processes/preview?templateCode=METER_READING&objectType=PROPERTY"
                + "&objectId=" + propertyId));
        assertThat(JsonPath.<Boolean>read(missing, "$.referenceRequired")).isTrue();
        assertThat(JsonPath.<String>read(missing, "$.referenceDate")).isNull();
        assertThat(JsonPath.<List<Object>>read(missing, "$.steps")).isEmpty();

        String given = body(get(manager, "/api/v1/processes/preview?templateCode=METER_READING&objectType=PROPERTY"
                + "&objectId=" + propertyId + "&referenceDate=2027-03-31"));
        assertThat(JsonPath.<Boolean>read(given, "$.referenceRequired")).isFalse();
        assertThat(JsonPath.<String>read(given, "$.referenceDate")).isEqualTo("2027-03-31");
        assertThat(JsonPath.<List<Object>>read(given, "$.steps")).isNotEmpty();
        // Starting without the date is still refused.
        assertThat(post(manager, "/api/v1/processes", """
                {"templateCode": "METER_READING", "objectType": "PROPERTY", "objectId": %d}
                """.formatted(propertyId))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theStartDialogOffersStepsThatLookAlreadyDone() {
        long lease = draftLease();
        int version = JsonPath.read(body(get(manager, "/api/v1/leases/" + lease)), "$.version");
        assertThat(post(manager, "/api/v1/leases/" + lease + "/activate", "{\"version\": %d}".formatted(version)))
                .hasStatusOk();
        String preview = body(get(manager, "/api/v1/processes/preview?templateCode=NEW_LETTING&objectType=LEASE"
                + "&objectId=" + lease));
        assertThat(JsonPath.<String>read(preview, "$.referenceDate")).isEqualTo(start.toString());
        assertThat(JsonPath.<List<Integer>>read(preview, "$.steps[?(@.alreadyDone == true)].position"))
                .containsExactly(2);
        // An activation before the start completes nothing by itself; the confirmed step is done by hand.
        String started = body(post(manager, "/api/v1/processes", """
                {"templateCode": "NEW_LETTING", "objectType": "LEASE", "objectId": %d, "doneSteps": [2]}
                """.formatted(lease)));
        assertThat(status(started, 2)).isEqualTo("DONE");
        assertThat(JsonPath.<String>read(started, "$.steps[2].completion")).isEqualTo("MANUAL");
        assertThat(status(started, 0)).isEqualTo("OPEN");
    }

    @Test
    void aWaitingStepOpensAfterThePreviousOneAndMovesWithTheLeaseEnd() {
        long lease = draftLease();
        LocalDate end = start.plusYears(2).minusDays(1);
        assertThat(post(manager, "/api/v1/processes", """
                {"templateCode": "TERMINATION", "objectType": "LEASE", "objectId": %d}
                """.formatted(lease))).hasStatus(HttpStatus.BAD_REQUEST);
        String started = body(post(manager, "/api/v1/processes", """
                {"templateCode": "TERMINATION", "objectType": "LEASE", "objectId": %d, "referenceDate": "%s"}
                """.formatted(lease, end)));
        long process = ((Number) JsonPath.read(started, "$.id")).longValue();
        // "Settle and return the deposit" waits for the previous step; 180 days after the end. The step "Take back
        // all keys of the register" (requirement 216) follows the move-out protocol, so the later steps moved by one.
        assertThat(status(started, 9)).isEqualTo("WAITING");
        assertThat(JsonPath.<String>read(started, "$.steps[9].dueDate")).isEqualTo(end.plusDays(180).toString());
        assertThat(JsonPath.<String>read(started, "$.steps[5].dueDate")).isEqualTo(end.toString());
        assertThat(JsonPath.<String>read(started, "$.steps[6].actionKind")).isEqualTo("RETURN_KEYS");
        assertThat(JsonPath.<Boolean>read(started, "$.steps[6].optional")).isTrue();
        assertThat(JsonPath.<String>read(started, "$.steps[6].dueDate")).isEqualTo(end.toString());

        assertThat(post(manager, "/api/v1/processes/" + process + "/steps/" + stepId(started, 8) + "/completion",
                "{}")).hasStatusOk();
        assertThat(status(process(process), 9)).isEqualTo("OPEN");

        // Cancelling needs a reason and closes the open tasks.
        assertThat(post(manager, "/api/v1/processes/" + process + "/cancellation", "{\"reason\": \"\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
        String cancelled = body(post(manager, "/api/v1/processes/" + process + "/cancellation",
                "{\"reason\": \"Kündigung zurückgenommen\"}"));
        assertThat(JsonPath.<String>read(cancelled, "$.status")).isEqualTo("CANCELLED");
        assertThat(JsonPath.<List<String>>read(body(get(manager, "/api/v1/tasks?leaseId=" + lease)),
                "$.items[*].kind")).doesNotContain("PROCESS_STEP");
        // Afterwards it can be started again.
        assertThat(post(manager, "/api/v1/processes", """
                {"templateCode": "TERMINATION", "objectType": "LEASE", "objectId": %d, "referenceDate": "%s"}
                """.formatted(lease, end))).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void theMoveOutHasTheStepReturnKeysInBothLanguages() {
        for (var language : List.of(List.of("en", "Take back all keys of the register"),
                List.of("de", "Alle Schlüssel aus dem Schlüsselbuch zurücknehmen"))) {
            String template = body(get(manager, "/api/v1/process-templates/TERMINATION?language=" + language.get(0)));
            assertThat(JsonPath.<String>read(template, "$.steps[6].title")).isEqualTo(language.get(1));
            assertThat(JsonPath.<String>read(template, "$.steps[6].action.kind")).isEqualTo("RETURN_KEYS");
            assertThat(JsonPath.<Boolean>read(template, "$.steps[6].optional")).isTrue();
            assertThat(JsonPath.<String>read(template, "$.steps[5].action.kind")).isEqualTo("HANDOVER");
        }
    }

    @Test
    void aPropertyProcessIsCompletedByATicketAndAnUpload() {
        String started = body(post(manager, "/api/v1/processes", """
                {"templateCode": "ANNUAL_INSPECTION", "objectType": "PROPERTY", "objectId": %d,
                 "referenceDate": "%s"}
                """.formatted(propertyId, start)));
        long process = ((Number) JsonPath.read(started, "$.id")).longValue();
        id(post(manager, "/api/v1/tickets", """
                {"propertyId": %d, "unitId": %d, "title": "Riss im Treppenhaus", "priority": "NORMAL",
                 "reportedAt": "%s"}
                """.formatted(propertyId, unit, BusinessDays.today())));
        assertThat(mvc.post().uri("/api/v1/properties/" + propertyId + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).multipart()
                .file(new MockMultipartFile("file", "Bericht.pdf", "application/pdf",
                        "%PDF-1.4 report".getBytes(StandardCharsets.US_ASCII)))
                .param("category", "PROTOCOL").exchange()).hasStatus(HttpStatus.CREATED);

        String after = process(process);
        assertThat(status(after, 4)).isEqualTo("DONE");
        assertThat(JsonPath.<String>read(after, "$.steps[4].resultType")).isEqualTo("TICKET");
        assertThat(status(after, 5)).isEqualTo("DONE");
        assertThat(status(after, 1)).isEqualTo("OPEN");
    }

    @Test
    void theOverviewFiltersByTheAssigneeOfAStepStillToDo() {
        // Waiting step of the clerk: counts (decision 637).
        String termination = body(post(manager, "/api/v1/processes", """
                {"templateCode": "TERMINATION", "objectType": "LEASE", "objectId": %d, "referenceDate": "%s"}
                """.formatted(draftLease(), start.plusYears(2))));
        long waiting = ((Number) JsonPath.read(termination, "$.id")).longValue();
        assertThat(status(termination, 9)).isEqualTo("WAITING");
        reassign(waiting, stepId(termination, 9), clerk);
        // Open step of the clerk: counts.
        String inspection = start(manager, "ANNUAL_INSPECTION", "PROPERTY", propertyId);
        long open = ((Number) JsonPath.read(inspection, "$.id")).longValue();
        assignInDatabase(stepId(inspection, 1), clerk);
        // Done and skipped steps of the clerk: do not count.
        long otherProperty = id(post(manager, "/api/v1/properties", """
                {"name": "Ahornweg", "address": {"street": "Ahornweg", "houseNumber": "5",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        String finished = start(manager, "ANNUAL_INSPECTION", "PROPERTY", otherProperty);
        long closed = ((Number) JsonPath.read(finished, "$.id")).longValue();
        assignInDatabase(stepId(finished, 2), clerk);
        assignInDatabase(stepId(finished, 3), clerk);
        assertThat(post(manager, "/api/v1/processes/" + closed + "/steps/" + stepId(finished, 2) + "/completion",
                "{}")).hasStatusOk();
        assertThat(post(manager, "/api/v1/processes/" + closed + "/steps/" + stepId(finished, 3) + "/skip",
                "{\"reason\": \"Keine Kamera\"}")).hasStatusOk();
        assertThat(status(process(closed), 2)).isEqualTo("DONE");
        assertThat(status(process(closed), 3)).isEqualTo("SKIPPED");

        List<Integer> clerks = JsonPath.read(body(get(manager, "/api/v1/processes?assigneeId=" + clerk.userId())),
                "$.items[*].id");
        assertThat(clerks).containsExactlyInAnyOrder((int) waiting, (int) open);
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, "/api/v1/processes?assigneeId=" + clerk.userId()
                + "&templateCode=TERMINATION")), "$.items[*].id")).containsExactly((int) waiting);
        assertThat(JsonPath.<List<Integer>>read(body(get(manager, "/api/v1/processes?assigneeId="
                + reader.userId())), "$.items[*].id")).isEmpty();
    }

    /** Gives an open step to the user without the API, which would open a second task for the step. */
    private void assignInDatabase(long step, TestUser user) {
        database.asOwner().update(PROCESS_STEP).set(PROCESS_STEP.ASSIGNEE_RULE, "USER")
                .set(PROCESS_STEP.ASSIGNEE_ID, user.userId()).where(PROCESS_STEP.ID.eq(step)).execute();
    }

    private void reassign(long process, long step, TestUser user) {
        assertThat(put(manager, "/api/v1/processes/" + process + "/steps/" + step + "/assignee",
                "{\"assigneeId\": " + user.userId() + "}")).hasStatusOk();
    }

    @Test
    void aShippedTemplateIsChangedAsOwnCopyAndReset() {
        String shipped = body(get(manager, "/api/v1/process-templates/SHUT_OFF_VALVES?language=en"));
        assertThat(JsonPath.<Boolean>read(shipped, "$.shipped")).isTrue();
        assertThat(JsonPath.<Boolean>read(shipped, "$.changed")).isFalse();
        String request = """
                {"objectType": "PROPERTY", "reference": "DATE", "name": "Valves (ours)", "language": "en",
                 "steps": [{"title": "Check all valves", "offsetDays": 0, "fromStart": false, "optional": false,
                            "waits": false, "assignee": "RESPONSIBLE"},
                           {"title": "Report", "offsetDays": 7, "fromStart": false, "optional": true,
                            "waits": true, "assignee": "STARTER", "action": {"kind": "UPLOAD_DOCUMENT",
                            "param": "PROTOCOL"}}]}
                """;
        assertThat(put(clerk, "/api/v1/process-templates/SHUT_OFF_VALVES", request))
                .hasStatus(HttpStatus.FORBIDDEN);
        String changed = body(put(manager, "/api/v1/process-templates/SHUT_OFF_VALVES", request));
        assertThat(JsonPath.<Boolean>read(changed, "$.changed")).isTrue();
        assertThat(JsonPath.<List<String>>read(changed, "$.steps[*].title")).containsExactly("Check all valves",
                "Report");
        assertThat(put(manager, "/api/v1/process-templates/NOT_THERE", request)).hasStatus(HttpStatus.NOT_FOUND);

        // Own templates: created, used, not deleted while running.
        String own = body(post(manager, "/api/v1/process-templates", request.replace("Valves (ours)",
                "Smoke detectors")));
        String code = JsonPath.read(own, "$.code");
        assertThat(code).startsWith("OWN_");
        String running = start(manager, code, "PROPERTY", propertyId);
        assertThat(JsonPath.<String>read(running, "$.steps[1].status")).isEqualTo("WAITING");
        assertThat(delete(manager, "/api/v1/process-templates/" + code)).hasStatus(HttpStatus.CONFLICT);
        assertThat(delete(manager, "/api/v1/process-templates/SHUT_OFF_VALVES")).hasStatus(HttpStatus.CONFLICT);

        String reset = body(post(manager, "/api/v1/process-templates/SHUT_OFF_VALVES/reset?language=en", "{}"));
        assertThat(JsonPath.<Boolean>read(reset, "$.changed")).isFalse();
        assertThat(JsonPath.<List<String>>read(reset, "$.steps[*].title"))
                .isEqualTo(JsonPath.read(shipped, "$.steps[*].title"));
    }

    @Test
    void aScheduleBelongsToAPropertyTemplate() {
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/process-schedules", """
                {"templateCode": "NEW_LETTING", "firstDate": "%s", "intervalMonths": 12}
                """.formatted(start))).hasStatus(HttpStatus.CONFLICT);
        LocalDate first = BusinessDays.today().plusMonths(6).withDayOfMonth(1);
        String schedule = body(post(manager, "/api/v1/properties/" + propertyId + "/process-schedules", """
                {"templateCode": "ANNUAL_INSPECTION", "firstDate": "%s", "intervalMonths": 12}
                """.formatted(first)));
        assertThat(JsonPath.<String>read(schedule, "$.nextDate")).isEqualTo(first.toString());
        long id = ((Number) JsonPath.read(schedule, "$.id")).longValue();
        assertThat(JsonPath.<List<Integer>>read(body(get(reader, "/api/v1/properties/" + propertyId
                + "/process-schedules")), "$[*].id")).containsExactly((int) id);
        assertThat(delete(manager, "/api/v1/properties/" + propertyId + "/process-schedules/" + id))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void aStepForADeactivatedFixedUserGoesToTheResponsibleUser() {
        TestUser fixed = database.createUser(manager.tenantId(), "CLERK");
        TestUser later = database.createUser(manager.tenantId(), "CLERK");
        setResponsible(manager.userId());
        String code = ownTemplate(fixed.userId(), later.userId(), clerk.userId());
        deactivate(fixed);

        String started = start(manager, code, "PROPERTY", propertyId);
        long process = ((Number) JsonPath.read(started, "$.id")).longValue();
        // The deactivated fixed user is replaced by the responsible user; active fixed users keep their steps.
        assertThat(assigneeOf(started, 0)).isEqualTo(manager.userId());
        assertThat(assigneeOf(started, 1)).isEqualTo(later.userId());
        assertThat(assigneeOf(started, 2)).isEqualTo(clerk.userId());
        assertThat(taskAssignee(stepId(started, 0))).isEqualTo(manager.userId());
        assertThat(taskAssignee(stepId(started, 2))).isEqualTo(clerk.userId());

        // A user deactivated while the step waited is replaced when the step opens.
        deactivate(later);
        assertThat(post(manager, "/api/v1/processes/" + process + "/steps/" + stepId(started, 0) + "/completion",
                "{}")).hasStatusOk();
        String after = process(process);
        assertThat(status(after, 1)).isEqualTo("OPEN");
        assertThat(assigneeOf(after, 1)).isEqualTo(manager.userId());
        assertThat(taskAssignee(stepId(after, 1))).isEqualTo(manager.userId());
    }

    @Test
    void withoutAnActiveResponsibleUserTheStepStaysUnassigned() {
        TestUser fixed = database.createUser(manager.tenantId(), "CLERK");
        TestUser responsible = database.createUser(manager.tenantId(), "MANAGER");
        String code = ownTemplate(fixed.userId(), fixed.userId(), clerk.userId());
        deactivate(fixed);

        // No responsible user: nobody.
        String started = start(manager, code, "PROPERTY", propertyId);
        assertThat(assigneeOf(started, 0)).isNull();
        assertThat(taskAssignee(stepId(started, 0))).isNull();
        long process = ((Number) JsonPath.read(started, "$.id")).longValue();
        assertThat(post(manager, "/api/v1/processes/" + process + "/cancellation", "{\"reason\": \"Test\"}"))
                .hasStatusOk();

        // A deactivated responsible user: nobody either, also for the rule RESPONSIBLE.
        setResponsible(responsible.userId());
        deactivate(responsible);
        String again = start(manager, code, "PROPERTY", propertyId);
        assertThat(assigneeOf(again, 0)).isNull();
        assertThat(assigneeOf(again, 3)).isNull();
        assertThat(taskAssignee(stepId(again, 3))).isNull();
    }

    /** Steps: fixed user (open), fixed user (waits), fixed user (open), responsible user (open). */
    private String ownTemplate(long first, long waiting, long third) {
        String own = body(post(manager, "/api/v1/process-templates", """
                {"objectType": "PROPERTY", "reference": "DATE", "name": "Fixed users", "language": "en",
                 "steps": [{"title": "First", "offsetDays": 0, "fromStart": false, "optional": false,
                            "waits": false, "assignee": "USER", "assigneeId": %d},
                           {"title": "Second", "offsetDays": 7, "fromStart": false, "optional": false,
                            "waits": true, "assignee": "USER", "assigneeId": %d},
                           {"title": "Third", "offsetDays": 7, "fromStart": false, "optional": false,
                            "waits": false, "assignee": "USER", "assigneeId": %d},
                           {"title": "Fourth", "offsetDays": 7, "fromStart": false, "optional": false,
                            "waits": false, "assignee": "RESPONSIBLE"}]}
                """.formatted(first, waiting, third)));
        return JsonPath.read(own, "$.code");
    }

    private void setResponsible(long userId) {
        database.asOwner().update(PROPERTY).set(PROPERTY.RESPONSIBLE_USER_ID, userId)
                .where(PROPERTY.ID.eq(propertyId)).execute();
    }

    private void deactivate(TestUser user) {
        database.asOwner().update(APP_USER).set(APP_USER.STATUS, "DEACTIVATED")
                .where(APP_USER.ID.eq(user.userId())).execute();
    }

    private static Long assigneeOf(String process, int position) {
        Number id = JsonPath.read(process, "$.steps[" + position + "].assigneeId");
        return id == null ? null : id.longValue();
    }

    private Long taskAssignee(long stepId) {
        return database.asOwner().select(TASK.ASSIGNEE_ID).from(TASK)
                .where(TASK.SOURCE_KEY.eq("process-step:" + stepId)).fetchSingle(TASK.ASSIGNEE_ID);
    }

    // HTTP helpers

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private MvcTestResult delete(TestUser user, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
