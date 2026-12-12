package ru.team.hiring.contracts.port;

import ru.team.hiring.contracts.model.Company;
import java.util.List;
import java.util.Optional;

public interface CompanyRepository {
    Optional<Company> findById(String companyId);
    List<Company> findAll();
}
