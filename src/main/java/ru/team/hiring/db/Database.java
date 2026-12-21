package ru.team.hiring.db;

import ru.team.hiring.contracts.model.*;
import ru.team.hiring.contracts.port.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;

/** PostgreSQL adapters share one connection and monitor, including across transaction boundaries. */
public final class Database implements AutoCloseable, TransactionRunner {
    private final Connection connection;
    private boolean transaction;
    private boolean rollbackOnly;

    public Database(String jdbcUrl, String user, String password) {
        Connection opened = null;
        try {
            opened = DriverManager.getConnection(jdbcUrl, user, password);
            connection = opened;
            try (Statement s = connection.createStatement()) {
                try (InputStream input = Database.class.getResourceAsStream("/schema.sql")) {
                    if (input == null) throw new IOException("schema.sql missing");
                    for (String sql : new String(input.readAllBytes(), StandardCharsets.UTF_8).split(";"))
                        if (!sql.isBlank()) s.execute(sql);
                }
            }
        } catch (SQLException | IOException e) {
            if (opened != null) {
                try { opened.close(); } catch (SQLException close) { e.addSuppressed(close); }
            }
            throw new DatabaseException("Cannot initialize database", e);
        }
    }

    @FunctionalInterface interface Mapper<T> { T map(ResultSet r) throws SQLException; }
    synchronized <T> List<T> query(String sql, Mapper<T> mapper, Object... args) {
        try (PreparedStatement p = connection.prepareStatement(sql)) {
            bind(p,args);
            try (ResultSet r = p.executeQuery()) {
                List<T> result = new ArrayList<>();
                while (r.next()) result.add(mapper.map(r));
                return List.copyOf(result);
            }
        } catch (SQLException e) { if (transaction) rollbackOnly = true; throw new DatabaseException("Database query failed", e); }
    }
    synchronized void execute(String sql, Object... args) {
        try (PreparedStatement p = connection.prepareStatement(sql)) { bind(p,args); p.executeUpdate(); }
        catch (SQLException e) { if (transaction) rollbackOnly = true; throw new DatabaseException("Database write failed", e); }
    }
    private static void bind(PreparedStatement p, Object[] args) throws SQLException {
        for (int i=0;i<args.length;i++) {
            Object v=args[i];
            if (v instanceof Instant instant) p.setObject(i+1, instant.atOffset(java.time.ZoneOffset.UTC));
            else p.setObject(i+1, v instanceof Enum<?> ? v.toString() : v);
        }
    }
    static <T> Optional<T> first(List<T> values) { return values.stream().findFirst(); }
    @Override public synchronized <T> T inTransaction(Supplier<T> work) {
        if (transaction) {
            try { return work.get(); } catch (RuntimeException | Error e) { rollbackOnly=true; throw e; }
        }
        try {
            connection.setAutoCommit(false); transaction=true; rollbackOnly=false;
            try {
                T result=work.get();
                if (rollbackOnly) throw new IllegalStateException("Transaction marked for rollback");
                connection.commit(); return result;
            } catch (RuntimeException | Error | SQLException e) {
                try { connection.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                if (e instanceof SQLException sql) throw new DatabaseException("Commit failed",sql);
                throw e;
            } finally { transaction=false; connection.setAutoCommit(true); }
        } catch (SQLException e) { throw new DatabaseException("Transaction failed",e); }
    }
    @Override public synchronized void close() { try { connection.close(); } catch (SQLException e) { throw new DatabaseException("Close failed",e); } }


    public CompanyRepository companies() { return new CompanyRepositoryImpl(this); }
    public VacancyRepository vacancies() { return new VacancyRepositoryImpl(this); }
    public CandidateRepository candidates() { return new CandidateRepositoryImpl(this); }
    public ApplicationRepository applications() { return new ApplicationRepositoryImpl(this); }
    public ApplicationHistoryRepository history() { return new ApplicationHistoryRepositoryImpl(this); }
    public RelocationChecklistRepository checklist() { return new RelocationChecklistRepositoryImpl(this); }
    /** Explicitly load sample data into an empty database. Never runs automatically. */
    public void seedDemoData() {
        inTransaction(() -> {
            if (!companies().findAll().isEmpty() || !vacancies().findAll().isEmpty() || !candidates().findAll().isEmpty()) throw new IllegalStateException("Demo data requires an empty database");
            execute("INSERT INTO company VALUES(?,?),(?,?)","C1","Альфа","C2","Бета");
            vacancies().save(new Vacancy("V1","C1","Java-разработчик","Java",3,new java.math.BigDecimal("200000"),VacancyStatus.OPEN));
            vacancies().save(new Vacancy("V2","C2","QA-инженер","QA",2,new java.math.BigDecimal("150000"),VacancyStatus.OPEN));
            candidates().save(new Candidate("K1","Иван","Java",4,new java.math.BigDecimal("180000")));
            candidates().save(new Candidate("K2","Анна","Java",1,new java.math.BigDecimal("190000")));
            candidates().save(new Candidate("K3","Олег","QA",1,new java.math.BigDecimal("230000")));
            return null;
        });
    }
}
