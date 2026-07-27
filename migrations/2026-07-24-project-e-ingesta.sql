-- =============================================================================
-- Migración: tabla Project + ingesta de corridas (2026-07-24)
-- =============================================================================
-- CORRER ESTO UNA VEZ contra la base PostgreSQL de producción ANTES de desplegar
-- la funcionalidad de ingesta. No hay Flyway/Liquibase en el proyecto, así que
-- NO se ejecuta solo: es un paso manual de despliegue.
--
-- Por qué es obligatorio:
--   `ddl-auto: update` crea las columnas/tablas nuevas, pero NO relaja el
--   NOT NULL que la columna `project_type` ya tiene en una base existente.
--   La ingesta (`IngestService.resolveModule`) crea módulos SIN `project_type`
--   (ahora el dueño es `project`). Sin este ALTER, el primer `POST /api/runs` o
--   `POST /api/sync/modules` contra un proyecto existente falla con violación de
--   integridad al insertar el módulo.
--
-- En una base de desarrollo que se pueda recrear, basta con borrarla y dejar que
-- Hibernate la genere desde cero (la entidad ya define `project_type` nullable);
-- en ese caso NO hace falta este script.
-- =============================================================================

BEGIN;

-- 1) La columna legado deja de ser obligatoria (el dueño real es `project`).
ALTER TABLE qa_modules ALTER COLUMN project_type DROP NOT NULL;

-- 2) Sembrar los dos proyectos que antes eran el enum. La repo_url real se
--    corrige la primera vez que RunQA sincronice (o a mano); el marcador
--    PENDIENTE-* solo evita chocar con el UNIQUE de repo_url mientras tanto.
INSERT INTO projects (name, repo_url, active, created_at)
  VALUES ('ERP',     'PENDIENTE-ERP',     true, now()),
         ('MEDICAL', 'PENDIENTE-MEDICAL', true, now())
  ON CONFLICT (repo_url) DO NOTHING;

-- 3) Reasociar los módulos existentes a su proyecto según el enum anterior.
UPDATE qa_modules m
   SET project_id = p.id
  FROM projects p
 WHERE p.name = m.project_type::text
   AND m.project_id IS NULL;

COMMIT;

-- Verificación posterior sugerida:
--   SELECT count(*) FROM qa_modules WHERE project_id IS NULL;   -- debería ser 0
