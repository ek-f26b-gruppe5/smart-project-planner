package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.CompetenceLoad;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.MyWeek;
import dk.ek.smartprojectplanner.model.OpenTask;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.TaskWarning;
import dk.ek.smartprojectplanner.model.Workload;
import dk.ek.smartprojectplanner.repository.TaskAssignmentRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for WorkloadService (US16). The repositories and UserService are mocked; the real
 * DailyNeedCalculator is used with a fixed "today", so the spreading rule from US10 is the one tested.
 */
@ExtendWith(MockitoExtension.class)
class WorkloadServiceTest {

    private static final ZoneId COPENHAGEN = ZoneId.of("Europe/Copenhagen");
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 14);
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 12, 16);
    private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 18);
    private static final LocalDate SUB_START = LocalDate.of(2026, 12, 1);

    private static final Competence UX_DESIGN = new Competence(2, "UX-design");
    private static final Competence FRONTEND = new Competence(3, "Frontend");
    private static final int CARLA_ID = 7;

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private TaskAssignmentRepository taskAssignmentRepository;   // returns an empty map unless a test stubs it

    @Mock
    private UserService userService;   // owns the "only managers" rule; does nothing unless told to throw

    private final List<OpenTask> openWork = new ArrayList<>();
    private final Map<Integer, List<EmployeeSummary>> assignees = new HashMap<>();

    /** The service with "today" on the given date. */
    private WorkloadService serviceOn(LocalDate today) {
        Clock clock = Clock.fixed(today.atStartOfDay(COPENHAGEN).toInstant(), COPENHAGEN);
        DailyNeedCalculator calculator = new DailyNeedCalculator(clock);
        // The real TaskService, for US15's lacksCompetence rule; it uses none of the other parts
        TaskService taskService = new TaskService(taskRepository, null, userService, taskAssignmentRepository, calculator);
        return new WorkloadService(taskRepository, taskAssignmentRepository, userService, taskService, calculator, clock);
    }

    /** Mads: employee, 37 hours, Frontend. */
    private static EmployeeSummary mads() {
        EmployeeSummary mads = new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
        mads.setCompetences(List.of(FRONTEND));
        return mads;
    }

    /** Carla: employee, 37 hours, Frontend and UX-design. */
    private static EmployeeSummary carla() {
        EmployeeSummary carla = new EmployeeSummary(CARLA_ID, "Carla", "carla@example.com", Role.EMPLOYEE);
        carla.setCompetences(List.of(FRONTEND, UX_DESIGN));
        return carla;
    }

    /** Lea: manager, never a row of her own. */
    private static EmployeeSummary lea() {
        return new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER);
    }

    /** An open task due this Friday, requiring the competence (null for none), assigned to the given people. */
    private void givenTask(int id, int hours, Competence competence, EmployeeSummary... people) {
        Task task = new Task(id, 1, null, "Opgave " + id, null, hours, FRIDAY, SubProjectStatus.IN_PROGRESS);
        task.setCompetenceId(competence == null ? null : competence.getId());
        openWork.add(new OpenTask(task, SUB_START));
        if (people.length > 0) {
            assignees.put(id, List.of(people));
        }
    }

    /** The open work, its assignees and the competence list (UX-design, Frontend) are what the tests set up. */
    private Workload workloadOn(LocalDate today, List<EmployeeSummary> employees) {
        when(taskRepository.findOpenWork()).thenReturn(openWork);
        lenient().when(taskAssignmentRepository.findAssignees(any())).thenReturn(assignees);
        when(userService.getCompetenceList(Role.MANAGER)).thenReturn(List.of(FRONTEND, UX_DESIGN));
        return serviceOn(today).getThisWeek(Role.MANAGER, employees);
    }

    /** The row for one competence. */
    private static CompetenceLoad row(Workload workload, Competence competence) {
        return workload.getCompetences().stream()
                .filter(c -> c.getCompetence().equals(competence)).findFirst().orElseThrow();
    }

    // ---------- employees ----------

    /** A 20-hour task this week shared by Mads and Carla → 10 hours each. */
    @Test
    void getThisWeek_sharedTask_isSplitBetweenAssignees() {
        // Arrange
        givenTask(1, 20, UX_DESIGN, mads(), carla());

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla()));

        // Assert
        assertEquals(10.0, workload.getEmployee(EMPLOYEE_ID).getHours(), 0.001);
        assertEquals(10.0, workload.getEmployee(CARLA_ID).getHours(), 0.001);
    }

    /** 50 hours this week on Mads, who has 37 → over capacity; Carla with nothing is not. */
    @Test
    void getThisWeek_moreHoursThanCapacity_isMarked() {
        // Arrange
        givenTask(1, 50, null, mads());

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla()));

        // Assert
        assertTrue(workload.getEmployee(EMPLOYEE_ID).isOverCapacity());
        assertEquals("50,0 / 37,0 t", workload.getEmployee(EMPLOYEE_ID).getLabel());
        assertFalse(workload.getEmployee(CARLA_ID).isOverCapacity());
    }

    /** On a Wednesday only 3 of 5 working days are left → 37 hours a week gives 22,2 hours of capacity. */
    @Test
    void getThisWeek_midWeek_capacityIsForTheDaysLeft() {
        // Act
        Workload workload = workloadOn(WEDNESDAY, List.of(mads()));

        // Assert
        assertEquals(22.2, workload.getEmployee(EMPLOYEE_ID).getCapacity(), 0.001);
        assertEquals(WEDNESDAY, workload.getFrom());
        assertEquals(FRIDAY, workload.getTo());
    }

    /** A manager gets no row, and an employee with 0 weekly hours has 0 capacity. */
    @Test
    void getThisWeek_managerAndZeroHours_noRowAndZeroCapacity() {
        // Arrange
        EmployeeSummary away = mads();
        away.setWeeklyHours(0);

        // Act
        Workload workload = workloadOn(MONDAY, List.of(away, lea()));

        // Assert
        assertNull(workload.getEmployee(MANAGER_ID));
        assertEquals(0.0, workload.getEmployee(EMPLOYEE_ID).getCapacity(), 0.001);
    }

    // ---------- competences ----------

    /** An unassigned 10-hour Frontend task → counts in Frontend's demand, but on nobody's hours. */
    @Test
    void getThisWeek_unassignedTask_countsOnlyInDemand() {
        // Arrange
        givenTask(1, 10, FRONTEND);

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla()));

        // Assert
        assertEquals(10.0, row(workload, FRONTEND).getDemand(), 0.001);
        assertEquals(0.0, workload.getEmployee(EMPLOYEE_ID).getHours(), 0.001);
        assertEquals(0.0, workload.getEmployee(CARLA_ID).getHours(), 0.001);
    }

    /**
     * 80 hours of UX-design this week, and only Carla (37 hours) has it → short by 43 hours.
     * Frontend is available from both Mads and Carla: 74 hours.
     */
    @Test
    void getThisWeek_demandAboveAvailable_isShort() {
        // Arrange
        givenTask(1, 80, UX_DESIGN, carla());

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla(), lea()));

        // Assert
        CompetenceLoad ux = row(workload, UX_DESIGN);
        assertEquals(80.0, ux.getDemand(), 0.001);
        assertEquals(37.0, ux.getAvailable(), 0.001);
        assertTrue(ux.isShort());
        assertEquals("43,0 t", ux.getShortfallLabel());
        assertEquals(74.0, row(workload, FRONTEND).getAvailable(), 0.001);
        assertFalse(row(workload, FRONTEND).isShort());
    }

    // ---------- access ----------

    /** An employee asks for the workload → ForbiddenException, and nothing is read. */
    @Test
    void getThisWeek_employee_throwsForbidden() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> serviceOn(MONDAY).getThisWeek(Role.EMPLOYEE, List.of()));
        verifyNoInteractions(taskRepository, taskAssignmentRepository);
    }

    // ---------- getWeek: other weeks ----------

    /** The workload for a given ISO week, with the same setup as workloadOn. */
    private Workload weekOn(LocalDate today, Integer week, Integer year, List<EmployeeSummary> employees) {
        when(taskRepository.findOpenWork()).thenReturn(openWork);
        lenient().when(taskAssignmentRepository.findAssignees(any())).thenReturn(assignees);
        when(userService.getCompetenceList(Role.MANAGER)).thenReturn(List.of(FRONTEND, UX_DESIGN));
        return serviceOn(today).getWeek(Role.MANAGER, employees, week, year);
    }

    /** Week 52 of 2026, seen from a Wednesday in week 51 → Monday 21.12 to Friday 25.12, with full capacity. */
    @Test
    void getWeek_laterWeek_isWholeWeekWithFullCapacity() {
        // Act
        Workload workload = weekOn(WEDNESDAY, 52, 2026, List.of(mads()));

        // Assert
        assertEquals(LocalDate.of(2026, 12, 21), workload.getFrom());
        assertEquals(LocalDate.of(2026, 12, 25), workload.getTo());
        assertFalse(workload.isCurrent());
        assertEquals(37.0, workload.getEmployee(EMPLOYEE_ID).getCapacity(), 0.001);
    }

    /** A task overdue since last Friday → all of it this week, none of it in week 52. */
    @Test
    void getWeek_overdueTask_isNotInALaterWeek() {
        // Arrange: 20 hours, due Friday 11.12, on Mads
        Task overdue = new Task(1, 1, null, "Forsinket", null, 20, LocalDate.of(2026, 12, 11), SubProjectStatus.IN_PROGRESS);
        openWork.add(new OpenTask(overdue, SUB_START));
        assignees.put(1, List.of(mads()));

        // Act
        Workload thisWeek = weekOn(MONDAY, null, null, List.of(mads()));
        Workload week52 = serviceOn(MONDAY).getWeek(Role.MANAGER, List.of(mads()), 52, 2026);

        // Assert
        assertEquals(20.0, thisWeek.getEmployee(EMPLOYEE_ID).getHours(), 0.001);
        assertEquals(0.0, week52.getEmployee(EMPLOYEE_ID).getHours(), 0.001);
    }

    /** Week 50, which has passed, or week 54, which doesn't exist → the current week. */
    @Test
    void getWeek_pastOrInvalidWeek_givesCurrentWeek() {
        // Act
        Workload past = weekOn(MONDAY, 50, 2026, List.of());
        Workload invalid = serviceOn(MONDAY).getWeek(Role.MANAGER, List.of(), 54, 2026);

        // Assert
        assertTrue(past.isCurrent());
        assertEquals(MONDAY, past.getFrom());
        assertTrue(invalid.isCurrent());
    }

    /** Week 53 of 2026 (28.12–01.01) → the next week is week 1 of 2027, and the previous week 52 of 2026. */
    @Test
    void getWeek_week53_nextIsWeek1OfNextYear() {
        // Act
        Workload workload = weekOn(MONDAY, 53, 2026, List.of());

        // Assert
        assertEquals(LocalDate.of(2026, 12, 28), workload.getFrom());
        assertEquals(LocalDate.of(2027, 1, 1), workload.getTo());
        assertEquals(1, workload.getNextWeek());
        assertEquals(2027, workload.getNextYear());
        assertEquals(52, workload.getPreviousWeek());
        assertEquals(2026, workload.getPreviousYear());
    }

    /** Week 53 of 2027 doesn't exist (2027 has 52 weeks) → null, so the page shows the current week. */
    @Test
    void mondayOf_weekThatDoesNotExist_isNull() {
        // Act
        LocalDate monday = WorkloadService.mondayOf(53, 2027);

        // Assert
        assertNull(monday);
    }

    // ---------- "Kræver handling": tasks without enough of their competence ----------

    private static final int DINA_ID = 8;

    /** Dina: employee, 37 hours, UX-design. */
    private static EmployeeSummary dina() {
        EmployeeSummary dina = new EmployeeSummary(DINA_ID, "Dina", "dina@example.com", Role.EMPLOYEE);
        dina.setCompetences(List.of(UX_DESIGN));
        return dina;
    }

    /** The only warning in the workload, failing the test if there are none or several. */
    private static TaskWarning onlyWarning(Workload workload) {
        assertEquals(1, workload.getTaskWarnings().size());
        return workload.getTaskWarnings().getFirst();
    }

    /** A UX-design task with nobody on it → "Ingen tildelt", and Carla and Dina (who have UX-design) are suggested. */
    @Test
    void getThisWeek_unassignedTaskWithCompetence_isListedWithHelpers() {
        // Arrange
        givenTask(1, 10, UX_DESIGN);

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla(), dina()));

        // Assert
        TaskWarning warning = onlyWarning(workload);
        assertEquals(TaskWarning.Reason.NOBODY_ASSIGNED, warning.getReason());
        assertEquals(List.of(CARLA_ID, DINA_ID), warning.getSuggestions().stream().map(h -> h.getEmployee().getId()).toList());
        assertTrue(warning.getSuggestions().stream().noneMatch(h -> h.getEmployee().getId() == EMPLOYEE_ID));
    }

    /** A UX-design task with only Mads (Frontend) on it → "Ingen af de tildelte har kompetencen". */
    @Test
    void getThisWeek_assigneeWithoutCompetence_isListed() {
        // Arrange
        givenTask(1, 10, UX_DESIGN, mads());

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla()));

        // Assert
        assertEquals(TaskWarning.Reason.NOBODY_QUALIFIED, onlyWarning(workload).getReason());
    }

    /** Carla (UX-design) on a 20-hour UX task, with hours left → covered, so not on the list. */
    @Test
    void getThisWeek_qualifiedAssigneeWithHoursLeft_isNotListed() {
        // Arrange
        givenTask(1, 20, UX_DESIGN, carla());

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla()));

        // Assert
        assertTrue(workload.getTaskWarnings().isEmpty());
    }

    /**
     * Carla on 50 hours of UX-design this week (37 hours capacity) → "overbelastede",
     * and Dina is suggested; Carla is not, as she is over and already on the task.
     */
    @Test
    void getThisWeek_qualifiedAssigneeOverCapacity_isListedWithOthersAsHelpers() {
        // Arrange
        givenTask(1, 50, UX_DESIGN, carla());

        // Act
        Workload workload = workloadOn(MONDAY, List.of(carla(), dina()));

        // Assert
        TaskWarning warning = onlyWarning(workload);
        assertEquals(TaskWarning.Reason.QUALIFIED_OVERLOADED, warning.getReason());
        assertEquals(List.of(DINA_ID), warning.getSuggestions().stream().map(h -> h.getEmployee().getId()).toList());
    }

    /** Carla over capacity, but Dina (UX-design, free) is on the task too → covered, so not on the list. */
    @Test
    void getThisWeek_anotherQualifiedAssigneeWithHoursLeft_isNotListed() {
        // Arrange
        givenTask(1, 50, UX_DESIGN, carla(), dina());
        givenTask(2, 40, null, carla());   // keeps Carla over capacity, even with the 50 hours split

        // Act
        Workload workload = workloadOn(MONDAY, List.of(carla(), dina()));

        // Assert
        assertTrue(workload.getTaskWarnings().isEmpty());
    }

    /** A task without a competence, and a UX task that starts after the week → neither is listed. */
    @Test
    void getThisWeek_noCompetenceOrNoHoursInWeek_isNotListed() {
        // Arrange
        givenTask(1, 10, null);
        Task later = new Task(2, 1, null, "Senere", null, 10, LocalDate.of(2027, 1, 15), SubProjectStatus.NOT_STARTED);
        later.setCompetenceId(UX_DESIGN.getId());
        openWork.add(new OpenTask(later, LocalDate.of(2027, 1, 4)));

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla()));

        // Assert
        assertTrue(workload.getTaskWarnings().isEmpty());
    }

    // ---------- getMyWeek: the employee's own week ----------

    /** Mads's own week, with "today" on the given date; his summary has 37 weekly hours. */
    private MyWeek myWeekOn(LocalDate today, Integer week, Integer year) {
        when(userService.getOwnSummary(EMPLOYEE_ID)).thenReturn(mads());
        when(taskRepository.findOpenWork()).thenReturn(openWork);
        lenient().when(taskAssignmentRepository.findAssignees(any())).thenReturn(assignees);
        return serviceOn(today).getMyWeek(EMPLOYEE_ID, week, year);
    }

    /** Mads is on task 1, Carla on task 2 → Mads's week only has task 1. */
    @Test
    void getMyWeek_onlyMyTasks() {
        // Arrange
        givenTask(1, 10, null, mads());
        givenTask(2, 20, null, carla());

        // Act
        MyWeek week = myWeekOn(MONDAY, null, null);

        // Assert
        assertEquals(List.of(1), week.getTasks().stream().map(t -> t.getTask().getId()).toList());
        assertEquals(10.0, week.getLoad().getHours(), 0.001);
    }

    /** A 20-hour task this week shared with Carla → Mads's share is 10 hours. */
    @Test
    void getMyWeek_sharedTask_givesMyShare() {
        // Arrange
        givenTask(1, 20, UX_DESIGN, mads(), carla());

        // Act
        MyWeek week = myWeekOn(MONDAY, null, null);

        // Assert
        assertEquals(10.0, week.getTasks().getFirst().getHours(), 0.001);
        assertEquals("10,0 t", week.getTasks().getFirst().getHoursLabel());
    }

    /** A task overdue since last Friday → in this week, with all its hours, and not in week 52. */
    @Test
    void getMyWeek_overdueTask_isInThisWeekOnly() {
        // Arrange
        Task overdue = new Task(1, 1, null, "Forsinket", null, 20, LocalDate.of(2026, 12, 11), SubProjectStatus.IN_PROGRESS);
        openWork.add(new OpenTask(overdue, SUB_START));
        assignees.put(1, List.of(mads()));

        // Act
        MyWeek thisWeek = myWeekOn(MONDAY, null, null);
        MyWeek week52 = serviceOn(MONDAY).getMyWeek(EMPLOYEE_ID, 52, 2026);

        // Assert
        assertEquals(20.0, thisWeek.getLoad().getHours(), 0.001);
        assertTrue(week52.isEmpty());
    }

    /** 50 hours this week against Mads's 37, and on a Wednesday only 22,2 → over capacity in both. */
    @Test
    void getMyWeek_capacityAndOverCapacity() {
        // Arrange
        givenTask(1, 50, null, mads());

        // Act
        MyWeek monday = myWeekOn(MONDAY, null, null);
        MyWeek wednesday = serviceOn(WEDNESDAY).getMyWeek(EMPLOYEE_ID, null, null);

        // Assert
        assertEquals(37.0, monday.getLoad().getCapacity(), 0.001);
        assertTrue(monday.getLoad().isOverCapacity());
        assertEquals(22.2, wednesday.getLoad().getCapacity(), 0.001);
    }
}