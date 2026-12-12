package ru.team.hiring.contracts.model;

public record CriterionResult(MatchCriterion criterion, boolean passed, String explanation) { }
