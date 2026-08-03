-- =============================================================================
-- Migración: rol INFRA (2026-08-03)
-- =============================================================================
-- CORRER ESTO UNA VEZ contra la base PostgreSQL de producción. No hay
-- Flyway/Liquibase en el proyecto, así que NO se ejecuta solo: es un paso manual
-- de despliegue.
--
-- Cuándo correrlo:
--   El plan pide correrlo INMEDIATAMENTE DESPUÉS de que el backend nuevo esté
--   arriba (ver "Orden de despliegue"). Pero el script es seguro en los dos
--   momentos: no depende del código desplegado, solo toca el constraint y una
--   fila. Correrlo con la versión nueva ya en línea —que es lo que pasa cuando
--   Render auto-despliega al mergear— está bien; lo único que hay entre medio es
--   la ventana descrita abajo. Lo que NO conviene es correrlo mucho antes del
--   despliegue: con el backend viejo en línea, un `admin` con rol INFRA hace
--   reventar su propio login en `UserRole.valueOf("INFRA")`.
--
-- Por qué es obligatorio:
--   Hibernate 6 genera un CHECK constraint para los enums @Enumerated(STRING):
--   check (role in ('QA_LEAD','QA_ANALYST','VIEWER')). `ddl-auto: update` NO
--   altera ese constraint en una base existente, así que sin este script el
--   UPDATE de abajo —y cualquier alta de un usuario INFRA desde el panel—
--   falla con violación de integridad.
--
-- Cómo se ve si te lo saltás:
--   Crear un usuario INFRA desde la pestaña Usuarios NO devuelve un 400 limpio.
--   Vuelve como 500 con el mensaje
--     "Error interno: ... violates check constraint "users_role_check" ..."
--   renderizado tal cual en el panel. Si ves eso, faltó correr este script.
--
-- En una base de desarrollo que se pueda recrear no hace falta: la entidad ya
-- declara INFRA y Hibernate genera el constraint correcto desde cero.
-- =============================================================================

-- Verificación previa (correr a mano antes del BEGIN):
--   SELECT current_schema();
--     -- El bloque de abajo filtra por nsp.nspname = current_schema(), o sea que
--     -- asume que el search_path de esta sesión de psql apunta al mismo esquema
--     -- que usa la app. Si esto no dice el esquema esperado (normalmente
--     -- `public`), el DO no encuentra el constraint, no dropea nada, y el ADD
--     -- CONSTRAINT falla o —peor— toca otra tabla `users`. Corregilo con
--     -- SET search_path TO <esquema>; antes de seguir.
--
--   SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint
--    WHERE conrelid = 'users'::regclass AND contype = 'c';
--     -- Deja registro de cómo estaba el constraint antes de tocarlo.

BEGIN;

-- 1) Sacar TODOS los CHECK viejos que mencionen `role`. El nombre lo autogenera
--    Hibernate, así que se los busca por catálogo en vez de asumirlos. Se
--    recorren en bucle y no con LIMIT 1 porque si hubiera dos, dropear uno solo
--    haría fallar el ADD CONSTRAINT de abajo por nombre duplicado y la
--    transacción entera se iría al piso. Si no existe ninguno, no hace nada.
DO $$
DECLARE
    nombre_constraint text;
BEGIN
    FOR nombre_constraint IN
        SELECT con.conname
          FROM pg_constraint con
          JOIN pg_class     rel ON rel.oid = con.conrelid
          JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
         WHERE rel.relname = 'users'
           AND nsp.nspname = current_schema()
           AND con.contype = 'c'
           AND pg_get_constraintdef(con.oid) ILIKE '%role%'
    LOOP
        EXECUTE format('ALTER TABLE users DROP CONSTRAINT %I', nombre_constraint);
    END LOOP;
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
