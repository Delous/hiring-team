package ru.team.hiring.contracts.error;

public class ConflictException extends RuntimeException {
    public ConflictException(String message) { super(message); }
}
