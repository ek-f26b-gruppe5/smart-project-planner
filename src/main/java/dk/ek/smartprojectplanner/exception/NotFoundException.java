package dk.ek.smartprojectplanner.exception;

/**
 * Thrown when something doesn't exist, or doesn't belong to the current user (see ProjectService.requireAccess).
 * Shown as a 404 page, so a user can't tell the two apart.
 */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}