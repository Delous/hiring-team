package ru.team.hiring.contracts.model;

public record Actor(Role role, String companyId) {
    public Actor {
        if (role == null) throw new IllegalArgumentException("role is required");
        if (role == Role.COMPANY && (companyId == null || companyId.isBlank()))
            throw new IllegalArgumentException("companyId is required for company role");
    }
}
