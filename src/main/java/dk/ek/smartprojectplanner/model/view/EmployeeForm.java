package dk.ek.smartprojectplanner.model.view;

import dk.ek.smartprojectplanner.model.User;

import java.util.ArrayList;
import java.util.List;

/**
 * What the manager types in the "Ny medarbejder" panel. Spring fills it from the form fields
 * by name (name, email, password), and the template reads it back to keep the typed values
 * when the input is invalid, including the ticked competences (US14).
 * <p>
 *     No toString(): it would print the password in a log.
 * </p>
 */
public class EmployeeForm {
    private String name;
    private String email;
    private String password;
    private List<Integer> competenceIds = new ArrayList<>();   // the ticked boxes; none ticked sends nothing
    private Integer weeklyHours = User.DEFAULT_WEEKLY_HOURS;   // US16; an empty field binds as null

    // Needed for @ModelAttribute: Spring creates an empty form, then calls the setters
    public EmployeeForm() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public List<Integer> getCompetenceIds() {
        return competenceIds;
    }

    public void setCompetenceIds(List<Integer> competenceIds) {
        this.competenceIds = competenceIds;
    }

    public Integer getWeeklyHours() {
        return weeklyHours;
    }

    public void setWeeklyHours(Integer weeklyHours) {
        this.weeklyHours = weeklyHours;
    }
}