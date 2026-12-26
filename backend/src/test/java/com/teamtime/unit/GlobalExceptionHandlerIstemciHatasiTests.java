package com.teamtime.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.multipart.MultipartException;

import com.teamtime.exception.GlobalExceptionHandler;

class GlobalExceptionHandlerIstemciHatasiTests {

    private final GlobalExceptionHandler yakalayici = new GlobalExceptionHandler();
    private final MockHttpServletRequest istek = new MockHttpServletRequest("POST", "/api/profile/avatar");

    @Test
    @DisplayName("İçerik tipi hatası 415, multipart hatası 400 olur")
    void istemciHatalari() {
        assertEquals(415, yakalayici.handleMediaTypeNotSupportedException(
                new HttpMediaTypeNotSupportedException("text/plain"), istek).getStatusCode().value());
        assertEquals(400, yakalayici.handleMultipartException(
                new MultipartException("multipart değil"), istek).getStatusCode().value());
    }
}
