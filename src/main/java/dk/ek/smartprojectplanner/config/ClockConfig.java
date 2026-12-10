package dk.ek.smartprojectplanner.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Provides the clock that tells what day it is, e.g. for the hours per day until a deadline (US10).
 * Danish time, so "today" changes at midnight in Copenhagen even when the server runs in UTC (Azure).
 * Tests use a fixed clock instead, so their results don't depend on the day they run.
 */
@Configuration
public class ClockConfig {

    /** The real clock, in Danish time. */
    @Bean
    public Clock clock() {
        return Clock.system(ZoneId.of("Europe/Copenhagen"));
    }
}