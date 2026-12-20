package ru.team.hiring.db;

import ru.team.hiring.contracts.model.*;
import ru.team.hiring.contracts.port.ApplicationRepository;
import java.util.List;
import java.util.Optional;

/** PostgreSQL implementation of the Application storage port. */
final class ApplicationRepositoryImpl implements ApplicationRepository {
    private final Database db;
    ApplicationRepositoryImpl(Database db) { this.db = db; }
    private static final Database.Mapper<Application> APPLICATION = r -> new Application(r.getString("id"),r.getString("vacancy_id"),r.getString("candidate_id"),ApplicationStatus.valueOf(r.getString("status")));
    @Override
    public Optional<Application> findById(String id) { return Database.first(db.query("SELECT * FROM application WHERE id=?",APPLICATION,id)); }
    @Override
    public Optional<Application> findByVacancyIdAndCandidateId(String v,String c) { return Database.first(db.query("SELECT * FROM application WHERE vacancy_id=? AND candidate_id=?",APPLICATION,v,c)); }
    @Override
    public List<Application> findByVacancyId(String id) { return db.query("SELECT * FROM application WHERE vacancy_id=? ORDER BY id",APPLICATION,id); }
    @Override
    public List<Application> findByCandidateId(String id) { return db.query("SELECT * FROM application WHERE candidate_id=? ORDER BY id",APPLICATION,id); }
    @Override
    public List<Application> findAll() { return db.query("SELECT * FROM application ORDER BY id",APPLICATION); }
    @Override
    public Application save(Application a) { return db.query("INSERT INTO application VALUES(COALESCE(?,gen_random_uuid()::text),?,?,?) ON CONFLICT(id) DO UPDATE SET vacancy_id=excluded.vacancy_id,candidate_id=excluded.candidate_id,status=excluded.status RETURNING *",APPLICATION,a.id(),a.vacancyId(),a.candidateId(),a.status()).get(0); }
}
