package ru.team.hiring.contracts.error;

public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) { super(message); }
}
