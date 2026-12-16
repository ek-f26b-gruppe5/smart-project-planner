package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.repository.HealthRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
public class HealthService {
    private static final Logger log = LoggerFactory.getLogger(HealthService.class);

    private final HealthRepository repository;

    public HealthService(HealthRepository repository) {
        this.repository = repository;
    }

    public String databaseStatus() {
        try {
            return repository.isDatabaseUp() ? "OK" : "ERROR";
        } catch (DataAccessException ex) {
            // N9: logged, so a database problem in production shows in the log stream, not only as "ERROR"
            log.error("Database health check failed", ex);
            return "ERROR";
        }
    }
}