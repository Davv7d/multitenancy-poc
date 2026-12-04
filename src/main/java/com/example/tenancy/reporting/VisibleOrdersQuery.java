package com.example.tenancy.reporting;

import java.util.List;
import java.util.UUID;

import com.example.tenancy.common.Product;
import com.example.tenancy.tenant.OrderStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Wszystkie zamówienia, które wolno mi zobaczyć": Criteria API na encji {@link VisibleOrder}.
 *
 * <p>Porównanie z {@link AllOrdersQuery}, które pyta o to samo przez widok security_invoker:
 * <pre>
 *                     tenant A                     tenant ogólny
 *   AllOrdersQuery    błąd z bazy (HTTP 403)       wszystkie wiersze
 *   to zapytanie      tylko wiersze tenanta A      wszystkie wiersze
 * </pre>
 * Filtr działa, bo zapytanie idzie na koncie bazodanowym tenanta z requestu (TenantAccountDataSource),
 * a widok sprawdza uprawnienia tego konta.
 */
@Component
class VisibleOrdersQuery {

    record Row(String tenantId, UUID id, String name, int quantity, OrderStatus status, String productCode) {
    }

    private final EntityManager entityManager;

    VisibleOrdersQuery(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    List<Row> all() {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Row> query = cb.createQuery(Row.class);
        Root<VisibleOrder> order = query.from(VisibleOrder.class);
        Join<VisibleOrder, Product> product = order.join("product");

        query.select(cb.construct(Row.class,
                        order.get("tenantId"),
                        order.get("id"),
                        order.get("name"),
                        order.get("quantity"),
                        order.get("status"),
                        product.get("code")))
                .orderBy(cb.asc(order.get("tenantId")), cb.asc(order.get("name")));

        return entityManager.createQuery(query).getResultList();
    }
}
