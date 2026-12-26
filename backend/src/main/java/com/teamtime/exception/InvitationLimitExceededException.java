package com.teamtime.exception;

public class InvitationLimitExceededException extends RuntimeException {
    public InvitationLimitExceededException(String message) {
        super(message);
    }
}
