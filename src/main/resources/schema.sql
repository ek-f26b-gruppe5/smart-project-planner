CREATE TABLE IF NOT EXISTS app_user (
                                        id            INT AUTO_INCREMENT PRIMARY KEY,
                                        name          VARCHAR(100) NOT NULL,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL DEFAULT 'EMPLOYEE',
    CONSTRAINT chk_app_user_role CHECK (role IN ('MANAGER', 'EMPLOYEE'))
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

CREATE TABLE IF NOT EXISTS task (
                                    id             INT AUTO_INCREMENT PRIMARY KEY,
                                    sub_project_id INT           NOT NULL,
                                    parent_task_id INT,
                                    name           VARCHAR(100)  NOT NULL,
    description    VARCHAR(1000),
    hours          INT           NOT NULL DEFAULT 0,
    deadline       DATE          NOT NULL,
    status         VARCHAR(30)   NOT NULL DEFAULT 'NOT_STARTED',
    CONSTRAINT fk_task_sub_project FOREIGN KEY (sub_project_id) REFERENCES sub_project (id) ON DELETE CASCADE,
    CONSTRAINT fk_task_parent      FOREIGN KEY (parent_task_id) REFERENCES task (id) ON DELETE CASCADE,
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