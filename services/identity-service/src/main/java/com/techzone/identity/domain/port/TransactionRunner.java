package com.techzone.identity.domain.port;

import java.util.function.Supplier;

public interface TransactionRunner {
    <T> T inTransaction(Supplier<T> action);
}
