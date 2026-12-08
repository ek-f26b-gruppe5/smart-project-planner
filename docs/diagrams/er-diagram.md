## ER-diagram

```mermaid
erDiagram
    app_user ||--o{ project : "manages"
    project ||--o{ sub_project : "consists of"
    sub_project ||--o{ task : "contains"
    task |o--o{ task : "has subtasks"

    app_user {
        INT id PK
        VARCHAR(100) name
        VARCHAR(255) email UK
        VARCHAR(100) password_hash
        VARCHAR(20) role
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
    }
```

Opgaver og delopgaver ligger i samme tabel: `parent_task_id` er `NULL` for en opgave og peger på opgaven for en delopgave.

### Fremmednøgler

| Fremmednøgle | Peger på | Når forælderen slettes |
|---|---|---|
| `project.manager_id` | `app_user.id` | Afvises, så længe brugeren har projekter |
| `sub_project.project_id` | `project.id` | Delprojekterne slettes også |
| `task.sub_project_id` | `sub_project.id` | Opgaverne slettes også |
| `task.parent_task_id` | `task.id` | Delopgaverne slettes også |

### Øvrige regler i databasen

| Tabel | Regel |
|---|---|
| `app_user` | `email` er unik, og `role` er `MANAGER` eller `EMPLOYEE` |
| `project`, `sub_project` | `deadline` må ikke ligge før `start_date` |
| `sub_project`, `task` | `status` er `NOT_STARTED`, `IN_PROGRESS` eller `DONE` |
| `task` | `hours` må ikke være negativ |
