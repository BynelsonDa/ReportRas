-- =============================================================================
-- Migración: rol INFRA (2026-08-03)
-- =============================================================================
-- CORRER ESTO UNA VEZ contra la base PostgreSQL de producción ANTES de desplegar
-- el rol INFRA. No hay Flyway/Liquibase en el proyecto, así que NO se ejecuta
-- solo: es un paso manual de despliegue.
--
-- Por qué es obligatorio:
--   Hibernate 6 genera un CHECK constraint para los enums @Enumerated(STRING):
--   check (role in ('QA_LEAD','QA_ANALYST','VIEWER')). `ddl-auto: update` NO
--   altera ese constraint en una base existente, así que sin este script el
--   UPDATE de abajo —y cualquier alta de un usuario INFRA desde el panel—
--   falla con violación de integridad.
--
-- En una base de desarrollo que se pueda recrear no hace falta: la entidad ya
-- declara INFRA y Hibernate genera el constraint correcto desde cero.
-- =============================================================================

BEGIN;

-- 1) Sacar el CHECK viejo de `role`. El nombre lo autogenera Hibernate, así que
--    se lo busca por catálogo en vez de asumirlo. Si no existe, no hace nada.
DO $$
DECLARE
    nombre_constraint text;
BEGIN
    SELECT con.conname INTO nombre_constraint
      FROM pg_constraint con
      JOIN pg_class     rel ON rel.oid = con.conrelid
      JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
     WHERE rel.relname = 'users'
       AND nsp.nspname = current_schema()
       AND con.contype = 'c'
       AND pg_get_constraintdef(con.oid) ILIKE '%role%'
     LIMIT 1;

    IF nombre_constraint IS NOT NULL THEN
        EXECUTE format('ALTER TABLE users DROP CONSTRAINT %I', nombre_constraint);
    END IF;
END $$;

-- 2) Recrearlo con INFRA incluido, y con nombre fijo para que la próxima vez
--    no haya que adivinarlo.
ALTER TABLE users
  ADD CONSTRAINT users_role_check
  CHECK (role IN ('INFRA', 'QA_LEAD', 'QA_ANALYST', 'VIEWER'));

-- 3) Promover al administrador existente. Es el usuario que siembra
--    DataInitializer en el primer arranque.
UPDATE users SET role = 'INFRA' WHERE username = 'admin';

COMMIT;

-- Verificación posterior obligatoria:
--   SELECT username, role, active FROM users WHERE username = 'admin';
--     -- role debe decir INFRA y active debe ser true
--
--   SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint
--    WHERE conrelid = 'users'::regclass AND contype = 'c';
--     -- debe listar users_role_check incluyendo 'INFRA'
