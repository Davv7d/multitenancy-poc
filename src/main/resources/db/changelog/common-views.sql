--liquibase formatted sql

-- Widoki w schemacie COMMON, które czytają tabele WSZYSTKICH tenantów.
-- Obiekty trafiają do common, ale changelog jest osobny i wykonywany NA KOŃCU (po migracjach tenantów),
-- bo widoki zależą od ich tabel. Historia migracji: common.databasechangelog (wspólna z common.sql).
--
-- Pytanie: tenant A ma dostęp tylko do tenant_a i common. W common jest widok, który czyta
-- tenant_a, tenant_b, tenant_c, tenant_d. Co zobaczy tenant A?
--
-- Odpowiedź zależy od tego, NA CZYICH PRAWACH widok czyta tabele pod spodem. Cztery widoki = cztery odpowiedzi.
-- Wszystkie mają GRANT SELECT dla grupy tenant_app, różnią się tylko definicją.


--changeset poc:common-views-cross-tenant runOnChange:true
-- runOnChange: zmiana definicji (np. nowy tenant = nowa linia UNION ALL) odtwarza widoki przy starcie.
-- DROP + CREATE usuwa uprawnienia, dlatego GRANT-y są w tym samym changesecie.
-- Kolejność: najpierw widoki zbudowane na all_orders_definer, potem on sam.
DROP VIEW IF EXISTS common.product_sales_total;
DROP VIEW IF EXISTS common.my_orders;
DROP VIEW IF EXISTS common.all_orders_invoker;
DROP VIEW IF EXISTS common.all_orders_definer;

-- 1. Zwykły widok (domyślne zachowanie PostgreSQL): tabele pod spodem są czytane na prawach
--    WŁAŚCICIELA widoku, a nie tego, kto pyta. Tenant A potrzebuje tylko SELECT na samym widoku
--    i zobaczy wiersze WSZYSTKICH tenantów, mimo że do tenant_b.orders nie ma żadnych uprawnień.
--    Działa, ale jest dziurą w izolacji, jeśli nie taki był zamiar.
CREATE VIEW common.all_orders_definer AS
    SELECT 'a' AS tenant_id, id, name, quantity, status, product_id FROM tenant_a.orders
    UNION ALL
    SELECT 'b' AS tenant_id, id, name, quantity, status, product_id FROM tenant_b.orders
    UNION ALL
    SELECT 'c' AS tenant_id, id, name, quantity, status, product_id FROM tenant_c.orders
    UNION ALL
    SELECT 'd' AS tenant_id, id, name, quantity, status, product_id FROM tenant_d.orders;

-- 2. security_invoker (PostgreSQL 15+): tabele pod spodem są czytane na prawach PYTAJĄCEGO.
--    Tenant A dostaje błąd permission denied for table orders i to dla CAŁEGO zapytania,
--    także gdy filtruje tylko po własnym tenant_id: uprawnienia są sprawdzane dla wszystkich tabel
--    z definicji widoku, zanim baza przeczyta pierwszy wiersz. Dla tenanta bezużyteczne,
--    za to konto ogólne (SELECT na wszystkich tabelach) czyta przez ten widok wszystko.
CREATE VIEW common.all_orders_invoker WITH (security_invoker = true) AS
    SELECT 'a' AS tenant_id, id, name, quantity, status, product_id FROM tenant_a.orders
    UNION ALL
    SELECT 'b' AS tenant_id, id, name, quantity, status, product_id FROM tenant_b.orders
    UNION ALL
    SELECT 'c' AS tenant_id, id, name, quantity, status, product_id FROM tenant_c.orders
    UNION ALL
    SELECT 'd' AS tenant_id, id, name, quantity, status, product_id FROM tenant_d.orders;

-- 3. Widok na prawach właściciela, który SAM filtruje wiersze po koncie pytającego.
--    current_user wewnątrz widoku to nadal konto, które wykonuje zapytanie (nie właściciel widoku).
--    Jeden widok dla wszystkich tenantów, każdy widzi tylko swoje wiersze.
--    Konto ogólne nie ma wpisu w tenant_account, więc dostaje tutaj zero wierszy.
--    security_barrier: warunki z zapytania tenanta wykonują się dopiero PO filtrze widoku. Bez tego
--    funkcja użyta w WHERE mogłaby dostać cudze wiersze, zanim filtr je odrzuci, i je ujawnić.
CREATE VIEW common.my_orders WITH (security_barrier = true) AS
    SELECT o.tenant_id, o.id, o.name, o.quantity, o.status, o.product_id
    FROM common.all_orders_definer o
    JOIN common.tenant_account account ON account.tenant_id = o.tenant_id
    WHERE account.db_user = current_user;

-- 4. Agregat po wszystkich tenantach, BEZ kolumny tenant_id i bez pojedynczych wierszy.
--    To jest dobry przypadek użycia praw właściciela: tenant nie ma dostępu do cudzych tabel,
--    a mimo to dostaje policzoną z nich sumę, czyli dokładnie to, co widok świadomie udostępnia.
--    Uwaga: przy małej liczbie tenantów z sumy da się wywnioskować cudze dane (suma minus moje).
CREATE VIEW common.product_sales_total AS
    SELECT p.code AS product_code, count(*) AS orders, sum(o.quantity) AS items,
           sum(o.quantity * p.price) AS revenue
    FROM common.all_orders_definer o
    JOIN common.product p ON p.id = o.product_id
    GROUP BY p.code;

GRANT SELECT ON common.all_orders_definer, common.all_orders_invoker,
                common.my_orders, common.product_sales_total TO tenant_app;
