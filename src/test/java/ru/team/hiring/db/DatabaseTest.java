package ru.team.hiring.db;

import org.junit.jupiter.api.Test;
import ru.team.hiring.contracts.model.*;
import java.sql.DriverManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class DatabaseTest {
    @Test void persistsAndRollsBackRelatedChanges() throws Exception {
        String baseUrl = System.getenv("TEST_DATABASE_URL");
        assumeTrue(baseUrl != null && !baseUrl.isBlank(), "Set TEST_DATABASE_URL to run PostgreSQL integration test");
        String user = System.getenv().getOrDefault("TEST_DATABASE_USER", "postgres");
        String password = System.getenv().getOrDefault("TEST_DATABASE_PASSWORD", "postgres");
        String schema = "test_" + UUID.randomUUID().toString().replace("-", "");
        try (var admin = DriverManager.getConnection(baseUrl, user, password)) {
            try (var statement = admin.createStatement()) { statement.execute("CREATE SCHEMA " + schema); }
            String url = baseUrl + (baseUrl.contains("?") ? "&" : "?") + "currentSchema=" + schema;
            try {
                try (Database db = new Database(url, user, password)) {
                    db.seedDemoData();
                    assertEquals(2, db.companies().findAll().size());
                    assertEquals(3, db.candidates().findAll().size());
                    var candidate = db.candidates().save(new Candidate(null, "Тест", "Java", 2, new BigDecimal("100")));
                    UUID.fromString(candidate.id());
                    var vacancy = db.vacancies().save(new Vacancy(null, "C1", "Тест", "Java", 0, new BigDecimal("100"), VacancyStatus.OPEN));
                    UUID.fromString(vacancy.id());
                    var generatedApplication = db.applications().save(new Application(null, vacancy.id(), candidate.id(), ApplicationStatus.PROPOSED));
                    UUID.fromString(generatedApplication.id());
                    var event = db.history().save(new ApplicationHistoryEntry(null, generatedApplication.id(), null, ApplicationStatus.PROPOSED, Role.RECRUITER, Instant.parse("2026-01-01T00:00:00Z"), null));
                    UUID.fromString(event.id());
                    var item = db.checklist().save(new RelocationChecklistItem(null, generatedApplication.id(), "виза", false));
                    UUID.fromString(item.id());
                    var updated = db.checklist().save(new RelocationChecklistItem(item.id(), generatedApplication.id(), "виза", true));
                    assertEquals(item.id(), updated.id());
                    assertTrue(db.checklist().findById(item.id()).orElseThrow().completed());
                    assertEquals(candidate, db.candidates().findById(candidate.id()).orElseThrow());
                    var application = new Application("A1", "V1", "K1", ApplicationStatus.PROPOSED);
                    db.inTransaction(() -> { db.applications().save(application); db.history().save(new ApplicationHistoryEntry("H1", "A1", null, ApplicationStatus.PROPOSED, Role.RECRUITER, Instant.parse("2026-01-01T00:00:00Z"), null)); return null; });
                    assertThrows(DatabaseException.class, () -> db.applications().save(new Application("A2", "V1", "K1", ApplicationStatus.PROPOSED)));
                    assertThrows(DatabaseException.class, () -> db.applications().save(new Application("A3", "missing", "K1", ApplicationStatus.PROPOSED)));
                    assertThrows(IllegalStateException.class, () -> db.inTransaction(() -> {
                        db.applications().save(new Application("A1", "V1", "K1", ApplicationStatus.OFFER_CONFIRMED));
                        db.checklist().save(new RelocationChecklistItem("I1", "A1", "виза", false));
                        throw new IllegalStateException("rollback");
                    }));
                    assertEquals(ApplicationStatus.PROPOSED, db.applications().findById("A1").orElseThrow().status());
                    assertTrue(db.checklist().findByApplicationId("A1").isEmpty());
                    db.checklist().save(new RelocationChecklistItem("I1", "A1", "виза", true));
                }
                try (Database db = new Database(url, user, password)) {
                    assertEquals(ApplicationStatus.PROPOSED, db.applications().findById("A1").orElseThrow().status());
                    assertEquals(1, db.history().findByApplicationId("A1").size());
                    assertTrue(db.checklist().findById("I1").orElseThrow().completed());
                    assertThrows(IllegalStateException.class, db::seedDemoData);
                }
            } finally {
                try (var statement = admin.createStatement()) { statement.execute("DROP SCHEMA " + schema + " CASCADE"); }
            }
        }
    }
}
