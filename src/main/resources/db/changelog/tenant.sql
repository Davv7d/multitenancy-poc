--liquibase formatted sql

-- Schemat TENANTA: JEDEN changelog dla WSZYSTKICH tenantów.
--
-- DatabaseMigrations uruchamia go osobno dla każdego schematu (tenant_a, tenant_b, ...) z parametrami:
--   ${tenant}                     id tenanta (a, b, c, d)
--   ${schema}                     schemat tenanta (tenant_a)
--   ${dbUser}, ${dbPassword}      konto bazodanowe tenanta (tenant_a_app)
--   ${globalDbUser}               konto tenanta ogólnego
-- Historia migracji: tenant_x.databasechangelog, osobna dla każdego tenanta.
-- Zmianę struktury pisze się więc raz, a trafia do wszystkich tenantów.


--changeset poc:tenant-structure-orders
-- FOREIGN KEY między schematami: tenant_x.orders -> common.product
CREATE TABLE ${schema}.orders (
    id         uuid         CONSTRAINT pk_orders PRIMARY KEY,
    name       varchar(255) NOT NULL,
    quantity   int          NOT NULL,
    status     varchar(16)  NOT NULL,
    product_id uuid         NOT NULL CONSTRAINT fk_orders_product REFERENCES common.product (id)
);


--changeset poc:tenant-test-data-orders
-- Dane testowe, inne dla każdego tenanta, żeby było widać izolację.
-- Ten sam changeset wykonuje się w każdym schemacie, a ${tenant} wybiera wiersze danego tenanta.
INSERT INTO ${schema}.orders (id, name, quantity, status, product_id)
SELECT gen_random_uuid(), v.name, v.quantity, v.status, p.id
FROM (VALUES
    ('a', 'A1 laptops',   2,  'PAID',    'P001'),
    ('a', 'A2 coffee',   40,  'PAID',    'P003'),
    ('a', 'A3 books',    10,  'NEW',     'P002'),
    ('b', 'B1 tablets',   5,  'PAID',    'P004'),
    ('b', 'B2 coffee',  100,  'NEW',     'P003'),
    ('c', 'C1 laptop',    1,  'SHIPPED', 'P001'),
    ('c', 'C2 books',    25,  'PAID',    'P002'),
    ('d', 'D1 tablet',    1,  'NEW',     'P004')
) AS v(tenant, name, quantity, status, product_code)
JOIN common.product p ON p.code = v.product_code
WHERE v.tenant = '${tenant}';


--changeset poc:tenant-db-account-role splitStatements:false
-- Własne konto tenanta (rola z LOGIN), członek grupy tenant_app.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = '${dbUser}') THEN
        CREATE ROLE ${dbUser} LOGIN PASSWORD '${dbPassword}' IN ROLE tenant_app;
    END IF;
END
$$;


--changeset poc:tenant-db-account-grants
-- Konto tenanta: wejście do własnego schematu + pełny DML na tabelach biznesowych.
-- Bez DDL: strukturę zmienia tylko Liquibase.
GRANT USAGE ON SCHEMA ${schema} TO ${dbUser};
GRANT SELECT, INSERT, UPDATE, DELETE ON ${schema}.orders TO ${dbUser};

-- Do schematów pozostałych tenantów konto nie dostaje NIC. W PostgreSQL brak GRANT-a = brak dostępu,
-- więc izolacji pilnuje baza, nawet gdyby aplikacja pomyliła tenanta.

-- Konto tenanta ogólnego: tylko ODCZYT tego schematu. Ten GRANT jest tutaj, a nie w osobnym pliku,
-- żeby nowy tenant od razu był widoczny dla konta ogólnego.
GRANT USAGE ON SCHEMA ${schema} TO ${globalDbUser};
GRANT SELECT ON ${schema}.orders TO ${globalDbUser};

INSERT INTO common.tenant_account (db_user, tenant_id) VALUES ('${dbUser}', '${tenant}');
