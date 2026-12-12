package ru.team.hiring.contracts.model;

public record Application(String id, String vacancyId, String candidateId, ApplicationStatus status) { }
