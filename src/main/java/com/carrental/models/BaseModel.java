package com.carrental.models;

import java.time.Instant;

/** Audit timestamps shared by entities: set when created, refreshed by touch() on every real change. */
public abstract class BaseModel {
    private final Instant createdAt = Instant.now();
    private Instant updatedAt = createdAt;

    protected synchronized void touch() {
        updatedAt = Instant.now();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public synchronized Instant getUpdatedAt() {
        return updatedAt;
    }
}
