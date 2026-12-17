INSERT
IGNORE INTO app_user (id, name, email, password_hash, role) VALUES
    (1, 'Manager',  'manager@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'MANAGER'),
    (2, 'Employee', 'employee@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE');

-- Demo data, so a fresh dev database has something to click through.
-- Runs on every start, and INSERT IGNORE skips rows that are already there.
-- The ids start at 100, so they don't collide with rows you create by hand (those start at 1).

-- Two more employees (same password as the users above), so tasks can have several assignees
INSERT IGNORE INTO app_user (id, name, email, password_hash, role) VALUES
    (100, 'Anna Andersen', 'anna@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE'),
    (101, 'Bo Berg',       'bo@spp.dk',   '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE');

INSERT IGNORE INTO project (id, manager_id, name, description, start_date, deadline) VALUES
    (100, 1, 'Demo: Ny webshop', 'Redesign af kundens webshop med ny checkout', '2027-01-04', '2027-03-26');

INSERT IGNORE INTO sub_project (id, project_id, name, status, start_date, deadline) VALUES
    (100, 100, 'Design og prototype',   'IN_PROGRESS', '2027-01-04', '2027-01-29'),
    (101, 100, 'Udvikling af checkout', 'NOT_STARTED', '2027-02-01', '2027-03-19');

-- A task with two subtasks, a task without, and a task in the second subproject.
-- US15 required competence (ids: 1 Projektledelse, 2 UX-design, 3 Frontend, 4 Integration, 5 Test):
-- "Skitser af checkout-flow" needs UX-design, which Employee lacks, and "Skitse af betaling" needs Frontend,
-- which Bo lacks, so both show the warning. "Byg kurven" needs Integration, which Bo has, so no warning
INSERT IGNORE INTO task (id, sub_project_id, parent_task_id, name, description, hours, deadline, competence_id) VALUES
    (100, 100, NULL, 'Skitser af checkout-flow', NULL, 16, '2027-01-15', 2),
    (101, 100, 100,  'Skitse af kurven',         NULL,  6, '2027-01-12', NULL),
    (102, 100, 100,  'Skitse af betaling',       NULL, 10, '2027-01-15', 3),
    (103, 100, NULL, 'Brugertest af prototype',  NULL,  8, '2027-01-29', 5),
    (104, 101, NULL, 'Byg kurven',               NULL, 24, '2027-02-26', 4);

-- US13: assignees on tasks and subtasks. "Brugertest af prototype" has nobody, to show the dash
INSERT IGNORE INTO task_user (task_id, user_id) VALUES
    (100, 2),
    (101, 100),
    (102, 2),
    (102, 101),
    (104, 101);

-- US14: the employees from the case (Alpha Solutions, iteration 2), with the competences from the report's figure.
-- Same password as the users above. Ids from 102, after Anna and Bo
-- US16: everyone gets the default 37 hours a week, except Line, who works part-time (20)
INSERT IGNORE INTO app_user (id, name, email, password_hash, role, weekly_hours) VALUES
    (102, 'Henrik', 'henrik@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE', 37),
    (103, 'Line',   'line@spp.dk',   '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE', 20),
    (104, 'Tobias', 'tobias@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE', 37),
    (105, 'Sara',   'sara@spp.dk',   '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE', 37),
    (106, 'Malik',  'malik@spp.dk',  '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE', 37);

-- Competence ids: 1 Projektledelse, 2 UX-design, 3 Frontend, 4 Integration, 5 Test (seeded in schema.sql).
-- Employee, Anna and Bo get one each, so every demo employee shows something
INSERT IGNORE INTO employee_competence (user_id, competence_id) VALUES
    (102, 1),
    (103, 2),
    (103, 3),
    (104, 3),
    (104, 5),
    (105, 4),
    (106, 5),
    (2, 3),
    (100, 2),
    (101, 4);
-- US16: a demo project that always lies around today, so the dashboard's workload has something to show:
-- Tobias and Line are over capacity this week, and UX-design is short. "Kræver handling" lists all four
-- tasks with a competence: the bug fix and the design system (their qualified people are overloaded),
-- the payment integration (nobody assigned) and the user test (Malik doesn't have UX-design). The dates are set relative to
-- today (CURDATE()), and the UPDATEs move them again on every start, so the demo never goes stale.
-- Only the demo rows (ids 200–202) are moved; anything you create by hand is left alone.
INSERT IGNORE INTO project (id, manager_id, name, description, start_date, deadline) VALUES
    (200, 1, 'Demo: Ny kundeportal', 'Viser arbejdsbelastning i denne uge (US16)',
     DATE_SUB(CURDATE(), INTERVAL 14 DAY), DATE_ADD(CURDATE(), INTERVAL 42 DAY));

INSERT IGNORE INTO sub_project (id, project_id, name, status, start_date, deadline) VALUES
    (200, 200, 'Lancering', 'IN_PROGRESS', DATE_SUB(CURDATE(), INTERVAL 7 DAY), DATE_ADD(CURDATE(), INTERVAL 28 DAY));

-- Competence ids: 2 UX-design, 3 Frontend, 4 Integration, 5 Test
INSERT IGNORE INTO task (id, sub_project_id, parent_task_id, name, description, hours, deadline, competence_id) VALUES
    (200, 200, NULL, 'Akut fejlretning i checkout', NULL,  45, DATE_ADD(CURDATE(), INTERVAL 4 DAY), 3),
    (201, 200, NULL, 'Nyt designsystem',            NULL, 100, DATE_ADD(CURDATE(), INTERVAL 6 DAY), 2),
    (202, 200, NULL, 'Testplan for lancering',      NULL,  12, DATE_ADD(CURDATE(), INTERVAL 10 DAY), 5),
    (203, 200, NULL, 'Betalingsintegration',        NULL,  16, DATE_ADD(CURDATE(), INTERVAL 5 DAY), 4),
    (204, 200, NULL, 'Brugertest af kundeportal',   NULL,   8, DATE_ADD(CURDATE(), INTERVAL 8 DAY), 2);

-- Tobias (Frontend, Test) on the bug fix, Line (UX-design, Frontend, 20 hours a week) on the design system,
-- Malik (Test) on the test plan and the user test. Nobody on the payment integration
INSERT IGNORE INTO task_user (task_id, user_id) VALUES
    (200, 104),
    (201, 103),
    (202, 106),
    (204, 106);

UPDATE project SET start_date = DATE_SUB(CURDATE(), INTERVAL 14 DAY), deadline = DATE_ADD(CURDATE(), INTERVAL 42 DAY)
WHERE id = 200;
UPDATE sub_project SET start_date = DATE_SUB(CURDATE(), INTERVAL 7 DAY), deadline = DATE_ADD(CURDATE(), INTERVAL 28 DAY)
WHERE id = 200;
UPDATE task SET deadline = DATE_ADD(CURDATE(), INTERVAL 4 DAY) WHERE id = 200;
UPDATE task SET deadline = DATE_ADD(CURDATE(), INTERVAL 6 DAY) WHERE id = 201;
UPDATE task SET deadline = DATE_ADD(CURDATE(), INTERVAL 10 DAY) WHERE id = 202;
UPDATE task SET deadline = DATE_ADD(CURDATE(), INTERVAL 5 DAY) WHERE id = 203;
UPDATE task SET deadline = DATE_ADD(CURDATE(), INTERVAL 8 DAY) WHERE id = 204;

-- The list itself, from the case (Alpha Solutions, iteration 2). Fixed ids, so other data can refer to them.
-- INSERT IGNORE skips rows that are already there, so the script can run again
INSERT IGNORE INTO competence (id, name) VALUES
    (1, 'Projektledelse'),
    (2, 'UX-design'),
    (3, 'Frontend'),
    (4, 'Integration'),
    (5, 'Test');