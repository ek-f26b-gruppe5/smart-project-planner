package dk.ek.smartprojectplanner.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertTrue;

@JdbcTest
@ActiveProfiles("test")
@Import(HealthRepository.class)
class HealthRepositoryTest {
    @Autowired
    HealthRepository repository;

    @Test
    void isDatabaseUp_onH2_returnsTrue() {
        assertTrue(repository.isDatabaseUp());
    }
}