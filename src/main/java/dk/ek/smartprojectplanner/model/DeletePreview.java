package dk.ek.smartprojectplanner.model;

/**
 * What the delete dialog on the project page shows before a manager confirms (US8):
 * the item's name, what disappears with it, and where the form posts.
 * The database deletes everything below by itself (ON DELETE CASCADE); this only tells the user how much.
 */
public class DeletePreview {

    private final String kind;          // "projekt", "delprojekt", "opgave" or "delopgave"
    private final String name;
    private final String action;        // the delete route the form posts to
    private final String cancelUrl;     // back to the edit panel the user came from
    private final int subProjects;
    private final int tasks;
    private final int subtasks;
    private final int hours;

    /**
     * @param kind        what is deleted, in Danish and lower case, e.g. "delprojekt"
     * @param name        the item's name
     * @param action      the delete route the dialog's form posts to
     * @param cancelUrl   where "Annuller" goes
     * @param subProjects how many subprojects go with it
     * @param tasks       how many tasks go with it
     * @param subtasks    how many subtasks go with it
     * @param hours       the estimated hours that disappear from the plan
     */
    public DeletePreview(String kind, String name, String action, String cancelUrl,
                         int subProjects, int tasks, int subtasks, int hours) {
        this.kind = kind;
        this.name = name;
        this.action = action;
        this.cancelUrl = cancelUrl;
        this.subProjects = subProjects;
        this.tasks = tasks;
        this.subtasks = subtasks;
        this.hours = hours;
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

    public int getSubProjects() {
        return subProjects;
    }

    public int getTasks() {
        return tasks;
    }

    public int getSubtasks() {
        return subtasks;
    }

    public int getHours() {
        return hours;
    }

    /**
     * The sentence the dialog shows about what goes with the item, e.g.
     * "Delprojektet og dets 2 opgaver og 1 delopgave (24 timer) slettes."
     * The hours are left out when there are none.
     *
     * @return the sentence, with singular and plural in Danish
     */
    public String getConsequence() {
        String what = switch (kind) {
            case "projekt" -> "Projektet";
            case "delprojekt" -> "Delprojektet";
            case "opgave" -> "Opgaven";
            default -> "Delopgaven";
        };
        String possessive = kind.equals("opgave") || kind.equals("delopgave") ? "dens" : "dets";

        StringBuilder below = new StringBuilder();
        addPart(below, subProjects, "delprojekt", "delprojekter");
        addPart(below, tasks, "opgave", "opgaver");
        addPart(below, subtasks, "delopgave", "delopgaver");

        // the hours only when there are any, e.g. not for an empty project
        String hoursText = hours == 0 ? "" : hours == 1 ? " (1 time)" : " (" + hours + " timer)";
        if (below.isEmpty()) {
            return what + hoursText + " slettes.";
        }
        return what + " og " + possessive + " " + below + hoursText + " slettes.";
    }

    /** Adds "2 opgaver" to the list, joined with ", " and a final " og "; skips counts of 0. */
    private static void addPart(StringBuilder text, int count, String singular, String plural) {
        if (count == 0) {
            return;
        }
        String part = count + " " + (count == 1 ? singular : plural);
        if (text.isEmpty()) {
            text.append(part);
            return;
        }
        int lastAnd = text.lastIndexOf(" og ");
        if (lastAnd >= 0) {
            // "2 delprojekter og 3 opgaver" + "1 delopgave" → "2 delprojekter, 3 opgaver og 1 delopgave"
            text.replace(lastAnd, lastAnd + 4, ", ");
        }
        text.append(" og ").append(part);
    }
}