package ru.team.hiring.contracts.port;

import java.util.function.Supplier;

/** Runs a unit of work atomically; DB adapter owns transaction implementation. */
public interface TransactionRunner {
    <T> T inTransaction(Supplier<T> work);
}
