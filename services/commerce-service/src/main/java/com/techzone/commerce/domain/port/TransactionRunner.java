package com.techzone.commerce.domain.port;

import java.util.function.Supplier;

public interface TransactionRunner {
    <T> T inTransaction(Supplier<T> action);
}
