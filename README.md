# Smart Project Planner

A web application for planning projects and calculating the resources they need, built for Alpha Solutions as the 2nd-semester exam project (Datamatiker, F26) by group 5.

A project manager breaks a project into subprojects, tasks and subtasks, gives each task estimated hours and a deadline, and assigns employees. The application then calculates:
- the total hours on every level;
- the hours per working day needed to meet each deadline;
- each employee's and each competence's workload per week, with warnings when someone is overbooked or lacks a required competence.

**Live application:** [https://smart-project-planner-gruppe5.azurewebsites.net](https://smart-project-planner-gruppe5-fjg8cchyasdse4ek.swedencentral-01.azurewebsites.net/)
(Azure Free tier: the first request after a quiet period can take 30–60 seconds while the app starts.)

## Features

| Area | What a user can do |
|---|---|
| Projects | Create, edit and delete projects, subprojects, tasks and subtasks (managers) |
| Estimates | Hours per task; tasks with subtasks show the sum of their subtasks |
| Deadlines | Hours per working day until each deadline; overdue work is shown in red |
| Dashboard | Each project with its hours, hours per day and how much is done |
| Employees | Create, edit and delete employees, with competences and weekly hours (managers) |
| Assignments | Assign employees to tasks; a warning when an assignee lacks the task's competence |
| Workload | The week's workload per employee and per competence (managers); "Min uge" for employees |
| Access | Login with BCrypt passwords; managers see their own projects, employees the projects they work in |

## Tech stack

| Technology | Version |
|---|---|
| Java | 21 |
| Spring Boot (Web MVC, JDBC, Thymeleaf) | 4.2.0 |
| Spring Security Crypto (BCrypt only, no Spring Security filters) | managed by Spring Boot |
| MySQL | 8 (Azure Database for MySQL Flexible Server in production) |
| H2 | in-memory database for the tests, managed by Spring Boot |
| JUnit 5, Mockito, MockMvc | managed by Spring Boot |
| JaCoCo | 0.8.14 |
| Maven (wrapper) | 3.10.3 |
| GitHub Actions, Qodana | CI on every pull request, CD to Azure on every push to `main` |
| Azure App Service | Linux, Java 21 SE |

## Prerequisites

- JDK 21
- MySQL 8 running locally on port 3306
- The environment variable `DEV_PASSWORD` set to your local MySQL password. Optionally `DEV_USERNAME` (default `root`) and `DEV_DATABASE_URL`.

## Run locally

1. Set the password once, then restart IntelliJ so it picks it up:
   ```powershell
   setx DEV_PASSWORD "your-mysql-password"
   ```
2. Run `SmartProjectPlannerApplication`, or `.\mvnw spring-boot:run`.
3. Open http://localhost:8080.

The `dev` profile is the default. It creates the database `smartprojectplanner` if it's missing, runs `schema.sql` and loads the demo data in `data-dev.sql`.

**Demo logins (local only):**

| Role | E-mail | Password |
|---|---|---|
| Manager | `manager@spp.dk` | `password` |
| Employee | `employee@spp.dk` (or `anna@`, `bo@`, `henrik@`, `line@`, `tobias@`, `sara@`, `malik@spp.dk`) | `password` |

These users exist only in the dev database. `data-dev.sql` never runs in production, because its password hash is public in this repository.

## Tests

```powershell
.\mvnw clean verify
```

- The tests need no database: they run against H2 in memory, with the schema from `src/test/resources/h2init.sql` (a copy of `schema.sql`; change both when a table changes).
- The coverage report is written to `target/site/jacoco/index.html`.
- Test types: unit tests with Mockito for the services, `@WebMvcTest` for the controllers, `@JdbcTest` on H2 for the repositories, and `ProjectFlowAcceptanceTest`, which walks user stories through the whole application.

## Profiles and configuration

| Profile | Used | Database | Credentials | Schema |
|---|---|---|---|---|
| `dev` | locally (default) | local MySQL | `DEV_PASSWORD` | `schema.sql` + `data-dev.sql` on every start |
| `prod` | Azure (`SPRING_PROFILES_ACTIVE=prod`) | Azure MySQL | App settings `PROD_DATABASE_URL`, `PROD_USERNAME`, `PROD_PASSWORD` | run by hand, never by the app |
| `test` | the tests | H2 in memory | none | `h2init.sql` |

No password is ever committed: locally it's an environment variable, on Azure an App setting, in GitHub a secret.

## Deployment

- **CI** (`.github/workflows/ci.yaml`): build, all tests and Qodana on every pull request to `develop` and `main`.
- **CD** (`.github/workflows/main_smart-project-planner-gruppe5.yml`): every push to `main` builds the jar and deploys it to the Azure Web App, logging in with OIDC (no stored password).
- **Releases:** `develop` is merged into `main` at the end of a sprint.
- **Database changes in production:** the app never runs SQL scripts there. Run `schema.sql` by hand in MySQL Workbench, then the migration in `src/main/resources/db/` for columns added to existing tables.

## Project structure

```
src/main/java/dk/ek/smartprojectplanner
├── config/       login interceptor, BCrypt, clock
├── controller/   requests and pages
├── service/      business rules and calculations
├── repository/   SQL with JdbcTemplate
├── model/        domain classes and what repositories return
│   └── view/     data that exists only for the pages
└── exception/    custom exceptions and the global error handler
src/main/resources
├── templates/    Thymeleaf pages
├── static/css/   styles
├── schema.sql, data-dev.sql
└── db/           production migrations
docs/diagrams     domain model, ER, class and activity diagrams
```

## Contributing

See [CONTRIBUTE.md](CONTRIBUTE.md) for the workflow, branches, coding guidelines and the Definition of Done.
