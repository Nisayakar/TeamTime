package com.teamtime.integration;

import com.teamtime.testsupport.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@SpringBootTest
@TestPropertySource(properties = {
		"spring.jpa.hibernate.ddl-auto=create-drop",
		"spring.jpa.show-sql=false",
		"jwt.secret=test-jwt-secret-with-at-least-32-characters",
		"verification.code.secret=test-secret",
		"spring.mail.username=noreply@teamtime.test"
})
class BackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
