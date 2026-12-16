package dk.ek.smartprojectplanner.model.view;

/**
 * What the delete dialog on the project page shows before a manager confirms (US8):
 * what kind of item it is, its name, where the form posts, and where "Annuller" goes.
 * The database deletes everything below the item by itself (ON DELETE CASCADE).
 */
public class DeletePreview {

    private final String kind;          // "projekt", "delprojekt", "opgave" or "delopgave"
    private final String name;
    private final String action;        // the delete route the form posts to
    private final String cancelUrl;     // back to the edit panel the user came from

    /**
     * @param kind      what is deleted, in Danish and lower case, e.g. "delprojekt"
     * @param name      the item's name
     * @param action    the delete route the dialog's form posts to
     * @param cancelUrl where "Annuller" goes
     */
    public DeletePreview(String kind, String name, String action, String cancelUrl) {
        this.kind = kind;
        this.name = name;
        this.action = action;
        this.cancelUrl = cancelUrl;
    }

    public String getKind() {
        return kind;
    }

    public String getName() {
        return name;
    }

    public String getAction() {
        return action;
    }

    public String getCancelUrl() {
        return cancelUrl;
    }
}
