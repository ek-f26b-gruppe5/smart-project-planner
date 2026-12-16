package dk.ek.smartprojectplanner.model;

import java.util.Objects;

/**
 * A competence from the shared list (US14), e.g. "Frontend". The list is fixed and maintained in SQL
 * (decision log); employees get competences from it, and tasks will require one of them (US15).
 */
public class Competence {

    private final int id;
    private final String name;

    /**
     * @param id   the competence's id in the competence table
     * @param name its name, unique in the list
     */
    public Competence(int id, String name) {
        this.id = id;
        this.name = name;
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    /** Two competences are the same if they have the same id, so tests and lists can compare them. */
    @Override
    public boolean equals(Object other) {
        return other instanceof Competence competence && competence.id == id;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return name;
    }
}
