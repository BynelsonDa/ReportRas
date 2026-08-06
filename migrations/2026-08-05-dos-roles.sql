-- Ejecutar en producción antes de desplegar el enum UserRole de dos valores.
BEGIN;

-- Hibernate no actualiza el CHECK de enums en bases existentes. Su nombre puede
-- variar, por eso se localizan todos los CHECK de users que mencionen role.
DO $$
DECLARE
    nombre_constraint text;
BEGIN
    FOR nombre_constraint IN
        SELECT con.conname
          FROM pg_constraint con
          JOIN pg_class rel ON rel.oid = con.conrelid
          JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
         WHERE rel.relname = 'users'
           AND nsp.nspname = current_schema()
           AND con.contype = 'c'
           AND pg_get_constraintdef(con.oid) ILIKE '%role%'
    LOOP
        EXECUTE format('ALTER TABLE users DROP CONSTRAINT %I', nombre_constraint);
    END LOOP;
END $$;

UPDATE users
SET role = 'QA'
WHERE role IN ('QA_LEAD', 'QA_ANALYST', 'VIEWER');

ALTER TABLE users
  ADD CONSTRAINT users_role_check
  CHECK (role IN ('INFRA', 'QA'));

COMMIT;

-- Verificación esperada: únicamente INFRA y QA.
SELECT role, COUNT(*) FROM users GROUP BY role ORDER BY role;
