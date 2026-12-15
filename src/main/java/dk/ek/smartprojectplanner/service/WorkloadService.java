package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.view.CompetenceLoad;
import dk.ek.smartprojectplanner.model.view.EmployeeLoad;
import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.model.view.MyTask;
import dk.ek.smartprojectplanner.model.view.MyWeek;
import dk.ek.smartprojectplanner.model.OpenTask;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.view.TaskWarning;
import dk.ek.smartprojectplanner.model.view.Workload;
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
 * Works out the workload for a week (US16), for the manager (everyone) and for an employee (their own week): per employee, the hours of their open work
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
    public Workload getThisWeek(Role role, List<User> employees) {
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
    public Workload getWeek(Role role, List<User> employees, Integer week, Integer year) {
        RoleCheck.requireManager(role);

        // 1. The period, and 2. every piece of open work's hours in it, with its assignees (two queries)
        Period period = resolvePeriod(week, year);
        WeekWork work = openWorkIn(period);
        List<Competence> competences = userService.getCompetenceList(role);

        // 3. Each task's hours go to its assignees and to its competence's demand
        Spread spread = spreadHours(work);
        // 4. A row per employee, and 5. a row per competence, against the capacity left in the week
        Map<Integer, EmployeeLoad> employeeLoads = employeeRows(employees, spread, period.weekShare());
        List<CompetenceLoad> competenceLoads = competenceRows(competences, employees, spread, period.weekShare());
        // 6. The week's tasks that don't have enough of their competence on them
        List<TaskWarning> taskWarnings = taskWarnings(spread, work, employees, employeeLoads, competences);

        return new Workload(period.monday(), period.from(), period.to(), period.current(),
                employeeLoads, competenceLoads, taskWarnings, nextWorkDay(work.openWork(), work, period));
    }

    /**
     * The employee's own week (US16): their share of each task's hours in one ISO week, against their capacity.
     * The same rules as {@link #getWeek}: the week, the spreading of hours and the split between assignees.
     * Anyone logged in may see their own week; the id comes from the session, never from the URL.
     *
     * @param userId the logged-in user's id
     * @param week   the ISO week number, or null for the current week
     * @param year   the ISO week-based year, or null for the current week
     * @return the employee's load and their tasks with hours in the week, earliest deadline first
     * @throws dk.ek.smartprojectplanner.exception.NotFoundException if no user has that id
     */
    public MyWeek getMyWeek(int userId, Integer week, Integer year) {
        User me = userService.getLoggedInUser(userId);
        Period period = resolvePeriod(week, year);
        WeekWork work = openWorkIn(period);

        List<OpenTask> mine = new ArrayList<>();
        List<MyTask> rows = new ArrayList<>();
        double total = 0;
        for (OpenTask openTask : work.openWork()) {
            List<User> people = work.assignees().getOrDefault(openTask.getTask().getId(), List.of());
            if (people.stream().noneMatch(person -> person.getId() == userId)) {
                continue;
            }
            mine.add(openTask);
            double share = work.hoursOf(openTask.getTask()) / people.size();
            if (share > 0) {
                rows.add(new MyTask(openTask, share));
                total += share;
            }
        }

        EmployeeLoad load = new EmployeeLoad(me, total, me.getWeeklyHours() * period.weekShare());
        return new MyWeek(period.monday(), period.from(), period.to(), period.current(), load, rows,
                nextWorkDay(mine, work, period));
    }

    /** The week being shown, and the share of a full week's capacity its days make up. */
    private record Period(LocalDate monday, LocalDate from, LocalDate to, boolean current, double weekShare) {
    }

    /**
     * The week's hours spread out: each employee's share of their tasks, each competence's demand,
     * and the tasks that need a competence (checked for warnings once everyone's hours are known).
     */
    private record Spread(Map<Integer, Double> hoursByEmployee, Map<Integer, Double> demandByCompetence,
                          List<Task> tasksNeedingCompetence) {
    }

    /** All open work, its assignees, and each piece's hours in the period (by task id). */
    private record WeekWork(List<OpenTask> openWork, Map<Integer, List<User>> assignees,
                            Map<Integer, Double> hoursByTask) {
        double hoursOf(Task task) {
            return hoursByTask.getOrDefault(task.getId(), 0.0);
        }
    }

    /**
     * Works out which week to show. The current week runs from the first working day from today to Friday;
     * a past, missing or invalid week gives the current one.
     */
    private Period resolvePeriod(Integer week, Integer year) {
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
        return new Period(monday, from, to, current, weekShare);
    }

    /**
     * Reads the open work and its assignees (two queries), and works out each piece's hours in the period
     * by US10's rule. Shared by the manager's workload and the employee's own week, so both count alike.
     */
    private WeekWork openWorkIn(Period period) {
        List<OpenTask> openWork = taskRepository.findOpenWork();
        List<Integer> taskIds = new ArrayList<>();
        Map<Integer, Double> hoursByTask = new HashMap<>();
        for (OpenTask work : openWork) {
            Task task = work.getTask();
            taskIds.add(task.getId());
            hoursByTask.put(task.getId(), dailyNeedCalculator.hoursInPeriod(task.getHours(),
                    work.getSubProjectStart(), task.getDeadline(), period.from(), period.to()));
        }
        return new WeekWork(openWork, taskAssignmentRepository.findAssignees(taskIds), hoursByTask);
    }

    /**
     * For the hint on an empty week: the first day after the period where some of the given work starts.
     *
     * @param candidates the work to look at: all of it for the manager, the employee's own for "Min uge"
     * @return the day, or null if none of it starts after the period
     */
    private LocalDate nextWorkDay(List<OpenTask> candidates, WeekWork work, Period period) {
        LocalDate next = null;
        for (OpenTask candidate : candidates) {
            if (work.hoursOf(candidate.getTask()) == 0) {
                next = earlier(next, startAfter(candidate, period.to()));
            }
        }
        return next;
    }

    /** Step 3: each task's hours in the period go to its assignees (split evenly) and to its competence's demand. */
    private Spread spreadHours(WeekWork work) {
        Map<Integer, Double> hoursByEmployee = new HashMap<>();
        Map<Integer, Double> demandByCompetence = new HashMap<>();
        List<Task> tasksNeedingCompetence = new ArrayList<>();
        for (OpenTask openTask : work.openWork()) {
            Task task = openTask.getTask();
            double hours = work.hoursOf(task);
            if (hours == 0) {
                continue;
            }
            List<User> people = work.assignees().getOrDefault(task.getId(), List.of());
            if (task.getCompetenceId() != null) {
                demandByCompetence.merge(task.getCompetenceId(), hours, Double::sum);
                tasksNeedingCompetence.add(task);
            }
            for (User person : people) {
                hoursByEmployee.merge(person.getId(), hours / people.size(), Double::sum);
            }
        }
        return new Spread(hoursByEmployee, demandByCompetence, tasksNeedingCompetence);
    }

    /** Step 4: a row per employee (not managers), with their hours against the capacity left in the week. */
    private Map<Integer, EmployeeLoad> employeeRows(List<User> employees, Spread spread, double weekShare) {
        Map<Integer, EmployeeLoad> employeeLoads = new HashMap<>();
        for (User employee : employees) {
            if (employee.getRole() == Role.EMPLOYEE) {
                employeeLoads.put(employee.getId(), new EmployeeLoad(employee,
                        spread.hoursByEmployee().getOrDefault(employee.getId(), 0.0),
                        employee.getWeeklyHours() * weekShare));
            }
        }
        return employeeLoads;
    }

    /** Step 5: a row per competence in the list: demand against the capacity of the employees who have it. */
    private List<CompetenceLoad> competenceRows(List<Competence> competences, List<User> employees, Spread spread,
                                                double weekShare) {
        List<CompetenceLoad> competenceLoads = new ArrayList<>();
        for (Competence competence : competences) {
            double available = 0;
            for (User employee : employees) {
                if (employee.getRole() == Role.EMPLOYEE && employee.getCompetences().contains(competence)) {
                    available += employee.getWeeklyHours() * weekShare;
                }
            }
            competenceLoads.add(new CompetenceLoad(competence,
                    spread.demandByCompetence().getOrDefault(competence.getId(), 0.0), available));
        }
        return competenceLoads;
    }

    /**
     * Step 6: the week's tasks that need a competence but have nobody assigned, nobody who has it,
     * or only people who have it and are over capacity, each with who could help.
     * The employees on the page have their competences loaded; the assignees from the query don't.
     */
    private List<TaskWarning> taskWarnings(Spread spread, WeekWork work, List<User> employees,
                                           Map<Integer, EmployeeLoad> employeeLoads, List<Competence> competences) {
        Map<Integer, User> employeeById = new HashMap<>();
        for (User employee : employees) {
            employeeById.put(employee.getId(), employee);
        }
        Map<Integer, Competence> competenceById = new HashMap<>();
        for (Competence competence : competences) {
            competenceById.put(competence.getId(), competence);
        }
        List<TaskWarning> taskWarnings = new ArrayList<>();
        for (Task task : spread.tasksNeedingCompetence()) {
            List<User> people = work.assignees().getOrDefault(task.getId(), List.of());
            TaskWarning.Reason reason = reasonToWarn(task, people, employeeById, employeeLoads);
            Competence competence = competenceById.get(task.getCompetenceId());
            if (reason != null && competence != null) {
                taskWarnings.add(new TaskWarning(task, competence, reason,
                        suggestHelpers(task, people, employees, employeeLoads)));
            }
        }
        return taskWarnings;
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
    private TaskWarning.Reason reasonToWarn(Task task, List<User> people,
                                            Map<Integer, User> employeeById,
                                            Map<Integer, EmployeeLoad> employeeLoads) {
        if (people.isEmpty()) {
            return TaskWarning.Reason.NOBODY_ASSIGNED;
        }
        boolean anyoneQualified = false;
        for (User person : people) {
            User withCompetences = employeeById.getOrDefault(person.getId(), person);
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
    private List<EmployeeLoad> suggestHelpers(Task task, List<User> people, List<User> employees,
                                              Map<Integer, EmployeeLoad> employeeLoads) {
        List<Integer> onTask = new ArrayList<>();
        for (User person : people) {
            onTask.add(person.getId());
        }
        List<EmployeeLoad> helpers = new ArrayList<>();
        for (User employee : employees) {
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