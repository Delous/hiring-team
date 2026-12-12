package ru.team.hiring.contracts.error;

public class InvalidInputException extends RuntimeException {
    public InvalidInputException(String message) { super(message); }
}
