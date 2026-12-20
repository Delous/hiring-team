package ru.team.hiring.db;

import ru.team.hiring.contracts.model.*;
import ru.team.hiring.contracts.port.CandidateRepository;
import java.util.List;
import java.util.Optional;

/** PostgreSQL implementation of the Candidate storage port. */
final class CandidateRepositoryImpl implements CandidateRepository {
    private final Database db;
    CandidateRepositoryImpl(Database db) { this.db = db; }
    private static final Database.Mapper<Candidate> CANDIDATE = r -> new Candidate(r.getString("id"),r.getString("name"),r.getString("specialization"),r.getInt("experience_years"),r.getBigDecimal("salary_expectation"));
    @Override
    public Optional<Candidate> findById(String id) { return Database.first(db.query("SELECT * FROM candidate WHERE id=?",CANDIDATE,id)); }
    @Override
    public List<Candidate> findAll() { return db.query("SELECT * FROM candidate ORDER BY id",CANDIDATE); }
    @Override
    public Candidate save(Candidate c) { return db.query("INSERT INTO candidate VALUES(COALESCE(?,gen_random_uuid()::text),?,?,?,?) ON CONFLICT(id) DO UPDATE SET name=excluded.name,specialization=excluded.specialization,experience_years=excluded.experience_years,salary_expectation=excluded.salary_expectation RETURNING *",CANDIDATE,c.id(),c.name(),c.specialization(),c.experienceYears(),c.salaryExpectation()).get(0); }
}
