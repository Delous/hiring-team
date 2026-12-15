package ru.team.hiring.db;

import ru.team.hiring.contracts.model.*;
import ru.team.hiring.contracts.port.ApplicationHistoryRepository;
import java.util.List;
import java.util.Optional;

/** PostgreSQL implementation of the ApplicationHistory storage port. */
final class ApplicationHistoryRepositoryImpl implements ApplicationHistoryRepository {
    private final Database db;
    ApplicationHistoryRepositoryImpl(Database db) { this.db = db; }
    private static final Database.Mapper<ApplicationHistoryEntry> HISTORY = r -> new ApplicationHistoryEntry(r.getString("id"),r.getString("application_id"),r.getString("from_status")==null ? null : ApplicationStatus.valueOf(r.getString("from_status")),ApplicationStatus.valueOf(r.getString("to_status")),Role.valueOf(r.getString("actor_role")),r.getObject("changed_at", java.time.OffsetDateTime.class).toInstant(),r.getString("reason"));
    @Override
    public List<ApplicationHistoryEntry> findByApplicationId(String id) { return db.query("SELECT * FROM application_history WHERE application_id=? ORDER BY changed_at,id",HISTORY,id); }
    @Override
    public ApplicationHistoryEntry save(ApplicationHistoryEntry h) { return db.query("INSERT INTO application_history VALUES(COALESCE(?,gen_random_uuid()::text),?,?,?,?,?,?) RETURNING *",HISTORY,h.id(),h.applicationId(),h.fromStatus(),h.toStatus(),h.actorRole(),h.changedAt(),h.reason()).get(0); }
}
