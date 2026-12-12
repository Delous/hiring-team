package ru.team.hiring.contracts.command;

import java.math.BigDecimal;

public record CreateVacancyCommand(String title, String specialization, int minExperienceYears,
                                   BigDecimal salaryBudgetMax) { }
