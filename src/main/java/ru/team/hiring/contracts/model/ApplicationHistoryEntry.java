package ru.team.hiring.contracts.model;

import java.time.Instant;

public record ApplicationHistoryEntry(String id, String applicationId,
                                      ApplicationStatus fromStatus, ApplicationStatus toStatus,
                                      Role actorRole, Instant changedAt, String reason) { }
