package com.teamtime.exception;

public class AccountBlockedException extends RuntimeException {

    public static final String MESSAGE = "Hesabınız engellenmiştir. Lütfen sistem yöneticisiyle iletişime geçin.";

    public AccountBlockedException() {
        super(MESSAGE);
    }
}
