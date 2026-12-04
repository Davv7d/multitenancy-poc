--liquibase formatted sql

-- Schemat COMMON: dane wspólne dla wszystkich tenantów.
-- Wykonywany RAZ i jako pierwszy, bo tabele tenantów mają FOREIGN KEY do common.product.
-- Historia migracji: common.databasechangelog.


--changeset poc:common-structure-product
CREATE TABLE common.product (
    id    uuid           CONSTRAINT pk_product PRIMARY KEY,
    code  varchar(32)    NOT NULL CONSTRAINT uq_product_code UNIQUE,
    name  varchar(255)   NOT NULL,
    price numeric(10, 2) NOT NULL
);


--changeset poc:common-test-data-products
-- Stałe UUID, żeby curle z README działały bez kopiowania identyfikatorów.
INSERT INTO common.product (id, code, name, price) VALUES
    ('00000000-0000-0000-0000-000000000001', 'P001', 'Laptop', 3999.00),
    ('00000000-0000-0000-0000-000000000002', 'P002', 'Book',     59.90),
    ('00000000-0000-0000-0000-000000000003', 'P003', 'Coffee',   12.50),
    ('00000000-0000-0000-0000-000000000004', 'P004', 'Tablet',  899.00);


--changeset poc:common-db-accounts-roles splitStatements:false
-- Konta bazodanowe, część wspólna.
--
--   tenant_app            rola GRUPOWA (NOLOGIN). Należy do niej konto każdego tenanta (tenant.sql).
--                         Wszystko, co konta mają wspólne (schemat common, widoki), nadaje się raz, grupie.
--   ${globalDbUser}       konto tenanta OGÓLNEGO: nie ma własnego schematu, za to czyta schematy
--                         wszystkich tenantów (uprawnienia do nich dostaje w tenant.sql i reporting.sql).
--
-- Role w PostgreSQL są globalne dla całego serwera, a nie dla bazy, i nie mają IF NOT EXISTS, stąd blok DO.
-- W POC konta zakłada migracja, bo aplikacja łączy się jako superuser. W prawdziwym systemie konta
-- zakłada administrator, a hasła pochodzą z sejfu (Vault, sekrety K8s), nie z changeloga.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'tenant_app') THEN
        CREATE ROLE tenant_app NOLOGIN;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = '${globalDbUser}') THEN
        CREATE ROLE ${globalDbUser} LOGIN PASSWORD '${globalDbPassword}' IN ROLE tenant_app;
    END IF;
END
$$;


--changeset poc:common-db-accounts-grants
-- Które konto bazodanowe należy do którego tenanta. Czyta ją widok common.my_orders.
-- Konta NIE dostają do niej uprawnień: widok czyta ją na prawach swojego właściciela.
CREATE TABLE common.tenant_account (
    db_user   name        PRIMARY KEY,
    tenant_id varchar(32) NOT NULL UNIQUE
);

-- USAGE = wolno wejść do schematu. Bez tego nie pomoże żaden GRANT na tabeli w środku.
GRANT USAGE ON SCHEMA common TO tenant_app;

-- Dane wspólne: tylko odczyt, i tylko wskazane tabele (nie np. common.databasechangelog).
GRANT SELECT ON common.product TO tenant_app;
