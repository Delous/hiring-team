package ru.team.hiring.contracts.model;

import java.math.BigDecimal;

public record Candidate(String id, String name, String specialization,
                        int experienceYears, BigDecimal salaryExpectation) { }
