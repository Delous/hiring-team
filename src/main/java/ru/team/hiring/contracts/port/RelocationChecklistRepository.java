package ru.team.hiring.contracts.port;

import ru.team.hiring.contracts.model.RelocationChecklistItem;
import java.util.List;
import java.util.Optional;

public interface RelocationChecklistRepository {
    List<RelocationChecklistItem> findByApplicationId(String applicationId);
    Optional<RelocationChecklistItem> findById(String itemId);
    RelocationChecklistItem save(RelocationChecklistItem item);
    boolean existsByApplicationId(String applicationId);
}
