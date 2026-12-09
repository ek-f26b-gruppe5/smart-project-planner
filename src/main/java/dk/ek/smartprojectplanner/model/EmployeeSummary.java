package dk.ek.smartprojectplanner.model;

/**
 * A read-only view of a user for the Medarbejdere page. It is not a copy of the app_user table:
 * it leaves out the password hash, and it will grow with the columns the page needs
 * (active subtasks and next deadline with US13, competences with US14).
 */
public class EmployeeSummary {
    private final int id;
    private final String name;
    private final String email;
    private final Role role;

    public EmployeeSummary(int id, String name, String email, Role role) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.role = role;
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public Role getRole() {
        return role;
    }

    /**
     * The letters shown in the avatar: the first letter of the first two words ("Lea Leder" → "LL"),
     * or the first two letters of a one-word name ("Carla" → "CA").
     *
     * @return one or two upper-case letters, or an empty string if the name is blank
     */
    public String getInitials() {
        String[] words = name == null ? new String[0] : name.trim().split("\\s+");
        if (words.length == 0 || words[0].isEmpty()) {
            return "";
        }
        if (words.length == 1) {
            return words[0].substring(0, Math.min(2, words[0].length())).toUpperCase();
        }
        return (words[0].substring(0, 1) + words[1].substring(0, 1)).toUpperCase();
    }
}