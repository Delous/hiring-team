package ru.team.hiring.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ru.team.hiring.contracts.command.*;
import ru.team.hiring.contracts.error.ConflictException;
import ru.team.hiring.contracts.model.*;
import ru.team.hiring.contracts.port.RelocationChecklistRepository;
import ru.team.hiring.db.Database;
import ru.team.hiring.http.HiringHttpServer;
import ru.team.hiring.service.HiringServiceImpl;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.sql.*;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Real HTTP -> service -> PostgreSQL, isolated in a fresh schema per test. */
class HiringWorkflowTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private Connection admin;
    private String schema, url, user, password;
    private Database db;
    private HiringServiceImpl service;
    private HttpServer server;

    @BeforeEach void start() throws Exception {
        String baseUrl = System.getenv("TEST_DATABASE_URL");
        assumeTrue(baseUrl != null && !baseUrl.isBlank(), "Set TEST_DATABASE_URL to run real PostgreSQL workflow tests");
        user = System.getenv().getOrDefault("TEST_DATABASE_USER", "postgres");
        password = System.getenv().getOrDefault("TEST_DATABASE_PASSWORD", "postgres");
        admin = DriverManager.getConnection(baseUrl, user, password);
        schema = "workflow_" + UUID.randomUUID().toString().replace("-", "");
        try (Statement statement = admin.createStatement()) { statement.execute("CREATE SCHEMA " + schema); }
        url = baseUrl + (baseUrl.contains("?") ? "&" : "?") + "currentSchema=" + schema;
        open();
        db.seedDemoData();
    }

    private HiringServiceImpl service(RelocationChecklistRepository checklist) {
        return new HiringServiceImpl(db.history(), db.applications(), db.candidates(), db.companies(), checklist, db, db.vacancies());
    }

    private void open() throws Exception {
        db = new Database(url, user, password);
        service = service(db.checklist());
        server = HiringHttpServer.create(new InetSocketAddress("127.0.0.1", 0), service);
        server.start();
    }

    @AfterEach void stop() throws Exception {
        try {
            if (server != null) server.stop(0);
            if (db != null) db.close();
        } finally {
            if (admin != null) {
                try (Connection connection = admin; Statement statement = connection.createStatement()) {
                    statement.execute("DROP SCHEMA " + schema + " CASCADE");
                }
            }
        }
    }

    private HttpResponse<String> send(String actor, String method, String path, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/api" + path))
                .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
                .header("X-Role", actor.equals("recruiter") ? "recruiter" : "company")
                .method(method, HttpRequest.BodyPublishers.ofString(body));
        if (!actor.equals("recruiter")) request.header("X-Company-Id", actor);
        return CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode request(int status, String actor, String method, String path, String body) throws Exception {
        var response = send(actor, method, path, body);
        assertEquals(status, response.statusCode(), () -> method + " " + path + ": " + response.body());
        JsonNode json = JSON.readTree(response.body());
        if (status >= 400) assertFalse(json.path("error").asText().isBlank());
        return json;
    }

    private JsonNode get(String actor, String path) throws Exception { return request(200, actor, "GET", path, ""); }
    private JsonNode post(String actor, String path) throws Exception { return request(200, actor, "POST", path, ""); }
    private String propose(String vacancy, String candidate) throws Exception {
        JsonNode application = request(201, "recruiter", "POST", "/applications",
                "{\"vacancyId\":\"" + vacancy + "\",\"candidateId\":\"" + candidate + "\"}");
        assertEquals("proposed", application.path("status").asText());
        return application.path("id").asText();
    }

    private String accepted() throws Exception {
        String id = propose("V1", "K1");
        assertEquals("accepted", request(200, "C1", "POST", "/applications/" + id + "/decision", "{\"decision\":\"accept\"}").path("status").asText());
        return id;
    }

    @Test void createsCardsAndMatchesAllThreeIndependentCriteria() throws Exception {
        JsonNode v1 = get("recruiter", "/vacancies/V1/matches");
        JsonNode v2 = get("recruiter", "/vacancies/V2/matches");
        assertMatches(v1, List.of("K1", "K2", "K3"), List.of(3, 2, 0));
        assertMatches(v2, List.of("K1", "K3", "K2"), List.of(1, 1, 0));
        JsonNode vacancy = request(201, "C1", "POST", "/vacancies",
                "{\"title\":\"Boundary\",\"specialization\":\" java \",\"minExperienceYears\":4,\"salaryBudgetMax\":180000}");
        String vacancyId = vacancy.path("id").asText();
        UUID.fromString(vacancyId);
        assertEquals("open", vacancy.path("status").asText());
        assertEquals(vacancy, get("C1", "/vacancies/" + vacancyId));
        assertEquals(3, get("recruiter", "/vacancies/" + vacancyId + "/matches").get(0).path("score").asInt());
        JsonNode candidate = request(201, "recruiter", "POST", "/candidates",
                "{\"name\":\"Test\",\"specialization\":\"QA\",\"experienceYears\":0,\"salaryExpectation\":0.01}");
        UUID.fromString(candidate.path("id").asText());
        assertEquals(candidate, get("recruiter", "/candidates/" + candidate.path("id").asText()));
    }

    private static void assertMatches(JsonNode matches, List<String> ids, List<Integer> scores) {
        assertEquals(3, matches.size());
        for (int i = 0; i < 3; i++) {
            assertEquals(ids.get(i), matches.get(i).path("candidate").path("id").asText());
            assertEquals(scores.get(i).intValue(), matches.get(i).path("score").asInt());
            JsonNode criteria = matches.get(i).path("criteria");
            assertEquals(3, criteria.size());
            int passed = 0;
            for (JsonNode criterion : criteria) {
                assertFalse(criterion.path("explanation").asText().isBlank());
                if (criterion.path("passed").asBoolean()) passed++;
            }
            assertEquals(scores.get(i).intValue(), passed);
        }
    }

    @Test void completeWorkflowAndRestartPreserveAllData() throws Exception {
        String id = accepted();
        String base = "/applications/" + id;
        post("C1", base + "/confirm-offer");
        JsonNode checklist = get("recruiter", base + "/checklist");
        assertEquals(4, checklist.size());
        Set<String> names = new HashSet<>();
        for (JsonNode item : checklist) {
            names.add(item.path("itemName").asText());
            assertFalse(item.path("completed").asBoolean());
        }
        assertEquals(Set.of("разрешение на работу", "виза", "жильё", "первичное обустройство"), names);
        JsonNode history = get("C1", base + "/history");
        request(409, "C1", "POST", base + "/confirm-offer", "");
        assertEquals(history, get("C1", base + "/history"));
        assertEquals(checklist, get("recruiter", base + "/checklist"));
        // The educational model allows starting before completing relocation.
        assertEquals("started", post("recruiter", base + "/start").path("status").asText());
        assertEquals("open", get("recruiter", "/vacancies/V1").path("status").asText());
        assertEquals("closed", post("recruiter", "/vacancies/V1/close").path("status").asText());
        String itemPath = base + "/checklist/" + checklist.get(0).path("id").asText();
        JsonNode updated = request(200, "recruiter", "PUT", itemPath, "{\"completed\":true}");
        assertTrue(updated.path("completed").asBoolean());
        assertEquals(updated, request(200, "recruiter", "PUT", itemPath, "{\"completed\":true}"));
        checklist = get("recruiter", base + "/checklist");
        assertEquals(4, checklist.size());
        history = get("recruiter", base + "/history");
        assertEquals(4, history.size());
        assertEquals("started", history.get(3).path("toStatus").asText());
        assertEquals("offer_confirmed", history.get(3).path("fromStatus").asText());
        assertEquals("recruiter", history.get(3).path("actorRole").asText());
        Instant.parse(history.get(3).path("changedAt").asText());
        JsonNode applications = get("C1", "/vacancies/V1/applications");
        JsonNode candidate = get("C1", "/candidates/K1");
        JsonNode analytics = get("recruiter", "/analytics");
        assertEquals(1, analytics.path("vacancies").path("open").asInt());
        assertEquals(1, analytics.path("vacancies").path("closed").asInt());
        assertEquals(1, analytics.path("applications").path("started").asInt());
        assertEquals(0, get("C2", "/analytics").path("applications").path("started").asInt());
        server.stop(0);
        db.close();
        open();
        assertEquals(history, get("recruiter", base + "/history"));
        assertEquals(checklist, get("recruiter", base + "/checklist"));
        assertEquals(applications, get("C1", "/vacancies/V1/applications"));
        assertEquals(candidate, get("C1", "/candidates/K1"));
        assertEquals(analytics, get("recruiter", "/analytics"));
        assertEquals("closed", get("C1", "/vacancies/V1").path("status").asText());
    }

    @Test void rejectsInvalidTransitionsDuplicatesAndEmptyReasonsWithoutChanges() throws Exception {
        String id = propose("V1", "K1");
        String base = "/applications/" + id;
        JsonNode history = get("C1", base + "/history");
        request(409, "C1", "POST", base + "/confirm-offer", "");
        request(409, "recruiter", "POST", base + "/start", "");
        request(409, "recruiter", "POST", "/vacancies/V1/close", "");
        request(409, "recruiter", "POST", "/applications", "{\"vacancyId\":\"V1\",\"candidateId\":\"K1\"}");
        request(400, "C1", "POST", base + "/decision", "{\"decision\":\"reject\",\"reason\":\"  \"}");
        request(400, "C1", "POST", base + "/decision", "{\"decision\":\"reject\"}");
        assertEquals(history, get("C1", base + "/history"));
        assertTrue(get("recruiter", base + "/checklist").isEmpty());
        assertEquals(1, db.applications().findAll().size());
        assertEquals(ApplicationStatus.PROPOSED, db.applications().findById(id).orElseThrow().status());
        request(200, "C1", "POST", base + "/decision", "{\"decision\":\"reject\",\"reason\":\"Other experience required\"}");
        history = get("C1", base + "/history");
        assertEquals("Other experience required", history.get(1).path("reason").asText());
        assertEquals("rejected", history.get(1).path("toStatus").asText());
        request(409, "C1", "POST", base + "/decision", "{\"decision\":\"accept\"}");
        request(409, "C1", "POST", base + "/confirm-offer", "");
        assertEquals(history, get("C1", base + "/history"));
        // The same candidate may still be proposed to another vacancy.
        propose("V2", "K1");
    }

    @Test void closingBlocksNewProposalsAndEveryExistingTransition() throws Exception {
        String started = accepted();
        String pending = propose("V1", "K2");
        String offered = propose("V1", "K3");
        request(200, "C1", "POST", "/applications/" + offered + "/decision", "{\"decision\":\"accept\"}");
        post("C1", "/applications/" + offered + "/confirm-offer");
        post("C1", "/applications/" + started + "/confirm-offer");
        post("recruiter", "/applications/" + started + "/start");
        post("recruiter", "/vacancies/V1/close");
        JsonNode before = get("C1", "/vacancies/V1/applications");
        request(409, "C1", "POST", "/applications/" + pending + "/decision", "{\"decision\":\"accept\"}");
        request(409, "C1", "POST", "/applications/" + pending + "/confirm-offer", "");
        request(409, "recruiter", "POST", "/applications/" + offered + "/start", "");
        request(409, "recruiter", "POST", "/vacancies/V1/close", "");
        request(409, "recruiter", "POST", "/applications", "{\"vacancyId\":\"V1\",\"candidateId\":\"K2\"}");
        assertEquals(before, get("C1", "/vacancies/V1/applications"));
        assertEquals(1, db.history().findByApplicationId(pending).size());
        assertEquals(3, db.history().findByApplicationId(offered).size());
    }

    @Test void enforcesCompanyAndRoleAccessOnReadsAndWrites() throws Exception {
        request(403, "C1", "GET", "/candidates/K1", "");
        String id = propose("V1", "K1");
        String base = "/applications/" + id;
        assertEquals(1, get("C1", "/vacancies").size());
        assertEquals(2, get("recruiter", "/vacancies").size());
        assertEquals(1, get("C1", "/vacancies/V1/applications").size());
        assertEquals(1, get("recruiter", "/vacancies/V1/applications").size());
        get("C1", "/candidates/K1");
        for (String path : List.of("/vacancies/V1", "/vacancies/V1/applications", "/candidates/K1", base + "/history", "/vacancies/V1/applications/export"))
            request(403, "C2", "GET", path, "");
        request(403, "C2", "POST", base + "/decision", "{\"decision\":\"accept\"}");
        request(403, "C2", "POST", base + "/confirm-offer", "");
        request(403, "recruiter", "POST", base + "/decision", "{\"decision\":\"accept\"}");
        request(403, "recruiter", "POST", base + "/confirm-offer", "");
        request(403, "C1", "GET", "/vacancies/V1/matches", "");
        request(403, "C1", "GET", base + "/checklist", "");
        request(403, "C1", "PUT", base + "/checklist/unknown", "{\"completed\":true}");
        request(403, "C1", "POST", base + "/start", "");
        request(403, "C1", "POST", "/vacancies/V1/close", "");
        request(403, "C1", "POST", "/applications", "{\"vacancyId\":\"V1\",\"candidateId\":\"K2\"}");
        request(403, "C1", "POST", "/candidates", "{\"name\":\"Test\",\"specialization\":\"Java\",\"experienceYears\":0,\"salaryExpectation\":1}");
        request(403, "recruiter", "POST", "/vacancies", "{\"title\":\"Test\",\"specialization\":\"Java\",\"minExperienceYears\":0,\"salaryBudgetMax\":1}");
        for (String path : List.of("/vacancies", "/vacancies/V1", "/candidates/K1", base + "/history", "/analytics", "/analytics/vacancies"))
            request(404, "unknown-company", "GET", path, "");
        assertEquals(1, db.history().findByApplicationId(id).size());
        assertEquals(ApplicationStatus.PROPOSED, db.applications().findById(id).orElseThrow().status());
        assertEquals(2, db.vacancies().findAll().size());
        assertEquals(3, db.candidates().findAll().size());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"name\":\" \",\"specialization\":\"Java\",\"experienceYears\":0,\"salaryExpectation\":1}",
            "{\"name\":\"Test\",\"specialization\":\" \",\"experienceYears\":0,\"salaryExpectation\":1}",
            "{\"name\":\"Test\",\"specialization\":\"Java\",\"experienceYears\":-1,\"salaryExpectation\":1}",
            "{\"name\":\"Test\",\"specialization\":\"Java\",\"experienceYears\":1.5,\"salaryExpectation\":1}",
            "{\"name\":\"Test\",\"specialization\":\"Java\",\"experienceYears\":0,\"salaryExpectation\":0}",
            "{\"name\":\"Test\",\"specialization\":\"Java\",\"experienceYears\":0,\"salaryExpectation\":-1}"
    })
    void invalidCardsDoNotWriteData(String body) throws Exception {
        request(400, "recruiter", "POST", "/candidates", body);
        request(400, "C1", "POST", "/vacancies", body.replace("name", "title").replace("experienceYears", "minExperienceYears").replace("salaryExpectation", "salaryBudgetMax"));
        assertEquals(3, db.candidates().findAll().size());
        assertEquals(2, db.vacancies().findAll().size());
    }

    @Test void unknownObjectsAndWrongChecklistParentDoNotChangeData() throws Exception {
        request(404, "recruiter", "GET", "/vacancies/missing", "");
        request(404, "recruiter", "GET", "/candidates/missing", "");
        request(404, "C1", "POST", "/applications/missing/confirm-offer", "");
        request(404, "recruiter", "POST", "/applications", "{\"vacancyId\":\"V1\",\"candidateId\":\"missing\"}");
        request(404, "recruiter", "POST", "/applications", "{\"vacancyId\":\"missing\",\"candidateId\":\"K1\"}");
        String first = accepted();
        post("C1", "/applications/" + first + "/confirm-offer");
        String second = propose("V1", "K2");
        String itemId = get("recruiter", "/applications/" + first + "/checklist").get(0).path("id").asText();
        request(403, "recruiter", "PUT", "/applications/" + second + "/checklist/" + itemId, "{\"completed\":true}");
        assertFalse(db.checklist().findById(itemId).orElseThrow().completed());
    }

    @Test void csvAndAnalyticsUseCurrentStatusesAndCompanyScope() throws Exception {
        String id = accepted();
        propose("V2", "K2");
        var csv = send("C1", "GET", "/vacancies/V1/applications/export", "");
        assertEquals(200, csv.statusCode());
        assertEquals("text/csv; charset=utf-8", csv.headers().firstValue("Content-Type").orElseThrow());
        assertEquals("applicationId,vacancyId,candidateId,status\r\n\"" + id + "\",\"V1\",\"K1\",accepted\r\n", csv.body());
        assertTrue(csv.headers().firstValue("Content-Disposition").orElseThrow().contains("attachment"));
        JsonNode company = get("C1", "/analytics");
        assertEquals(1, company.path("vacancies").path("open").asInt());
        assertEquals(1, company.path("applications").path("accepted").asInt());
        assertEquals(0, company.path("applications").path("proposed").asInt());
        assertEquals(1, get("recruiter", "/analytics").path("applications").path("proposed").asInt());
        JsonNode counts = get("C1", "/analytics/vacancies");
        assertEquals(1, counts.size());
        assertEquals("V1", counts.get(0).path("vacancyId").asText());
        assertEquals(1, counts.get(0).path("applicationCount").asInt());
        assertEquals(2, get("recruiter", "/analytics/vacancies").size());
    }

    @Test void checklistFailureRollsBackStatusHistoryAndAlreadyWrittenItems() throws Exception {
        String id = accepted();
        RelocationChecklistRepository delegate = db.checklist();
        RelocationChecklistRepository failing = new RelocationChecklistRepository() {
            private int saves;
            public List<RelocationChecklistItem> findByApplicationId(String id) { return delegate.findByApplicationId(id); }
            public Optional<RelocationChecklistItem> findById(String id) { return delegate.findById(id); }
            public boolean existsByApplicationId(String id) { return delegate.existsByApplicationId(id); }
            public RelocationChecklistItem save(RelocationChecklistItem item) {
                if (++saves == 3) throw new IllegalStateException("Simulated checklist write failure");
                return delegate.save(item);
            }
        };
        HiringServiceImpl failingService = service(failing);
        assertThrows(IllegalStateException.class, () -> failingService.confirmOffer(new Actor(Role.COMPANY, "C1"), id));
        assertEquals(ApplicationStatus.ACCEPTED, db.applications().findById(id).orElseThrow().status());
        assertEquals(2, db.history().findByApplicationId(id).size());
        assertTrue(db.checklist().findByApplicationId(id).isEmpty());
        post("C1", "/applications/" + id + "/confirm-offer");
        assertEquals(4, db.checklist().findByApplicationId(id).size());
    }

    @Test void concurrentDuplicateProposalsAndConfirmationsHaveOneWinner() throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var command = new ProposeCandidateCommand("V1", "K1");
            Actor recruiter = new Actor(Role.RECRUITER, null);
            List<Future<Boolean>> proposals = workers.invokeAll(List.of(
                    () -> tryProposal(recruiter, command), () -> tryProposal(recruiter, command)));
            assertNotEquals(proposals.get(0).get(), proposals.get(1).get());
            assertEquals(1, db.applications().findAll().size());
            String id = db.applications().findAll().get(0).id();
            Actor company = new Actor(Role.COMPANY, "C1");
            service.decideApplication(company, id, new DecideApplicationCommand(Decision.ACCEPT, null));
            Callable<Boolean> confirm = () -> {
                try { service.confirmOffer(company, id); return true; }
                catch (ConflictException expected) { return false; }
            };
            List<Future<Boolean>> confirmations = workers.invokeAll(List.of(confirm, confirm));
            assertNotEquals(confirmations.get(0).get(), confirmations.get(1).get());
            assertEquals(3, db.history().findByApplicationId(id).size());
            assertEquals(4, db.checklist().findByApplicationId(id).size());
        } finally { workers.shutdownNow(); }
    }

    private boolean tryProposal(Actor actor, ProposeCandidateCommand command) {
        try { service.proposeCandidate(actor, command); return true; }
        catch (ConflictException expected) { return false; }
    }
}
