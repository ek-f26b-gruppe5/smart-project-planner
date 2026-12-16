## ER-diagram

Svarer til `src/main/resources/schema.sql` (og kopien i `src/test/resources/h2init.sql`).

```mermaid
erDiagram
    app_user ||--o{ project : "leder"
    project ||--o{ sub_project : "består af"
    sub_project ||--o{ task : "indeholder"
    task |o--o{ task : "har delopgaver"
    competence |o--o{ task : "kræves af"
    task ||--o{ task_user : "tildelt"
    app_user ||--o{ task_user : "arbejder på"
    app_user ||--o{ employee_competence : "har"
    competence ||--o{ employee_competence : "haves af"

    app_user {
        INT id PK
        VARCHAR(100) name
        VARCHAR(255) email UK
        VARCHAR(100) password_hash
        VARCHAR(20) role
        INT weekly_hours "standard 37"
    }
    project {
        INT id PK
        INT manager_id FK
        VARCHAR(100) name
        VARCHAR(1000) description "nullable"
        DATE start_date
        DATE deadline
    }
    sub_project {
        INT id PK
        INT project_id FK
        VARCHAR(100) name
        VARCHAR(30) status
        DATE start_date
        DATE deadline
    }
    task {
        INT id PK
        INT sub_project_id FK
        INT parent_task_id FK "nullable"
        VARCHAR(100) name
        VARCHAR(1000) description "nullable"
        INT hours
        DATE deadline
        VARCHAR(30) status
        INT competence_id FK "nullable"
    }
    competence {
        INT id PK
        VARCHAR(100) name UK
    }
    task_user {
        INT task_id PK, FK
        INT user_id PK, FK
    }
    employee_competence {
        INT user_id PK, FK
        INT competence_id PK, FK
    }
```

Opgaver og delopgaver ligger i samme tabel: `parent_task_id` er `NULL` for en opgave og peger på opgaven for en delopgave.

`task_user` og `employee_competence` er koblingstabeller for mange-til-mange-relationer: en opgave kan have flere medarbejdere og en medarbejder flere opgaver (US13), og en medarbejder kan have flere kompetencer og en kompetence flere medarbejdere (US14). Deres primærnøgle er de to fremmednøgler sammen, så den samme kobling ikke kan stå to gange. De har derfor ingen automatisk genereret id.

### Fremmednøgler

| Fremmednøgle | Peger på | Når forælderen slettes |
|---|---|---|
| `project.manager_id` | `app_user.id` | Afvises, så længe brugeren har projekter |
| `sub_project.project_id` | `project.id` | Delprojekterne slettes også |
| `task.sub_project_id` | `sub_project.id` | Opgaverne slettes også |
| `task.parent_task_id` | `task.id` | Delopgaverne slettes også |
| `task.competence_id` | `competence.id` | Opgaven beholdes; kravet fjernes (`SET NULL`) |
| `task_user.task_id` | `task.id` | Tildelingerne slettes også |
| `task_user.user_id` | `app_user.id` | Tildelingerne slettes også; opgaven beholdes |
| `employee_competence.user_id` | `app_user.id` | Kompetencerne fjernes fra medarbejderen |
| `employee_competence.competence_id` | `competence.id` | Kompetencen fjernes fra medarbejderne |

### Øvrige regler i databasen

| Tabel | Regel |
|---|---|
| `app_user` | `email` er unik, `role` er `MANAGER` eller `EMPLOYEE`, og `weekly_hours` ligger mellem 0 og 60 |
| `project`, `sub_project` | `deadline` må ikke ligge før `start_date` |
| `sub_project`, `task` | `status` er `NOT_STARTED`, `IN_PROGRESS` eller `DONE` |
| `task` | `hours` må ikke være negativ |
| `competence` | `name` er unik; listen er fast og vedligeholdes i `schema.sql` |
