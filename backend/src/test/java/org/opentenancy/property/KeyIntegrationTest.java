package org.opentenancy.property;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The key register via the REST API (requirement 176, decisions 478–481). */
@IntegrationTest
class KeyIntegrationTest {

    /** A 1×1 PNG as signature. */
    private static final String SIGNATURE = Base64.getEncoder().encodeToString(Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg=="));

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private TestUser manager;
    private TestUser reader;
    private long propertyId;
    private long unit;
    private long lease;

    @BeforeEach
    void createLease() {
        long tenant = database.createOrganization("Keys " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        reader = database.createUser(tenant, "READONLY");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        unit = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 03", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"salutation\": \"MS\", \"firstName\": \"Mia\", \"lastName\": \"Schulz\"}"));
        lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2025-01-01",
                 "endDate": "2026-06-30", "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00}], "activate": true}
                """.formatted(propertyId, unit, contact)));
    }

    private long system() {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/locking-systems", """
                {"name": "Schließanlage Haus A", "manufacturer": "ABUS", "systemNumber": "4711",
                 "securityCardLocation": "Tresor im Büro"}
                """));
    }

    private long type(long system, String name, String kind, String locks, int count) {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/key-types", """
                {"lockingSystemId": %d, "name": "%s", "kind": "%s", "locks": %s, "count": %d}
                """.formatted(system, name, kind, locks, count)));
    }

    private List<Integer> keyIds(long type) {
        return JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId + "/keys")),
                "$.types[?(@.id == " + type + ")].keys[*].id");
    }

    @Test
    void issueWithReceiptReturnAndHistory() {
        long system = system();
        long flat = type(system, "Wohnung 3", "APARTMENT", """
                [{"name": "Haustür"}, {"name": "Wohnung 3", "unitId": %d}, {"name": "Keller 3"}]
                """.formatted(unit), 3);
        List<Integer> keys = keyIds(flat);
        assertThat(keys).hasSize(3);

        String receipt = body(post(manager, "/api/v1/keys/issue", """
                {"keyIds": [%d, %d], "leaseId": %d, "date": "2026-01-01", "receipt": true, "signature": "%s"}
                """.formatted(keys.get(0), keys.get(1), lease, SIGNATURE)));
        assertThat(JsonPath.<Object>read(receipt, "$.documentId")).isNotNull();
        assertThat(get(reader, "/api/v1/leases/" + lease + "/keys")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[*].number").asArray().containsExactly("1", "2");
            json.assertThat().extractingPath("$[0].keyTypeName").isEqualTo("Wohnung 3");
        });
        // Only keys in stock can be issued.
        assertThat(post(manager, "/api/v1/keys/issue", """
                {"keyIds": [%d], "holderName": "Hausmeister Krause"}
                """.formatted(keys.get(0)))).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("KEY_NOT_AVAILABLE");

        assertThat(post(manager, "/api/v1/keys/return", """
                {"keyIds": [%d], "date": "2026-02-01"}
                """.formatted(keys.get(1)))).hasStatusOk();
        assertThat(get(reader, "/api/v1/leases/" + lease + "/keys")).bodyJson()
                .extractingPath("$[*].number").asArray().containsExactly("1");
        assertThat(get(reader, "/api/v1/properties/" + propertyId + "/key-events")).bodyJson()
                .extractingPath("$[*].kind").asArray().containsExactly("RETURN", "ISSUE", "ISSUE");

        // A key type with issued keys cannot be deleted.
        assertThat(mvc.delete().uri("/api/v1/key-types/" + flat + "?version=0")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange()).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void aLostMasterKeyListsAllLocksOfTheSystem() {
        long system = system();
        type(system, "Wohnung 3", "APARTMENT", "[{\"name\": \"Wohnung 3\"}, {\"name\": \"Haustür\"}]", 1);
        type(system, "Keller", "CELLAR", "[{\"name\": \"Kellertür\"}]", 1);
        long master = type(system, "Generalschlüssel", "MASTER", "[]", 1);
        long key = keyIds(master).getFirst();

        assertThat(post(manager, "/api/v1/keys/" + key + "/loss", "{\"note\": \"Verloren beim Umzug\"}"))
                .hasStatusOk().bodyJson().extractingPath("$.affectedLocks").asArray()
                .containsExactlyInAnyOrder("Wohnung 3", "Haustür", "Kellertür");
        assertThat(post(manager, "/api/v1/keys/" + key + "/loss", "{}")).hasStatus(HttpStatus.CONFLICT);
        assertThat(post(manager, "/api/v1/keys/" + key + "/found", "{}")).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void handoverProtocolsIssueAndReturnTheChosenKeys() {
        long flat = type(system(), "Wohnung 3", "APARTMENT", "[]", 2);
        List<Integer> keys = keyIds(flat);
        long moveIn = id(post(manager, "/api/v1/leases/" + lease + "/handover-protocols",
                "{\"kind\": \"MOVE_IN\"}"));
        assertThat(get(manager, "/api/v1/handover-protocols/" + moveIn + "/register-keys")).bodyJson()
                .extractingPath("$.available[*].id").asArray().hasSize(2);
        assertThat(put(manager, "/api/v1/handover-protocols/" + moveIn + "/register-keys",
                "{\"keyIds\": [%d, %d]}".formatted(keys.get(0), keys.get(1)))).hasStatusOk();
        assertThat(post(manager, "/api/v1/handover-protocols/" + moveIn + "/completion",
                "{\"version\": 0, \"withoutSignatures\": true}")).hasStatusOk();
        assertThat(get(manager, "/api/v1/leases/" + lease + "/keys")).bodyJson().extractingPath("$")
                .asArray().hasSize(2);

        long moveOut = id(post(manager, "/api/v1/leases/" + lease + "/handover-protocols",
                "{\"kind\": \"MOVE_OUT\"}"));
        assertThat(put(manager, "/api/v1/handover-protocols/" + moveOut + "/register-keys",
                "{\"keyIds\": [%d]}".formatted(keys.get(0)))).hasStatusOk().bodyJson()
                .extractingPath("$.notReturned[*].id").asArray().containsExactly(keys.get(1));
        assertThat(post(manager, "/api/v1/handover-protocols/" + moveOut + "/completion",
                "{\"version\": 0, \"withoutSignatures\": true}")).hasStatusOk();
        assertThat(get(manager, "/api/v1/leases/" + lease + "/keys")).bodyJson()
                .extractingPath("$[*].id").asArray().containsExactly(keys.get(1));
    }

    /** Starts "Termination and move-out" on the lease; returns the process ID. */
    private long terminationProcess() {
        return id(post(manager, "/api/v1/processes", """
                {"templateCode": "TERMINATION", "objectType": "LEASE", "objectId": %d}
                """.formatted(lease)));
    }

    /** The step "Take back all keys of the register" (requirement 216). */
    private String returnKeysStep(long process) {
        String body = body(get(manager, "/api/v1/processes/" + process));
        assertThat(JsonPath.<String>read(body, "$.steps[6].actionKind")).isEqualTo("RETURN_KEYS");
        return JsonPath.read(body, "$.steps[6].status");
    }

    @Test
    void returningTheLastKeyOfTheLeaseCompletesTheMoveOutStep() {
        List<Integer> keys = keyIds(type(system(), "Wohnung 3", "APARTMENT", "[]", 2));
        assertThat(post(manager, "/api/v1/keys/issue", """
                {"keyIds": [%d, %d], "leaseId": %d, "date": "2026-01-01"}
                """.formatted(keys.get(0), keys.get(1), lease))).hasStatusOk();
        long process = terminationProcess();
        assertThat(returnKeysStep(process)).isEqualTo("OPEN");

        // One of two keys back: the step stays open.
        assertThat(post(manager, "/api/v1/keys/return", "{\"keyIds\": [%d]}".formatted(keys.get(0))))
                .hasStatusOk();
        assertThat(returnKeysStep(process)).isEqualTo("OPEN");

        assertThat(post(manager, "/api/v1/keys/return", "{\"keyIds\": [%d]}".formatted(keys.get(1))))
                .hasStatusOk();
        assertThat(returnKeysStep(process)).isEqualTo("DONE");
        assertThat(JsonPath.<String>read(body(get(manager, "/api/v1/processes/" + process)),
                "$.steps[6].completion")).isEqualTo("AUTOMATIC");
    }

    @Test
    void aMoveOutProtocolReturningAllKeysCompletesTheMoveOutStep() {
        List<Integer> keys = keyIds(type(system(), "Wohnung 3", "APARTMENT", "[]", 2));
        assertThat(post(manager, "/api/v1/keys/issue", """
                {"keyIds": [%d, %d], "leaseId": %d, "date": "2026-01-01"}
                """.formatted(keys.get(0), keys.get(1), lease))).hasStatusOk();
        long process = terminationProcess();

        long moveOut = id(post(manager, "/api/v1/leases/" + lease + "/handover-protocols",
                "{\"kind\": \"MOVE_OUT\"}"));
        assertThat(put(manager, "/api/v1/handover-protocols/" + moveOut + "/register-keys",
                "{\"keyIds\": [%d, %d]}".formatted(keys.get(0), keys.get(1)))).hasStatusOk();
        assertThat(post(manager, "/api/v1/handover-protocols/" + moveOut + "/completion",
                "{\"version\": 0, \"withoutSignatures\": true}")).hasStatusOk();
        assertThat(returnKeysStep(process)).isEqualTo("DONE");
    }

    @Test
    void readersSeeTheRegisterButChangeNothing() {
        assertThat(get(reader, "/api/v1/properties/" + propertyId + "/keys")).hasStatusOk();
        assertThat(post(reader, "/api/v1/properties/" + propertyId + "/locking-systems", "{\"name\": \"x\"}"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
