package dk.ek.smartprojectplanner.model;

/** The status of a subproject or a task. Stored as the code in sub_project.status and task.status; shown to users as the Danish label. */
public enum WorkStatus {
    NOT_STARTED("Ikke startet"),
    IN_PROGRESS("I gang"),
    DONE("Færdig");

    private final String label;

    WorkStatus(String label) {
        this.label = label;
    }

    /** The Danish text to show in the views, e.g. "I gang". */
    public String getLabel() {
        return label;
    }
}
