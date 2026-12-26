package com.resolveai.identity.service;

public final class ActiveUserUnavailableException extends RuntimeException {
    public ActiveUserUnavailableException() {
        super("Account unavailable");
    }
}
