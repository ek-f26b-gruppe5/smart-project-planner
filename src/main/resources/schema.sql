CREATE TABLE IF NOT EXISTS app_user (
                                        id            INT AUTO_INCREMENT PRIMARY KEY,
                                        name          VARCHAR(100) NOT NULL,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL DEFAULT 'EMPLOYEE',
    -- US16: hours per week the user can work (capacity). 0 = unavailable, e.g. on holiday. Only used for employees
    weekly_hours  INT          NOT NULL DEFAULT 37,
    CONSTRAINT chk_app_user_role CHECK (role IN ('MANAGER', 'EMPLOYEE')),
    CONSTRAINT chk_app_user_weekly_hours CHECK (weekly_hours BETWEEN 0 AND 60)
    );
CREATE TABLE IF NOT EXISTS project (
                                       id          INT AUTO_INCREMENT PRIMARY KEY,
                                       manager_id  INT           NOT NULL,
                                       name        VARCHAR(100)  NOT NULL,
    description VARCHAR(1000),
    start_date  DATE          NOT NULL,
    deadline    DATE          NOT NULL,
    CONSTRAINT fk_project_manager FOREIGN KEY (manager_id) REFERENCES app_user (id),
    CONSTRAINT chk_project_dates  CHECK (deadline >= start_date)
    );
CREATE TABLE IF NOT EXISTS sub_project (
                                           id         INT AUTO_INCREMENT PRIMARY KEY,
                                           project_id INT          NOT NULL,
                                           name       VARCHAR(100) NOT NULL,
    status     VARCHAR(30)  NOT NULL DEFAULT 'NOT_STARTED',
    start_date DATE         NOT NULL,
    deadline   DATE         NOT NULL,
    CONSTRAINT fk_sub_project_project FOREIGN KEY (project_id) REFERENCES project (id) ON DELETE CASCADE,
    CONSTRAINT chk_sub_project_dates  CHECK (deadline >= start_date),
    CONSTRAINT chk_sub_project_status CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'DONE'))
    );

-- The shared list of competences (US14). It is fixed: new competences are added here, not in the app (decision log).
-- Created before task, because a task can require a competence (US15)
CREATE TABLE IF NOT EXISTS competence (
                                          id   INT AUTO_INCREMENT PRIMARY KEY,
                                          name VARCHAR(100) NOT NULL,
    CONSTRAINT uq_competence_name UNIQUE (name)
    );

CREATE TABLE IF NOT EXISTS task (
                                    id             INT AUTO_INCREMENT PRIMARY KEY,
                                    sub_project_id INT           NOT NULL,
                                    parent_task_id INT,
                                    name           VARCHAR(100)  NOT NULL,
    description    VARCHAR(1000),
    hours          INT           NOT NULL DEFAULT 0,
    deadline       DATE          NOT NULL,
    status         VARCHAR(30)   NOT NULL DEFAULT 'NOT_STARTED',
    competence_id  INT,
    CONSTRAINT fk_task_sub_project FOREIGN KEY (sub_project_id) REFERENCES sub_project (id) ON DELETE CASCADE,
    CONSTRAINT fk_task_parent      FOREIGN KEY (parent_task_id) REFERENCES task (id) ON DELETE CASCADE,
    -- US15: the competence the task requires (NULL = none). Removing it from the list keeps the task
    CONSTRAINT fk_task_competence  FOREIGN KEY (competence_id) REFERENCES competence (id) ON DELETE SET NULL,
    CONSTRAINT chk_task_hours      CHECK (hours >= 0),
    CONSTRAINT chk_task_status     CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'DONE'))
    );

-- Which employees are assigned to which tasks (US13); a task can have several, an employee several tasks
CREATE TABLE IF NOT EXISTS task_user (
                                         task_id INT NOT NULL,
                                         user_id INT NOT NULL,
                                         CONSTRAINT pk_task_user      PRIMARY KEY (task_id, user_id),
    CONSTRAINT fk_task_user_task FOREIGN KEY (task_id) REFERENCES task (id) ON DELETE CASCADE,
    CONSTRAINT fk_task_user_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
    );

-- Which employees have which competences (US14). An employee can have several, and a competence several employees
CREATE TABLE IF NOT EXISTS employee_competence (
                                                   user_id       INT NOT NULL,
                                                   competence_id INT NOT NULL,
                                                   CONSTRAINT pk_employee_competence            PRIMARY KEY (user_id, competence_id),
    CONSTRAINT fk_employee_competence_user       FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_employee_competence_competence FOREIGN KEY (competence_id) REFERENCES competence (id) ON DELETE CASCADE
    );

-- The list itself, from the case (Alpha Solutions, iteration 2). Fixed ids, so other data can refer to them.
-- INSERT IGNORE skips rows that are already there, so the script can run again
INSERT IGNORE INTO competence (id, name) VALUES
    (1, 'Projektledelse'),
    (2, 'UX-design'),
    (3, 'Frontend'),
    (4, 'Integration'),
    (5, 'Test');