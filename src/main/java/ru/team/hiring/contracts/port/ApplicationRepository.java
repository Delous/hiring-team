package ru.team.hiring.contracts.port;

import ru.team.hiring.contracts.model.Application;
import java.util.List;
import java.util.Optional;

public interface ApplicationRepository {
    Optional<Application> findById(String applicationId);
    Optional<Application> findByVacancyIdAndCandidateId(String vacancyId, String candidateId);
    List<Application> findByVacancyId(String vacancyId);
    List<Application> findByCandidateId(String candidateId);
    List<Application> findAll();
    Application save(Application application);
}
