package com.runforge.backend.jobs;

import org.springframework.stereotype.Component;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/** Coordinates job creation and workers with the bulk history cleanup. */
@Component
public class JobProcessingGate {

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);

    public Lock workerLock() {
        return lock.readLock();
    }

    public Lock createLock() {
        return lock.readLock();
    }

    public Lock clearLock() {
        return lock.writeLock();
    }
}
