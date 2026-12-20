package com.teamtime.testsupport;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.ActiveProfiles;

/**
 * Her integration test sınıfında bulunmalı: ortak "test" profilini
 * (application-test.properties) etkinleştirir ve sınıf başlamadan önce tabloları temizler.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@ActiveProfiles("test")
@ExtendWith(DatabaseCleanupExtension.class)
public @interface IntegrationTest {
}
