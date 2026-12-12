package ru.team.hiring.contracts.port;

import ru.team.hiring.contracts.model.*;
import java.util.List;
import java.util.Optional;

public interface VacancyRepository {
    Optional<Vacancy> findById(String vacancyId);
    List<Vacancy> findAll();
    List<Vacancy> findByCompanyId(String companyId);
    Vacancy save(Vacancy vacancy);
}
