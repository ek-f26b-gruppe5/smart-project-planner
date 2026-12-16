package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.model.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Unit tests for RoleCheck: only managers get through. */
class RoleCheckTest {

    /** A manager → no exception. */
    @Test
    void requireManager_manager_doesNotThrow() {
        // Act + Assert
        assertDoesNotThrow(() -> RoleCheck.requireManager(Role.MANAGER));
    }

    /** An employee → ForbiddenException with "Du har ikke adgang til denne side." */
    @Test
    void requireManager_employee_throwsForbidden() {
        // Act + Assert
        ForbiddenException ex = assertThrows(ForbiddenException.class,
                () -> RoleCheck.requireManager(Role.EMPLOYEE));
        assertEquals(RoleCheck.ACCESS_DENIED, ex.getMessage());
    }

    /** No role (not logged in) → ForbiddenException. */
    @Test
    void requireManager_noRole_throwsForbidden() {
        // Act + Assert
        assertThrows(ForbiddenException.class, () -> RoleCheck.requireManager(null));
    }
}
