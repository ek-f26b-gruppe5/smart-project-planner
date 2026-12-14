package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.CompetenceLoad;
import dk.ek.smartprojectplanner.model.EmployeeLoad;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.OpenTask;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.TaskWarning;
import dk.ek.smartprojectplanner.model.Workload;
import dk.ek.smartprojectplanner.repository.TaskAssignmentRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Works out the workload for a week (US16): per employee, the hours of their open work
 * against their capacity, and per competence, the hours needed against the hours available.
 * <p>
 *     Rules (decision log): a task's hours are spread as in US10 ({@link DailyNeedCalculator#hoursInPeriod}),
 *     only tasks without subtasks and subtasks count, a shared task is split evenly between its assignees,
 *     and a week's capacity is weekly_hours, in proportion to the working days left in the week.
 *     It is a separate service, so TaskService doesn't grow further; it only reads.
 * </p>
 */
@Service
public class WorkloadService {

    private static final int WORKING_DAYS_PER_WEEK = 5;
    private static final int MAX_SUGGESTIONS = 3;   // who could help on a task, on the dashboard
    // Outside this range the URL is treated as invalid; it also keeps LocalDate.of away from odd years
    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;

    private final TaskRepository taskRepository;
    private final TaskAssignmentRepository taskAssignmentRepository;
    private final UserService userService;
    private final TaskService taskService;
    private final DailyNeedCalculator dailyNeedCalculator;
    private final Clock clock;

    /**
     * @param taskRepository           finds the open work
     * @param taskAssignmentRepository finds who is assigned to it
     * @param userService              owns the "only managers" rule and the competence list
     * @param taskService              owns US15's rule for who lacks a task's competence, reused here
     * @param dailyNeedCalculator      spreads a task's hours over working days (US10), reused here
     * @param clock                    tells what day it is; a fixed one in tests
     */
    public WorkloadService(TaskRepository taskRepository, TaskAssignmentRepository taskAssignmentRepository,
                           UserService userService, TaskService taskService,
                           DailyNeedCalculator dailyNeedCalculator, Clock clock) {
        this.taskRepository = taskRepository;
        this.taskAssignmentRepository = taskAssignmentRepository;
        this.userService = userService;
        this.taskService = taskService;
        this.dailyNeedCalculator = dailyNeedCalculator;
        this.clock = clock;
    }

    /**
     * The workload from today to Friday. On a Saturday or Sunday it is the next week.
     *
     * @see #getWeek(Role, List, Integer, Integer)
     */
    public Workload getThisWeek(Role role, List<EmployeeSummary> employees) {
        return getWeek(role, employees, null, null);
    }

    /**
     * The workload in one ISO week, e.g. week 3 of 2027. Only managers may see it.
     * <p>
     *     The current week runs from today to Friday, with capacity for the days left; a later week runs
     *     Monday to Friday with full capacity. A past week, a missing or invalid week or year (e.g. week 54)
     *     gives the current week: the numbers are the work that is left, so a past week has nothing to show.
     * </p>
     *
     * @param role      the logged-in user's role; checked first
     * @param employees the users already shown on the page, with competences and weekly hours,
     *                  so they aren't read a second time
     * @param week      the ISO week number, or null for the current week
     * @param year      the ISO week-based year, or null for the current week
     * @return a row per employee (not managers) and a row per competence in the list
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the role isn't MANAGER
     */
    public Workload getWeek(Role role, List<EmployeeSummary> employees, Integer week, Integer year) {
        userService.requireManager(role);

        // 1. The period. The current week starts at the first working day from today
        LocalDate firstDay = DailyNeedCalculator.nextWorkingDay(LocalDate.now(clock));
        LocalDate currentMonday = firstDay.with(DayOfWeek.MONDAY);
        LocalDate monday = mondayOf(week, year);
        if (monday == null || monday.isBefore(currentMonday)) {
            monday = currentMonday;
        }
        boolean current = monday.equals(currentMonday);
        LocalDate from = current ? firstDay : monday;
        LocalDate to = monday.with(DayOfWeek.FRIDAY);
        double weekShare = (double) DailyNeedCalculator.countWorkingDays(from, to) / WORKING_DAYS_PER_WEEK;

        // 2. The open work and its assignees, in two queries for the whole page
        List<OpenTask> openWork = taskRepository.findOpenWork();
        List<Integer> taskIds = new ArrayList<>();
        for (OpenTask work : openWork) {
            taskIds.add(work.getTask().getId());
        }
        Map<Integer, List<EmployeeSummary>> assignees = taskAssignmentRepository.findAssignees(taskIds);

        // The employees with their competences, by id: the assignees from the query above have none loaded
        Map<Integer, EmployeeSummary> employeeById = new HashMap<>();
        for (EmployeeSummary employee : employees) {
            employeeById.put(employee.getId(), employee);
        }
        Map<Integer, Competence> competenceById = new HashMap<>();
        List<Competence> competenceList = userService.getCompetenceList(role);
        for (Competence competence : competenceList) {
            competenceById.put(competence.getId(), competence);
        }
        List<Task> tasksNeedingCompetence = new ArrayList<>();

        // 3. Each task's hours in the period go to its assignees (split evenly) and to its competence's demand
        Map<Integer, Double> hoursByEmployee = new HashMap<>();
        LocalDate nextWorkDay = null;   // for the hint on an empty week: where the next work starts
        Map<Integer, Double> demandByCompetence = new HashMap<>();
        for (OpenTask work : openWork) {
            Task task = work.getTask();
            double hours = dailyNeedCalculator.hoursInPeriod(task.getHours(), work.getSubProjectStart(),
                    task.getDeadline(), from, to);
            if (hours == 0) {
                nextWorkDay = earlier(nextWorkDay, startAfter(work, to));
                continue;
            }
            List<EmployeeSummary> people = assignees.getOrDefault(task.getId(), List.of());
            if (task.getCompetenceId() != null) {
                demandByCompetence.merge(task.getCompetenceId(), hours, Double::sum);
                tasksNeedingCompetence.add(task);   // checked in step 6, once everyone's hours are known
            }
            for (EmployeeSummary person : people) {
                hoursByEmployee.merge(person.getId(), hours / people.size(), Double::sum);
            }
        }

        // 4. A row per employee, with the capacity left in the week
        Map<Integer, EmployeeLoad> employeeLoads = new HashMap<>();
        for (EmployeeSummary employee : employees) {
            if (employee.getRole() == Role.EMPLOYEE) {
                employeeLoads.put(employee.getId(), new EmployeeLoad(employee,
                        hoursByEmployee.getOrDefault(employee.getId(), 0.0), employee.getWeeklyHours() * weekShare));
            }
        }

        // 5. A row per competence: demand against the capacity of the employees who have it
        List<CompetenceLoad> competenceLoads = new ArrayList<>();
        for (Competence competence : competenceList) {
            double available = 0;
            for (EmployeeSummary employee : employees) {
                if (employee.getRole() == Role.EMPLOYEE && employee.getCompetences().contains(competence)) {
                    available += employee.getWeeklyHours() * weekShare;
                }
            }
            competenceLoads.add(new CompetenceLoad(competence,
                    demandByCompetence.getOrDefault(competence.getId(), 0.0), available));
        }

        // 6. The week's tasks that don't have enough of their competence on them, to act on
        List<TaskWarning> taskWarnings = new ArrayList<>();
        for (Task task : tasksNeedingCompetence) {
            List<EmployeeSummary> people = assignees.getOrDefault(task.getId(), List.of());
            TaskWarning.Reason reason = reasonToWarn(task, people, employeeById, employeeLoads);
            Competence competence = competenceById.get(task.getCompetenceId());
            if (reason != null && competence != null) {
                taskWarnings.add(new TaskWarning(task, competence, reason,
                        suggestHelpers(task, people, employees, employeeLoads)));
            }
        }

        return new Workload(monday, from, to, current, employeeLoads, competenceLoads, taskWarnings, nextWorkDay);
    }

    /**
     * Why a task that requires a competence should be on the dashboard's list, or null if it is covered.
     * "Has the competence" is US15's rule ({@link TaskService#lacksCompetence}). Rule 3 is deliberately simple
     * (decision log): if everyone on the task who has the competence is over capacity this week, the task
     * needs another person; their hours aren't divided between their tasks.
     *
     * @param people         the task's assignees, from the assignments query (without competences)
     * @param employeeById   the same people with their competences loaded
     * @param employeeLoads  everyone's load this week
     * @return the reason, or null if someone with the competence on the task has hours left
     */
    private TaskWarning.Reason reasonToWarn(Task task, List<EmployeeSummary> people,
                                            Map<Integer, EmployeeSummary> employeeById,
                                            Map<Integer, EmployeeLoad> employeeLoads) {
        if (people.isEmpty()) {
            return TaskWarning.Reason.NOBODY_ASSIGNED;
        }
        boolean anyoneQualified = false;
        for (EmployeeSummary person : people) {
            EmployeeSummary withCompetences = employeeById.getOrDefault(person.getId(), person);
            if (!taskService.lacksCompetence(task, withCompetences)) {
                anyoneQualified = true;
                EmployeeLoad load = employeeLoads.get(person.getId());
                if (load == null || !load.isOverCapacity()) {
                    return null;   // a qualified person with hours left: covered
                }
            }
        }
        return anyoneQualified ? TaskWarning.Reason.QUALIFIED_OVERLOADED : TaskWarning.Reason.NOBODY_QUALIFIED;
    }

    /**
     * Who could help on a task: employees who have its competence, aren't on it already and have hours left
     * this week. The most free first, at most {@value #MAX_SUGGESTIONS}.
     */
    private List<EmployeeLoad> suggestHelpers(Task task, List<EmployeeSummary> people, List<EmployeeSummary> employees,
                                              Map<Integer, EmployeeLoad> employeeLoads) {
        List<Integer> onTask = new ArrayList<>();
        for (EmployeeSummary person : people) {
            onTask.add(person.getId());
        }
        List<EmployeeLoad> helpers = new ArrayList<>();
        for (EmployeeSummary employee : employees) {
            EmployeeLoad load = employeeLoads.get(employee.getId());
            if (load != null && !onTask.contains(employee.getId()) && load.getFreeHours() > 0
                    && !taskService.lacksCompetence(task, employee)) {
                helpers.add(load);
            }
        }
        helpers.sort(Comparator.comparingDouble(EmployeeLoad::getFreeHours).reversed());
        return helpers.size() > MAX_SUGGESTIONS ? helpers.subList(0, MAX_SUGGESTIONS) : helpers;
    }

    /**
     * When a piece of work that has nothing in the period starts, if that is after the period.
     * Work starts at the subproject's start, or today if that has passed.
     *
     * @return the start, or null if the work doesn't start after the period (e.g. its deadline has passed)
     */
    private LocalDate startAfter(OpenTask work, LocalDate periodEnd) {
        LocalDate today = LocalDate.now(clock);
        LocalDate start = work.getSubProjectStart() != null && work.getSubProjectStart().isAfter(today)
                ? work.getSubProjectStart() : today;
        return start.isAfter(periodEnd) ? DailyNeedCalculator.nextWorkingDay(start) : null;
    }

    /** The earlier of two days, where null means "none". */
    private static LocalDate earlier(LocalDate a, LocalDate b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.isBefore(b) ? a : b;
    }

    /**
     * The Monday of an ISO week. 4 January is always in week 1 of its year, so the week is counted from there.
     *
     * @param week the ISO week number
     * @param year the ISO week-based year
     * @return the Monday, or null if either is missing or the week doesn't exist that year (e.g. week 53 of 2027)
     */
    static LocalDate mondayOf(Integer week, Integer year) {
        if (week == null || year == null || year < MIN_YEAR || year > MAX_YEAR) {
            return null;
        }
        LocalDate fourthOfJanuary = LocalDate.of(year, 1, 4);
        long weeksInYear = fourthOfJanuary.range(WeekFields.ISO.weekOfWeekBasedYear()).getMaximum();
        if (week < 1 || week > weeksInYear) {
            return null;
        }
        return fourthOfJanuary.with(WeekFields.ISO.weekOfWeekBasedYear(), week).with(DayOfWeek.MONDAY);
    }
}