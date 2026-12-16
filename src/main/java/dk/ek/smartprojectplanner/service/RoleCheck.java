package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.model.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The "only managers" rule, in one place. Controllers call it before showing a form,
 * and services call it again before saving, so the rule holds even if a controller forgets.
 */
public final class RoleCheck {

    static final String ACCESS_DENIED = "Du har ikke adgang til denne side.";

    private static final Logger log = LoggerFactory.getLogger(RoleCheck.class);

    private RoleCheck() {
    }

    /**
     * Checks that the logged-in user is a manager.
     *
     * @param role the logged-in user's role; may be null
     * @throws ForbiddenException if the role isn't MANAGER
     */
    public static void requireManager(Role role) {
        if (role != Role.MANAGER) {
            log.warn("Manager-only action refused for role {}", role);
            throw new ForbiddenException(ACCESS_DENIED);
        }
    }
}
