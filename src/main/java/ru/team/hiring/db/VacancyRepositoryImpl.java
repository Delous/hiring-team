package ru.team.hiring.db;

import ru.team.hiring.contracts.model.*;
import ru.team.hiring.contracts.port.VacancyRepository;
import java.util.List;
import java.util.Optional;

/** PostgreSQL implementation of the Vacancy storage port. */
final class VacancyRepositoryImpl implements VacancyRepository {
    private final Database db;
    VacancyRepositoryImpl(Database db) { this.db = db; }
    private static final Database.Mapper<Vacancy> VACANCY = r -> new Vacancy(r.getString("id"),r.getString("company_id"),r.getString("title"),r.getString("specialization"),r.getInt("min_experience_years"),r.getBigDecimal("salary_budget_max"),VacancyStatus.valueOf(r.getString("status")));
    @Override
    public Optional<Vacancy> findById(String id) { return Database.first(db.query("SELECT * FROM vacancy WHERE id=?",VACANCY,id)); }
    @Override
    public List<Vacancy> findAll() { return db.query("SELECT * FROM vacancy ORDER BY id",VACANCY); }
    @Override
    public List<Vacancy> findByCompanyId(String id) { return db.query("SELECT * FROM vacancy WHERE company_id=? ORDER BY id",VACANCY,id); }
    @Override
    public Vacancy save(Vacancy v) { return db.query("INSERT INTO vacancy VALUES(COALESCE(?,gen_random_uuid()::text),?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET company_id=excluded.company_id,title=excluded.title,specialization=excluded.specialization,min_experience_years=excluded.min_experience_years,salary_budget_max=excluded.salary_budget_max,status=excluded.status RETURNING *",VACANCY,v.id(),v.companyId(),v.title(),v.specialization(),v.minExperienceYears(),v.salaryBudgetMax(),v.status()).get(0); }
}
