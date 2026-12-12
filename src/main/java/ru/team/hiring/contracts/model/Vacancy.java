package ru.team.hiring.contracts.model;

import java.math.BigDecimal;

public record Vacancy(String id, String companyId, String title, String specialization,
                      int minExperienceYears, BigDecimal salaryBudgetMax, VacancyStatus status) { }
