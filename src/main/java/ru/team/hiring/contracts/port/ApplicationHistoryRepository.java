package ru.team.hiring.contracts.port;

import ru.team.hiring.contracts.model.ApplicationHistoryEntry;
import java.util.List;

public interface ApplicationHistoryRepository {
    List<ApplicationHistoryEntry> findByApplicationId(String applicationId);
    ApplicationHistoryEntry save(ApplicationHistoryEntry entry);
}
