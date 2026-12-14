package ru.team.hiring.db;

import ru.team.hiring.contracts.model.*;
import ru.team.hiring.contracts.port.RelocationChecklistRepository;
import java.util.List;
import java.util.Optional;

/** PostgreSQL implementation of the RelocationChecklist storage port. */
final class RelocationChecklistRepositoryImpl implements RelocationChecklistRepository {
    private final Database db;
    RelocationChecklistRepositoryImpl(Database db) { this.db = db; }
    private static final Database.Mapper<RelocationChecklistItem> ITEM = r -> new RelocationChecklistItem(r.getString("id"),r.getString("application_id"),r.getString("item_name"),r.getBoolean("completed"));
    @Override
    public List<RelocationChecklistItem> findByApplicationId(String id) { return db.query("SELECT * FROM relocation_item WHERE application_id=? ORDER BY id",ITEM,id); }
    @Override
    public Optional<RelocationChecklistItem> findById(String id) { return Database.first(db.query("SELECT * FROM relocation_item WHERE id=?",ITEM,id)); }
    @Override
    public boolean existsByApplicationId(String id) { return !db.query("SELECT 1 FROM relocation_item WHERE application_id=? LIMIT 1",r -> r.getInt(1),id).isEmpty(); }
    @Override
    public RelocationChecklistItem save(RelocationChecklistItem i) { return db.query("INSERT INTO relocation_item VALUES(COALESCE(?,gen_random_uuid()::text),?,?,?) ON CONFLICT(id) DO UPDATE SET application_id=excluded.application_id,item_name=excluded.item_name,completed=excluded.completed RETURNING *",ITEM,i.id(),i.applicationId(),i.itemName(),i.completed()).get(0); }
}
