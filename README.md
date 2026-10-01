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
| [`DatabaseMigrations`](src/main/java/com/example/tenancy/config/DatabaseMigrations.java) | przy starcie uruchamia Liquibase: `common`, potem **ten sam** changelog dla każdego tenanta, na końcu `reporting` (widok). |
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
| Dodatkowe obiekty w bazie | widok (changelog `reporting/`) | brak |

Oba warianty używają Criteria API i zwracają identyczny wynik (sprawdza to test). Różnią się tylko tym, skąd czytają dane.

Encja na widoku działa jak każda inna: JPQL, Criteria, Spring Data, relacja do `common.product`. Jeden warunek:
`@Id` musi być unikalne **między tenantami**. Tu są UUID, więc działa. Przy sekwencjach (`id = 1` u każdego tenanta)
Hibernate skleiłby różne wiersze w jeden obiekt, a kluczem musiałaby być para `(tenant_id, id)`.

---

## Migracje

```text
db/changelog/
├── common/      master.xml, 01-structure.xml, 02-test-data.xml   → RAZ, jako pierwszy
├── tenant/      master.xml, 01-structure.xml, 02-test-data.xml   → dla KAŻDEGO tenanta osobno
└── reporting/   master.xml, 01-views.xml                          → RAZ, na końcu (widok czyta tabele tenantów)
```

* Struktura (`01-structure.xml`) i dane testowe (`02-test-data.xml`) są rozdzielone. Wszystko wykonuje się przy starcie aplikacji.
* Zmianę struktury tenanta pisze się **raz**, a `DatabaseMigrations` uruchamia ją w każdym schemacie.
* Każdy schemat ma **własną** tabelę `databasechangelog`. Migracja wykonana u A nie jest uznawana za wykonaną u B.
* **Nowy tenant** = nowa linia w `application.yaml` + restart. Aplikacja utworzy schemat i wykona w nim całą historię
  migracji. Pozostałych tenantów to nie dotyczy. Żeby trafił do raportów, trzeba dopisać jego linię `UNION ALL`
  w `reporting/01-views.xml`: changeSet ma `runOnChange="true"`, więc Liquibase przy starcie odtworzy widok.
* Migracja tylko dla jednego tenanta: changeSet z `<preConditions onFail="MARK_RAN"><changeLogPropertyDefined property="tenant" value="b"/></preConditions>`.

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
  w widoku, więc taka migracja tenanta musi najpierw usunąć widok (zostanie odtworzony w `reporting`).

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
