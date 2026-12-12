package ru.team.hiring.contracts.model;

import java.util.Map;

public record AnalyticsSummary(Map<VacancyStatus, Long> vacancies,
                               Map<ApplicationStatus, Long> applications) {
    public AnalyticsSummary {
        vacancies = Map.copyOf(vacancies);
        applications = Map.copyOf(applications);
    }
}
