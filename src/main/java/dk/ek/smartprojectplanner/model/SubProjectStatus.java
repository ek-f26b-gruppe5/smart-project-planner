package dk.ek.smartprojectplanner.model;

/** The status of a subproject. Stored as the code in sub_project.status; shown to users as the Danish label. */
public enum SubProjectStatus {
    NOT_STARTED("Ikke startet"),
    IN_PROGRESS("I gang"),
    DONE("Færdig");

    private final String label;

    SubProjectStatus(String label) {
        this.label = label;
    }

    /** The Danish text to show in the views, e.g. "I gang". */
    public String getLabel() {
        return label;
    }
}
