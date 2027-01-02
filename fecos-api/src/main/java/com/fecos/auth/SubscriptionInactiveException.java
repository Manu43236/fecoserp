package com.fecos.auth;

/** Thrown when a tenant's trial/subscription has expired or been disabled — blocks login. */
public class SubscriptionInactiveException extends RuntimeException {
    public SubscriptionInactiveException(String message) {
        super(message);
    }
}
