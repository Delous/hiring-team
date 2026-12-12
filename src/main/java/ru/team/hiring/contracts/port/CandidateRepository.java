package ru.team.hiring.contracts.port;

import ru.team.hiring.contracts.model.Candidate;
import java.util.List;
import java.util.Optional;

public interface CandidateRepository {
    Optional<Candidate> findById(String candidateId);
    List<Candidate> findAll();
    Candidate save(Candidate candidate);
}
