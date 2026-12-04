package com.example.tenancy.reporting;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.example.tenancy.common.Product;
import com.example.tenancy.tenant.OrderStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Zamówienia WSZYSTKICH tenantów dla tenanta ogólnego: encja {@link CrossTenantOrder} na widoku
 * reporting.all_orders + Criteria API, jedno zapytanie SQL.
 *
 * <p>Nie ma tu sprawdzania, kto pyta. Zapytanie idzie na koncie bazodanowym tenanta z requestu,
 * a widok ma security_invoker, więc o dostępie decyduje PostgreSQL:
 * konto ogólne ma SELECT na tabelach wszystkich tenantów i dostaje wynik,
 * konto zwykłego tenanta dostaje "permission denied" (ApiExceptionHandler zamienia to na HTTP 403).
 */
@Component
class AllOrdersQuery {

    record Row(String tenantId, UUID id, String name, int quantity, OrderStatus status, String productCode) {
    }

    private final EntityManager entityManager;

    AllOrdersQuery(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    List<Row> search(String tenantId, OrderStatus status) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Row> query = cb.createQuery(Row.class);
        Root<CrossTenantOrder> order = query.from(CrossTenantOrder.class);
        Join<CrossTenantOrder, Product> product = order.join("product");

        List<Predicate> predicates = new ArrayList<>();
        if (tenantId != null) {
            predicates.add(cb.equal(order.get("tenantId"), tenantId));
        }
        if (status != null) {
            predicates.add(cb.equal(order.get("status"), status));
        }

        query.select(cb.construct(Row.class,
                        order.get("tenantId"),
                        order.get("id"),
                        order.get("name"),
                        order.get("quantity"),
                        order.get("status"),
                        product.get("code")))
                .where(predicates.toArray(Predicate[]::new))
                .orderBy(cb.asc(order.get("tenantId")), cb.asc(order.get("name")));

        return entityManager.createQuery(query).getResultList();
    }
}
