-- Documentación de las tablas del módulo Ejecución (calendario + notificaciones).
-- Las crea Hibernate vía ddl-auto: update; este archivo no se ejecuta, es solo
-- el registro de qué se agregó (misma convención que el resto de migrations/).

CREATE TABLE execution_schedules (
    id               BIGSERIAL PRIMARY KEY,
    project_id       BIGINT NOT NULL REFERENCES projects(id),
    module_id        BIGINT REFERENCES qa_modules(id),
    assigned_to      BIGINT NOT NULL REFERENCES users(id),
    title            VARCHAR(150) NOT NULL,
    notes            VARCHAR(500),
    recurrence_type  VARCHAR(30) NOT NULL,
    day_of_month     INT,
    interval_days    INT,
    start_date       DATE NOT NULL,
    end_date         DATE,
    active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_by       BIGINT REFERENCES users(id),
    created_at       TIMESTAMP,
    updated_at       TIMESTAMP
);

CREATE TABLE execution_schedule_weekdays (
    schedule_id BIGINT NOT NULL REFERENCES execution_schedules(id),
    weekday     VARCHAR(15) NOT NULL
);

CREATE TABLE execution_occurrences (
    id                  BIGSERIAL PRIMARY KEY,
    schedule_id         BIGINT NOT NULL REFERENCES execution_schedules(id),
    due_date            DATE NOT NULL,
    project_id          BIGINT NOT NULL REFERENCES projects(id),
    module_id           BIGINT REFERENCES qa_modules(id),
    assigned_to         BIGINT NOT NULL REFERENCES users(id),
    status              VARCHAR(20) NOT NULL,
    fulfilled_by_run_id BIGINT REFERENCES test_runs(id),
    fulfilled_at        TIMESTAMP,
    notified_due_at     TIMESTAMP,
    notified_overdue_at TIMESTAMP,
    CONSTRAINT uk_occurrence_schedule_date UNIQUE (schedule_id, due_date)
);

CREATE TABLE notifications (
    id            BIGSERIAL PRIMARY KEY,
    recipient_id  BIGINT NOT NULL REFERENCES users(id),
    type          VARCHAR(30) NOT NULL,
    title         VARCHAR(150) NOT NULL,
    message       VARCHAR(500) NOT NULL,
    occurrence_id BIGINT REFERENCES execution_occurrences(id),
    read          BOOLEAN NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMP
);
