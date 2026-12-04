--liquibase formatted sql

-- Schemat REPORTING: widok po wszystkich tenantach, dla admina i dla tenanta ogólnego.
-- Wykonywany RAZ i po migracjach tenantów, bo widok czyta ich tabele.
-- Historia migracji: reporting.databasechangelog.


--changeset poc:reporting-view-all-orders runOnChange:true
-- runOnChange: zmiana definicji (np. nowy tenant = nowa linia UNION ALL) odtwarza widok przy starcie.
--
-- security_invoker (PostgreSQL 15+): tabele pod spodem są czytane na prawach PYTAJĄCEGO, a nie właściciela
-- widoku. Widok nie daje więc nikomu więcej, niż ten ktoś ma w tabelach:
--   konto ogólne   ma SELECT na orders każdego tenanta (tenant.sql)  -> widzi wszystko
--   konto tenanta  nie ma nawet USAGE na schemacie reporting          -> permission denied
CREATE OR REPLACE VIEW reporting.all_orders WITH (security_invoker = true) AS
    SELECT 'a' AS tenant_id, id, name, quantity, status, product_id FROM tenant_a.orders
    UNION ALL
    SELECT 'b' AS tenant_id, id, name, quantity, status, product_id FROM tenant_b.orders
    UNION ALL
    SELECT 'c' AS tenant_id, id, name, quantity, status, product_id FROM tenant_c.orders
    UNION ALL
    SELECT 'd' AS tenant_id, id, name, quantity, status, product_id FROM tenant_d.orders;

GRANT USAGE ON SCHEMA reporting TO ${globalDbUser};
GRANT SELECT ON reporting.all_orders TO ${globalDbUser};
