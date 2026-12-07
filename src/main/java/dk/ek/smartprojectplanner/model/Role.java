package dk.ek.smartprojectplanner.model;

/** The two kinds of user. Stored as the code in app_user.role; shown to users as the Danish label. */
public enum Role {
    MANAGER("Projektleder"),
    EMPLOYEE("Medarbejder");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    /** The Danish text to show in the views, e.g. "Projektleder". */
    public String getLabel() {
        return label;
    }
}