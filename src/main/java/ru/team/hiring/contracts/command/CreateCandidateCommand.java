package ru.team.hiring.contracts.command;

import java.math.BigDecimal;

public record CreateCandidateCommand(String name, String specialization, int experienceYears,
                                     BigDecimal salaryExpectation) { }
