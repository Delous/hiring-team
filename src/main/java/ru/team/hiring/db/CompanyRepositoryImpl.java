package ru.team.hiring.db;

import ru.team.hiring.contracts.model.*;
import ru.team.hiring.contracts.port.CompanyRepository;
import java.util.List;
import java.util.Optional;

/** PostgreSQL implementation of the Company storage port. */
final class CompanyRepositoryImpl implements CompanyRepository {
    private final Database db;
    CompanyRepositoryImpl(Database db) { this.db = db; }
    private static final Database.Mapper<Company> COMPANY = r -> new Company(r.getString("id"),r.getString("name"));
    @Override
    public Optional<Company> findById(String id) { return Database.first(db.query("SELECT * FROM company WHERE id=?",COMPANY,id)); }
    @Override
    public List<Company> findAll() { return db.query("SELECT * FROM company ORDER BY id",COMPANY); }
}
