-- Ejecutar antes de desplegar el backend que emite los nuevos tipos de notificación.
-- Hibernate crea columnas faltantes, pero no garantiza actualizar a tiempo el CHECK
-- del enum; este script también conserva destinos para notificaciones ya existentes.
BEGIN;

ALTER TABLE notifications
  ADD COLUMN IF NOT EXISTS schedule_id BIGINT REFERENCES execution_schedules(id);
ALTER TABLE notifications
  ADD COLUMN IF NOT EXISTS target_date DATE;

-- Hibernate tampoco actualiza el CHECK de un enum en una tabla existente.
DO $$
DECLARE
    nombre_constraint text;
BEGIN
    FOR nombre_constraint IN
        SELECT con.conname
          FROM pg_constraint con
          JOIN pg_class rel ON rel.oid = con.conrelid
          JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
         WHERE rel.relname = 'notifications'
           AND nsp.nspname = current_schema()
           AND con.contype = 'c'
           AND pg_get_constraintdef(con.oid) ILIKE '%type%'
    LOOP
        EXECUTE format('ALTER TABLE notifications DROP CONSTRAINT %I', nombre_constraint);
    END LOOP;
END $$;

ALTER TABLE notifications
  ADD CONSTRAINT notifications_type_check
  CHECK (type IN (
    'EXECUTION_ASSIGNED', 'EXECUTION_UPDATED', 'EXECUTION_REMOVED',
    'EXECUTION_CANCELLED', 'EXECUTION_REACTIVATED',
    'EXECUTION_DUE_TODAY', 'EXECUTION_OVERDUE'
  ));

UPDATE notifications n
SET schedule_id = o.schedule_id,
    target_date = o.due_date
FROM execution_occurrences o
WHERE n.occurrence_id = o.id
  AND (n.schedule_id IS NULL OR n.target_date IS NULL);

COMMIT;
