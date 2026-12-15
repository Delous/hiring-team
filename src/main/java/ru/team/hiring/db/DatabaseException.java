package ru.team.hiring.db;

/** A storage failure; the cause contains the JDBC error. */
public class DatabaseException extends RuntimeException {
    public DatabaseException(String message, Throwable cause) { super(message, cause); }
}
