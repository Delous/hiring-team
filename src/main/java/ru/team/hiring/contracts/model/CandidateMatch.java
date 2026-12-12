package ru.team.hiring.contracts.model;

import java.util.List;

public record CandidateMatch(Candidate candidate, int score, List<CriterionResult> criteria) {
    public CandidateMatch { criteria = List.copyOf(criteria); }
}
