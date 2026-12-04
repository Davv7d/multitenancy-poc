# Multi-tenancy: osobny schemat na każdego tenanta

Mały projekt pokazujący, jak w **Spring Boot 4 + Hibernate 7 + Liquibase + PostgreSQL** trzymać dane kilku klientów
(tenantów) w jednej bazie, każdego w osobnym schemacie, z jednym wspólnym schematem na dane współdzielone.

Celowo jest to minimum: 4 tenantów, 2 tabele, 4 przypadki użycia. Kod nie jest produkcyjny, ma pokazać mechanizm.

---

## Idea

```text
baza "poc"
├── common       product             dane wspólne, jedna kopia dla wszystkich
├── tenant_a     orders              dane tenanta A
├── tenant_b     orders              ta sama struktura, dane tenanta B
├── tenant_c     orders              ...
├── tenant_d     orders              ...
└── reporting    all_orders (VIEW)   UNION ALL tabel orders ze wszystkich tenantów

tenant_x.orders.product_id ──── FOREIGN KEY ───► common.product.id
```

* Każdy tenant ma **identyczną strukturę** tabel we własnym schemacie.
* W kodzie jest **jedna** encja `Order` i **jedno** repository. Do którego schematu trafia zapytanie,
  decyduje tenant z requestu, a nie kod biznesowy.
* Dane wspólne (`common.product`) są w jednym miejscu, a tabele tenantów mają do nich prawdziwy klucz obcy.

Co się dzieje przy requeście:

```text
X-Tenant-Id: b
     │
     ▼
TenantInterceptor ──► TenantRegistry ──► TenantContext ──► Hibernate ──► connection.setSchema("tenant_b")
  czyta nagłówek       b -> tenant_b       tenant na czas     przy otwarciu      SELECT ... FROM orders
                       nieznany -> 400     requestu           sesji              = tenant_b.orders
                                                                                 po wszystkim: reset schematu
```

---

## Klasy, które podejmują decyzje

| Klasa | Za co odpowiada |
|---|---|
| [`application.yaml`](src/main/resources/application.yaml) | lista tenantów: `a: tenant_a`, `b: tenant_b`, ... Jedyne miejsce, gdzie tenant „istnieje”. |
| [`TenantRegistry`](src/main/java/com/example/tenancy/multitenancy/TenantRegistry.java) | whitelista `id -> schemat`. Wartość z nagłówka jest tylko kluczem w mapie i **nigdy** nie trafia do SQL. |
| [`TenantInterceptor`](src/main/java/com/example/tenancy/multitenancy/TenantInterceptor.java) | skąd bierze się tenant (nagłówek `X-Tenant-Id`). Inny sposób (subdomena, JWT) = zmiana tylko tutaj. |
| [`TenantContext`](src/main/java/com/example/tenancy/multitenancy/TenantContext.java) | tenant bieżącego requestu (`ThreadLocal`). |
| [`HibernateMultiTenancyConfig`](src/main/java/com/example/tenancy/config/HibernateMultiTenancyConfig.java) | **serce rozwiązania.** Mówi Hibernate, *kto* jest tenantem (`CurrentTenantIdentifierResolver`) i *gdzie* są jego dane (`TenantSchemaMapper`). Od Hibernate 7.1 to wystarczy: Hibernate sam ustawia schemat na połączeniu i resetuje go przed oddaniem połączenia do puli. |
| [`DatabaseMigrations`](src/main/java/com/example/tenancy/config/DatabaseMigrations.java) | przy starcie uruchamia Liquibase: `common.sql`, potem **ten sam** `tenant.sql` dla każdego tenanta, na końcu widoki (`reporting.sql`, `common-views.sql`). |
| [`Product`](src/main/java/com/example/tenancy/common/Product.java) / [`Order`](src/main/java/com/example/tenancy/tenant/Order.java) | `@Table(schema = "common")` = zawsze wspólne; `@Table(name = "orders")` **bez schematu** = schemat bieżącego tenanta. |

---

## Cztery przypadki

| # | Operacja | Endpoint | Co tu jest ciekawego |
|---|---|---|---|
| 1 | CREATE | `POST /api/orders` | INSERT trafia do schematu tenanta z nagłówka. Nieistniejący produkt odrzuca **PostgreSQL** (FK do `common.product`), nie Java → 409. |
| 2 | UPDATE | `PUT /api/orders/{id}` | `findById` szuka tylko w schemacie bieżącego tenanta. Tenant B **nie zmieni** zamówienia A nawet znając jego id → 404. |
| 3 | GET (Criteria) | `GET /api/orders?status=&productCode=&minQuantity=` | [`OrderSearchRepository`](src/main/java/com/example/tenancy/tenant/OrderSearchRepository.java): `CriteriaBuilder` łączy tabelę tenanta z `common.product` w jednym SQL, bez żadnego kodu o tenantach. |
| 4 | GET ze wszystkich tenantów | `GET /api/reports/sales/...` | Ten sam raport na dwa sposoby, opisane niżej. |

### Przypadek 4: dane ze wszystkich tenantów naraz

Tabela `orders` jest rozbita na 4 schematy, więc raport po wszystkich klientach musi skleić je z powrotem.

| | Wariant 1: widok w bazie + encja | Wariant 2: sesja per tenant |
|---|---|---|
| Endpoint | `/api/reports/sales/view` | `/api/reports/sales/per-tenant` |
| Klasy | [`CrossTenantOrder`](src/main/java/com/example/tenancy/reporting/CrossTenantOrder.java) (encja na widoku), [`ViewSalesReport`](src/main/java/com/example/tenancy/reporting/ViewSalesReport.java) | [`PerTenantSalesReport`](src/main/java/com/example/tenancy/reporting/PerTenantSalesReport.java) |
| Jak | w bazie widok `reporting.all_orders` (`UNION ALL` wszystkich schematów), w kodzie encja `@Immutable` zmapowana na ten widok i jedno zapytanie Criteria (`CriteriaBuilder`) z `GROUP BY` | dla każdego tenanta osobna sesja Hibernate (`tenantIdentifier("a")`) + Criteria na zwykłej encji `Order`; wyniki sklejane w Javie |
| Zapytań | 1 | tyle, ilu tenantów |
| Spójność | wszyscy tenanci z tego samego momentu | każdy tenant czytany osobno |
| Sortowanie, stronicowanie | w bazie | w pamięci |
| Dodatkowe obiekty w bazie | widok (changelog `reporting.sql`) | brak |

Oba warianty używają Criteria API i zwracają identyczny wynik (sprawdza to test). Różnią się tylko tym, skąd czytają dane.

Encja na widoku działa jak każda inna: JPQL, Criteria, Spring Data, relacja do `common.product`. Jeden warunek:
`@Id` musi być unikalne **między tenantami**. Tu są UUID, więc działa. Przy sekwencjach (`id = 1` u każdego tenanta)
Hibernate skleiłby różne wiersze w jeden obiekt, a kluczem musiałaby być para `(tenant_id, id)`.

---

## Wariant: osobne konto w bazie na tenanta

Branch `feature/db-account-per-tenant`. Do tej pory izolacji pilnowała tylko aplikacja (ustawiała schemat na
połączeniu), a wszystkie zapytania szły na jednym koncie `poc`, które widzi wszystko. Tutaj każdy tenant ma
**własne konto w PostgreSQL**, a izolacji pilnuje dodatkowo baza. Jest też **tenant ogólny**: nie ma własnego
schematu, a jego konto czyta dane wszystkich tenantów.

```text
konto                 dostęp
tenant_a_app          tenant_a.orders: SELECT, INSERT, UPDATE, DELETE
tenant_b_app          tenant_b.orders: ...            schematy innych tenantów i reporting: nic
tenant_c_app          ...
tenant_d_app          ...
tenant_global_app     orders KAŻDEGO tenanta: tylko SELECT, oraz widok reporting.all_orders
        │
        └── wszystkie pięć należy do grupy tenant_app: common.product (SELECT) + widoki w common (SELECT)

poc (właściciel)      wszystko. migracje, raporty admina
```

Które konto obsłuży request, decyduje nagłówek `X-Tenant-Id` (`a`, `b`, `c`, `d` albo `global`):

```text
X-Tenant-Id: global
     │
     ▼
TenantInterceptor ──► TenantContext ──► TenantAccountDataSource ──► połączenie z puli konta tenant_global_app
                                        (jedna pula na konto)        Hibernate: setSchema("common")
```

| Co | Gdzie |
|---|---|
| konta, GRANT-y | [`common.sql`](src/main/resources/db/changelog/common.sql) (grupa `tenant_app`, konto ogólne), [`tenant.sql`](src/main/resources/db/changelog/tenant.sql) (konto tenanta + odczyt dla konta ogólnego) |
| wybór konta dla requestu | [`TenantAccountDataSource`](src/main/java/com/example/tenancy/dbaccounts/TenantAccountDataSource.java): osobna pula połączeń na konto, wybierana po tenancie z requestu; bez tenanta konto `poc` |
| tenant ogólny | `poc.global-tenant` w [`application.yaml`](src/main/resources/application.yaml), [`TenantRegistry`](src/main/java/com/example/tenancy/multitenancy/TenantRegistry.java), endpoint `GET /api/all-orders` ([`AllOrdersQuery`](src/main/java/com/example/tenancy/reporting/AllOrdersQuery.java)) |
| widoki po wszystkich tenantach | [`reporting.sql`](src/main/resources/db/changelog/reporting.sql), [`common-views.sql`](src/main/resources/db/changelog/common-views.sql) |
| sprawdzenie | `GET /api/db-accounts/checks` ([`DbAccountCheckController`](src/main/java/com/example/tenancy/dbaccounts/DbAccountCheckController.java)), test [`DbAccountPerTenantTest`](src/test/java/com/example/tenancy/DbAccountPerTenantTest.java) |

Kod biznesowy się nie zmienił. `TenantAccountDataSource` decyduje, **kto** pyta bazę (konto),
a Hibernate dalej ustawia, **gdzie** są dane (`setSchema`).

### Tenant ogólny: bez własnego schematu, z odczytem wszystkiego

* **Nie ma swojej tabeli `orders`**, więc zwykła encja `Order` dla niego nie działa. `/api/orders` zwraca mu 403
  ([`OwnSchemaRequiredInterceptor`](src/main/java/com/example/tenancy/multitenancy/OwnSchemaRequiredInterceptor.java)).
* **Czyta przez widok** `reporting.all_orders` i encję `CrossTenantOrder`: `GET /api/all-orders?tenantId=&status=`.
* **O dostępie decyduje baza, nie kod.** Widok ma `security_invoker`, czyli czyta tabele na prawach pytającego.
  Konto ogólne ma `SELECT` na `orders` każdego tenanta i dostaje wynik. Konto zwykłego tenanta na tym samym
  endpoincie dostaje z PostgreSQL `permission denied`, które aplikacja zamienia na 403.
* **Tylko odczyt.** Zapis wymagałby wskazania schematu docelowego, a przez widok `UNION ALL` pisać się nie da.
  Żeby zapisać, trzeba wykonać request jako konkretny tenant.
* **Nowy tenant** dostaje `GRANT`-y dla konta ogólnego automatycznie (są w `tenant.sql`).
  Do widoków trzeba dopisać jego linię `UNION ALL`.

### Widok w `common`, który czyta schematy A, B, C, D: co zobaczy tenant A?

Tenant A ma dostęp tylko do `tenant_a` i `common`. Wynik zależy od tego, **na czyich prawach** widok czyta
tabele pod spodem:

| Widok | Definicja | Konto `tenant_a_app` | Konto `tenant_global_app` |
|---|---|---|---|
| `common.all_orders_definer` | zwykły widok (domyślne zachowanie PostgreSQL) | **Działa i zwraca wiersze wszystkich tenantów.** Tabele są czytane na prawach właściciela widoku, wystarcza `SELECT` na widoku. Jeśli nie taki był zamiar, to dziura w izolacji. | wszystkie wiersze |
| `common.all_orders_invoker` | `WITH (security_invoker = true)` (PostgreSQL 15+) | **Błąd** `permission denied for table orders`. Tabele są czytane na prawach pytającego. Błąd dotyczy całego zapytania, także z `WHERE tenant_id = 'a'`. | wszystkie wiersze, bo ma `SELECT` na każdej tabeli |
| `common.my_orders` | prawa właściciela + filtr po `current_user` + `security_barrier` | **Działa, zwraca tylko wiersze tenanta A.** Jeden widok dla wszystkich, każde konto widzi swoje. | zero wierszy (nie jest przypisane do żadnego tenanta) |
| `common.product_sales_total` | prawa właściciela, sam agregat bez `tenant_id` | **Działa, zwraca sumy po wszystkich tenantach**, bez dostępu do pojedynczych cudzych wierszy. | to samo |
| `common.visible_orders` | prawa właściciela + `has_table_privilege(current_user, ...)` w każdej gałęzi `UNION ALL` + `security_barrier` | **Działa, zwraca tylko wiersze tenanta A**, bez błędu. | wszystkie wiersze |

Wnioski:

* Widok agregujący dane wielu tenantów **zadziała** dla konta z dostępem tylko do `common`, pod warunkiem że
  jego właściciel ma dostęp do wszystkich schematów (tu `poc`), a widok **nie** ma `security_invoker`.
* Wtedy jedyną granicą jest **definicja widoku**. Tenant zobaczy wszystko, co widok zwraca, więc widok musi
  sam ograniczyć dane: filtrem po koncie (`my_orders`) albo agregacją (`product_sales_total`).
* Widok z `security_invoker` nie daje nikomu więcej, niż ten ktoś ma w tabelach. Dlatego nadaje się dla
  konta ogólnego: uprawnienia są w jednym miejscu (`GRANT`-y), a widok tylko skleja dane.
* Agregat przy małej liczbie tenantów zdradza cudze dane: „suma wszystkich minus moje” przy dwóch tenantach
  to dokładnie dane drugiego.
* Widok filtrujący powinien mieć `security_barrier`, inaczej funkcja użyta przez tenanta w `WHERE` może
  dostać cudze wiersze, zanim filtr widoku je odrzuci.
* Raport `per-tenant` (wariant 2 z przypadku 4) otwiera sesje poza requestem, więc działa na koncie `poc`.

### Odfiltrowane dane zamiast błędu

Sam brak `GRANT`-a w PostgreSQL zawsze kończy się błędem, nigdy pustym wynikiem. Żeby konto dostało „to, co mu
wolno” bez błędu, filtr musi być zapisany w widoku. `common.visible_orders` robi to według uprawnień pytającego:

```sql
SELECT 'a' AS tenant_id, ... FROM tenant_a.orders
WHERE has_table_privilege(current_user, 'tenant_a.orders'::regclass, 'SELECT')
UNION ALL
SELECT 'b' AS tenant_id, ... FROM tenant_b.orders
WHERE has_table_privilege(current_user, 'tenant_b.orders'::regclass, 'SELECT')
...
```

* Jedynym źródłem prawdy zostają `GRANT`-y. Nowe uprawnienie od razu zmienia wynik widoku.
* W Javie to zwykła encja JPA na widoku: [`VisibleOrder`](src/main/java/com/example/tenancy/reporting/VisibleOrder.java)
  + Criteria API w [`VisibleOrdersQuery`](src/main/java/com/example/tenancy/reporting/VisibleOrdersQuery.java),
  endpoint `GET /api/visible-orders`. To samo zapytanie zwraca różne wiersze zależnie od konta, bez żadnego
  warunku w kodzie.
* `::regclass` jest konieczne. Nazwę podaną jako tekst rozwiązuje pytający, który nie ma `USAGE` na cudzym
  schemacie, i kończy się to błędem zamiast filtrowaniem.
* Filtr zależy od konta połączenia, więc działa tylko przy osobnym koncie na tenanta.
* Ciche filtrowanie ukrywa błędy konfiguracji: zapomniany `GRANT` to mniej danych w wyniku, a nie błąd.
  Dlatego bezpośredni dostęp do tabel i `/api/all-orders` nadal kończą się odmową.
* Row Level Security tu nie pasuje: filtruje wiersze w tabeli, do której konto już ma dostęp, więc wymagałoby
  nadania wszystkim kontom dostępu do wszystkich schematów.

### Sprawdzenie

Aplikacja wykonuje serię zapytań na koncie tenanta z nagłówka i pokazuje, na co baza pozwoliła:

```bash
curl -s -H "X-Tenant-Id: a"      localhost:8777/api/db-accounts/checks | jq '.[] | {name, allowed, result}'
curl -s -H "X-Tenant-Id: global" localhost:8777/api/db-accounts/checks | jq '.[] | {name, allowed, result}'
```

Tenant ogólny przez Hibernate:

```bash
curl -s -H "X-Tenant-Id: global" localhost:8777/api/all-orders                       # zamówienia wszystkich tenantów
curl -s -H "X-Tenant-Id: global" "localhost:8777/api/all-orders?tenantId=c&status=PAID"
curl -s -w '\nHTTP %{http_code}\n' -H "X-Tenant-Id: a"      localhost:8777/api/all-orders   # 403, odmawia baza
curl -s -w '\nHTTP %{http_code}\n' -H "X-Tenant-Id: global" localhost:8777/api/orders       # 403, brak własnego schematu
```

Odfiltrowane dane zamiast błędu, to samo zapytanie JPA na różnych kontach:

```bash
curl -s -H "X-Tenant-Id: a"      localhost:8777/api/visible-orders | jq -r '.[].tenantId' | sort | uniq -c   # tylko a
curl -s -H "X-Tenant-Id: global" localhost:8777/api/visible-orders | jq -r '.[].tenantId' | sort | uniq -c   # a, b, c, d
```

To samo ręcznie w bazie:

```bash
docker compose exec postgres psql -U tenant_a_app -d poc
```

```sql
SELECT current_user;
SELECT count(*) FROM tenant_a.orders;                 -- OK
SELECT count(*) FROM tenant_b.orders;                 -- permission denied for schema tenant_b
UPDATE common.product SET price = 1;                  -- permission denied for table product

SELECT tenant_id, count(*) FROM common.all_orders_definer GROUP BY 1;   -- a, b, c, d: widzi wszystkich
SELECT count(*) FROM common.all_orders_invoker;                         -- permission denied for table orders
SELECT tenant_id, name FROM common.my_orders;                           -- tylko wiersze tenanta A
SELECT * FROM common.product_sales_total;                               -- sumy po wszystkich tenantach
SELECT tenant_id, count(*) FROM common.visible_orders GROUP BY 1;       -- tylko a, bez błędu
```

```bash
docker compose exec postgres psql -U tenant_global_app -d poc
```

```sql
SELECT tenant_id, count(*) FROM reporting.all_orders GROUP BY 1;        -- a, b, c, d
SELECT count(*) FROM tenant_c.orders;                                   -- OK, odczyt każdego schematu
UPDATE tenant_c.orders SET quantity = 0;                                -- permission denied for table orders
SELECT count(*) FROM common.all_orders_invoker;                         -- OK, w odróżnieniu od tenanta A
SELECT tenant_id, count(*) FROM common.visible_orders GROUP BY 1;       -- a, b, c, d
```

Uprawnienia kont i właściciele widoków:

```sql
\du
SELECT grantee, table_schema, table_name, privilege_type FROM information_schema.role_table_grants
WHERE grantee LIKE 'tenant%' ORDER BY 1, 2, 3, 4;
SELECT schemaname, viewname, viewowner FROM pg_views WHERE schemaname IN ('common', 'reporting');
```

Baza utworzona wcześniej (z `main` albo z poprzedniej wersji tego brancha) wymaga `docker compose down -v`:
changelogi zmieniły format i nazwy plików, więc Liquibase potraktowałby je jako nowe i próbował utworzyć
istniejące tabele.

---

## Migracje

Changelogi są w formacie **Liquibase formatted SQL**: zwykły plik `.sql`, w którym komentarz
`--changeset autor:id` zaczyna kolejną migrację. Jeden plik = jedno uruchomienie Liquibase.

```text
db/changelog/
├── common.sql         → RAZ, jako pierwszy: tabele wspólne, dane testowe, grupa kont i konto ogólne
├── tenant.sql         → dla KAŻDEGO tenanta osobno: tabele, dane testowe, konto tenanta i jego GRANT-y
├── reporting.sql      → RAZ, po tenantach: widok reporting.all_orders
└── common-views.sql   → RAZ, na końcu: widoki w common, które czytają tabele tenantów
```

```sql
--liquibase formatted sql

--changeset poc:tenant-structure-orders
CREATE TABLE ${schema}.orders ( ... );

--changeset poc:tenant-test-data-orders
INSERT INTO ${schema}.orders ...;
```

* Struktura i dane testowe to osobne changesety w tym samym pliku. Wszystko wykonuje się przy starcie aplikacji.
* Zmianę struktury tenanta pisze się **raz** (nowy `--changeset` na końcu `tenant.sql`), a `DatabaseMigrations`
  uruchamia ją w każdym schemacie. Parametry `${tenant}`, `${schema}`, `${dbUser}` podstawia Liquibase.
* Każdy schemat ma **własną** tabelę `databasechangelog`. Migracja wykonana u A nie jest uznawana za wykonaną u B.
* **Nowy tenant** = nowa linia w `application.yaml` + restart. Aplikacja utworzy schemat, wykona w nim całą historię
  migracji i założy konto. Pozostałych tenantów to nie dotyczy. Żeby trafił do widoków, trzeba dopisać jego linię
  `UNION ALL` w `reporting.sql` i `common-views.sql`: changesety mają `runOnChange:true`, więc Liquibase przy
  starcie odtworzy widoki.
* Migracja tylko dla jednego tenanta: warunek na `${tenant}` w samym SQL-u, tak jak w danych testowych
  (`WHERE '${tenant}' = 'b'`).
* Changeset z blokiem `DO $$ ... $$` potrzebuje `splitStatements:false`, inaczej Liquibase potnie go na średnikach.

---

## Na co uważać

* **Tenant jest ustalany na starcie transakcji.** Zmiana tenanta w trakcie otwartej transakcji nic nie da:
  zapytania dalej idą do pierwszego tenanta, **bez błędu**. Każdy tenant potrzebuje własnej transakcji.
* **Kod poza requestem** (joby, listenery kolejek, `@Async`) nie ma tenanta. `ThreadLocal` nie przechodzi do innych
  wątków, więc taki kod musi sam ustawić tenanta, np. z nagłówka wiadomości.
* **Brak tenanta kończy się błędem** `relation "orders" does not exist`, a nie danymi przypadkowego tenanta.
  To dobrze. Dlatego tabel tenantów nigdy nie tworzy się w schemacie domyślnym.
* **Cache aplikacyjny** (`@Cacheable`) musi mieć tenanta w kluczu, inaczej B dostanie wynik A.
* `spring.jpa.hibernate.ddl-auto=validate` nie zadziała, bo walidacja odbywa się bez tenanta. Strukturą zarządza tylko Liquibase.
* Widok `UNION ALL` nadaje się do raportów, ale **nie** do przetwarzania kolejek: `SELECT ... FOR UPDATE SKIP LOCKED`
  na takim widoku nie blokuje wierszy.
* Widok zależy od kolumn tabel tenantów. PostgreSQL nie pozwoli usunąć ani zmienić typu kolumny używanej
  w widoku, więc taka migracja tenanta musi najpierw usunąć widok (zostanie odtworzony w `reporting.sql`).

---

## Uruchomienie

Wymagania: **Java 25**, **Docker**. Do jednego curla przydaje się `jq`.

| Usługa | Port |
|---|---|
| PostgreSQL | `localhost:5777` (baza/użytkownik/hasło: `poc`) |
| Aplikacja | `localhost:8777` |

```bash
docker compose up -d --wait     # PostgreSQL
./mvnw spring-boot:run          # aplikacja; przy starcie tworzy schematy i wgrywa dane testowe
```

Testy (osobny PostgreSQL w Testcontainers, nie wymagają `docker compose`):

```bash
./mvnw test
```

Sprzątanie (usuwa też dane):

```bash
docker compose down -v
```

---

## Sprawdzenie

Produkty ze schematu `common`:

| Kod | Nazwa | id |
|---|---|---|
| P001 | Laptop | `00000000-0000-0000-0000-000000000001` |
| P002 | Book | `00000000-0000-0000-0000-000000000002` |
| P003 | Coffee | `00000000-0000-0000-0000-000000000003` |
| P004 | Tablet | `00000000-0000-0000-0000-000000000004` |

### 1. CREATE

```bash
# zamówienie trafia do tenant_b.orders
curl -s -X POST localhost:8777/api/orders \
  -H "X-Tenant-Id: b" -H "Content-Type: application/json" \
  -d '{"name":"B3 created","productId":"00000000-0000-0000-0000-000000000003","quantity":3}'

# nieistniejący produkt -> 409, błąd FOREIGN KEY z PostgreSQL
curl -s -X POST localhost:8777/api/orders \
  -H "X-Tenant-Id: b" -H "Content-Type: application/json" \
  -d '{"name":"B4 broken","productId":"99999999-9999-9999-9999-999999999999","quantity":1}'
```

### 2. UPDATE

```bash
# id zamówienia "A3 books" tenanta A
ID=$(curl -s -H "X-Tenant-Id: a" "localhost:8777/api/orders?productCode=P002" | jq -r '.[0].id')

# tenant B próbuje zmienić zamówienie A -> 404
curl -s -w '\nHTTP %{http_code}\n' -X PUT localhost:8777/api/orders/$ID \
  -H "X-Tenant-Id: b" -H "Content-Type: application/json" -d '{"quantity":12,"status":"SHIPPED"}'

# tenant A zmienia swoje zamówienie -> 200
curl -s -w '\nHTTP %{http_code}\n' -X PUT localhost:8777/api/orders/$ID \
  -H "X-Tenant-Id: a" -H "Content-Type: application/json" -d '{"quantity":12,"status":"SHIPPED"}'
```

### 3. GET przez Criteria API

```bash
curl -s -H "X-Tenant-Id: a" localhost:8777/api/orders                              # wszystkie zamówienia A
curl -s -H "X-Tenant-Id: b" localhost:8777/api/orders                              # wszystkie zamówienia B
curl -s -H "X-Tenant-Id: a" "localhost:8777/api/orders?status=PAID"                # filtr po kolumnie tenanta
curl -s -H "X-Tenant-Id: a" "localhost:8777/api/orders?productCode=P003&minQuantity=10"   # filtr po common.product
curl -s -w '\nHTTP %{http_code}\n' -H "X-Tenant-Id: x" localhost:8777/api/orders   # nieznany tenant -> 400
```

### 4. GET ze wszystkich tenantów

```bash
curl -s localhost:8777/api/reports/sales/view
curl -s localhost:8777/api/reports/sales/per-tenant
```

### Podgląd w bazie

```bash
docker compose exec postgres psql -U poc -d poc
```

```sql
\dn                                              -- schematy: common, reporting, tenant_a ... tenant_d

SELECT * FROM common.product;
SELECT name, quantity, status FROM tenant_a.orders;
SELECT name, quantity, status FROM tenant_b.orders;

-- osobna historia migracji w każdym schemacie
SELECT id, exectype FROM tenant_a.databasechangelog;

-- FOREIGN KEY z każdego schematu tenanta do common
SELECT conrelid::regclass, conname, pg_get_constraintdef(oid) FROM pg_constraint WHERE contype = 'f';

-- widok ze wszystkich tenantów i jego definicja
SELECT tenant_id, name, status FROM reporting.all_orders ORDER BY 1, 2;
SELECT pg_get_viewdef('reporting.all_orders', true);
```
