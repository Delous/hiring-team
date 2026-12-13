package ru.team.hiring.http;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import ru.team.hiring.contracts.command.*;
import ru.team.hiring.contracts.error.*;
import ru.team.hiring.contracts.model.*;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HiringApiTest {
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private HttpServer server;
    private String called;
    private Object[] arguments;
    private Object result;
    private RuntimeException failure;

    @BeforeEach
    void start() throws Exception {
        HiringService service = (HiringService) Proxy.newProxyInstance(HiringService.class.getClassLoader(),
                new Class<?>[]{HiringService.class}, (proxy, method, args) -> {
                    called = method.getName();
                    arguments = args;
                    if (failure != null) throw failure;
                    return result;
                });
        server = HiringHttpServer.create(new InetSocketAddress("127.0.0.1", 0), service);
        server.start();
    }

    @AfterEach
    void stop() { server.stop(0); }

    private HttpResponse<String> send(String method, String path, String body, String... headers) throws Exception {
        URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/api" + path);
        var request = HttpRequest.newBuilder(uri).method(method, HttpRequest.BodyPublishers.ofString(body))
                .header("Content-Type", "application/json");
        if (headers.length > 0) request.headers(headers);
        return CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @ParameterizedTest
    @CsvSource({
        "GET,/vacancies,listVacancies", "GET,/vacancies/V1,getVacancy",
        "GET,/vacancies/V1/matches,getMatches", "GET,/vacancies/V1/applications,listApplicationsForVacancy",
        "GET,/candidates/K1,getCandidate", "POST,/vacancies/V1/close,closeVacancy",
        "POST,/applications/A1/confirm-offer,confirmOffer", "POST,/applications/A1/start,markStarted",
        "GET,/applications/A1/checklist,getChecklist", "GET,/applications/A1/history,getApplicationHistory",
        "GET,/analytics,getAnalytics", "GET,/analytics/vacancies,getApplicationCountsByVacancy"
    })
    void routes(String verb, String path, String operation) throws Exception {
        assertEquals(200, send(verb, path, "", "X-Role", "recruiter").statusCode());
        assertEquals(operation, called);
        assertEquals(new Actor(Role.RECRUITER, null), arguments[0]);
        for (String segment : path.split("/")) {
            if (segment.matches("[VKA]1")) assertEquals(segment, arguments[1]);
        }
    }

    @Test
    void sendsTypedCommandsAndReturnsCreatedObjects() throws Exception {
        Actor company = new Actor(Role.COMPANY, "C1");
        result = new Vacancy("V1", "C1", "Dev", "Java", 0, new BigDecimal("12.34"), VacancyStatus.OPEN);
        var vacancy = send("POST", "/vacancies",
                "{\"title\":\"Dev\",\"specialization\":\"Java\",\"minExperienceYears\":0,\"salaryBudgetMax\":12.34}",
                "X-Role","company","X-Company-Id","C1");
        assertEquals(201, vacancy.statusCode());
        assertTrue(vacancy.body().contains("\"status\":\"open\""));
        assertArrayEquals(new Object[]{company, new CreateVacancyCommand("Dev","Java",0,new BigDecimal("12.34"))}, arguments);
        result = null;
        Actor recruiter = new Actor(Role.RECRUITER, null);
        assertEquals(201, send("POST", "/candidates",
                "{\"name\":\"Иван\",\"specialization\":\"Java\",\"experienceYears\":1,\"salaryExpectation\":100}",
                "X-Role","recruiter").statusCode());
        assertArrayEquals(new Object[]{recruiter, new CreateCandidateCommand("Иван","Java",1,new BigDecimal("100"))}, arguments);
        assertEquals(201, send("POST", "/applications", "{\"vacancyId\":\"V1\",\"candidateId\":\"K1\"}",
                "X-Role","recruiter").statusCode());
        assertArrayEquals(new Object[]{recruiter, new ProposeCandidateCommand("V1","K1")}, arguments);
        assertEquals(200, send("POST","/applications/A1/decision","{\"decision\":\"accept\"}",
                "X-Role","company","X-Company-Id","C1").statusCode());
        assertArrayEquals(new Object[]{company, "A1", new DecideApplicationCommand(Decision.ACCEPT,null)}, arguments);
        assertEquals(200, send("PUT","/applications/A1/checklist/I1","{\"completed\":true}",
                "X-Role","recruiter").statusCode());
        assertArrayEquals(new Object[]{recruiter,"A1","I1",new MarkChecklistItemCommand(true)}, arguments);
    }

    @Test
    void rendersHistoryAndAnalytics() throws Exception {
        result = List.of(new ApplicationHistoryEntry("H1","A1",ApplicationStatus.ACCEPTED,
                ApplicationStatus.OFFER_CONFIRMED,Role.COMPANY, Instant.EPOCH,null));
        String history = send("GET","/applications/A1/history","","X-Role","recruiter").body();
        assertTrue(history.contains("\"toStatus\":\"offer_confirmed\""));
        assertTrue(history.contains("\"changedAt\":\"1970-01-01T00:00:00Z\""));
        result = new AnalyticsSummary(Map.of(VacancyStatus.OPEN, 1L), Map.of(ApplicationStatus.OFFER_CONFIRMED, 1L));
        assertEquals("{\"vacancies\":{\"open\":1},\"applications\":{\"offer_confirmed\":1}}",
                send("GET","/analytics","","X-Role","recruiter").body());
    }

    @Test
    void exportsCsvAsAttachment() throws Exception {
        result = "id,status\nA1,started\n";
        var csv = send("GET","/vacancies/V1/applications/export","","X-Role","recruiter");
        assertEquals(result, csv.body());
        assertEquals("text/csv; charset=utf-8", csv.headers().firstValue("Content-Type").orElseThrow());
        assertTrue(csv.headers().firstValue("Content-Disposition").orElseThrow().startsWith("attachment"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "{", "null", "{\"completed\":null}", "{\"completed\":\"true\"}",
            "{\"completed\":false} {}", "{\"completed\":true,\"completed\":false}", "{\"completed\":true,\"extra\":1}"})
    void rejectsMalformedCommandsBeforeDispatch(String body) throws Exception {
        assertEquals(400, send("PUT","/applications/A1/checklist/I1",body,"X-Role","recruiter").statusCode());
        assertNull(called);
    }

    @Test
    void rejectsInvalidRoleHeadersAndUnknownRoutes() throws Exception {
        for (String[] headers : Arrays.asList(new String[]{}, new String[]{"X-Role","unknown"}, new String[]{"X-Role","company"})) {
            assertEquals(400, send("GET","/vacancies","",headers).statusCode());
        }
        assertEquals(404, send("GET","/unknown","").statusCode());
        var wrongMethod = send("DELETE","/vacancies","");
        assertEquals(405, wrongMethod.statusCode());
        assertTrue(wrongMethod.headers().firstValue("Allow").orElseThrow().contains("GET"));
        assertNull(called);
    }

    @Test
    void rejectsUnexpectedBodyBeforeChangingState() throws Exception {
        assertEquals(400, send("POST","/applications/A1/confirm-offer","{}", "X-Role","company","X-Company-Id","C1").statusCode());
        assertNull(called);
    }

    @Test
    void mapsServiceErrors() throws Exception {
        var errors = Map.of(400, new InvalidInputException("invalid"), 403, new AccessDeniedException("forbidden"),
                404, new NotFoundException("missing"), 409, new ConflictException("conflict"));
        for (var entry : errors.entrySet()) {
            failure = entry.getValue();
            var response = send("POST","/applications/A1/confirm-offer","","X-Role","company","X-Company-Id","C1");
            assertEquals(entry.getKey().intValue(), response.statusCode());
            assertEquals("{\"error\":\"" + failure.getMessage() + "\"}", response.body());
        }
    }
}
