package com.example.tenancy.reporting;

import java.util.List;

import com.example.tenancy.common.Product;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Raport ze wszystkich tenantów - wariant 1: widok w bazie + encja {@link CrossTenantOrder} + Criteria API.
 *
 * <p>Jedno zapytanie Criteria na encji widoku. Hibernate zamienia je na jeden SQL:
 * <pre>
 *   select o.tenant_id, p.code, count(o.id), sum(o.quantity), sum(o.quantity * p.price)
 *   from reporting.all_orders o join common.product p on p.id = o.product_id
 *   group by o.tenant_id, p.code
 * </pre>
 * Dane wszystkich tenantów z tego samego momentu, grupowanie i sortowanie robi PostgreSQL.
 * Filtr po {@code tenantId} jest tani: PostgreSQL pomija schematy pozostałych tenantów.
 */
@Component
class ViewSalesReport {

    private final EntityManager entityManager;

    ViewSalesReport(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    List<SalesReportRow> generate() {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<SalesReportRow> query = cb.createQuery(SalesReportRow.class);
        Root<CrossTenantOrder> order = query.from(CrossTenantOrder.class);
        Join<CrossTenantOrder, Product> product = order.join("product");

        query.select(cb.construct(SalesReportRow.class,
                        order.get("tenantId"),
                        product.get("code"),
                        cb.count(order),
                        cb.sumAsLong(order.get("quantity")),
                        cb.sum(cb.prod(order.get("quantity"), product.get("price")))))
                .groupBy(order.get("tenantId"), product.get("code"))
                .orderBy(cb.asc(order.get("tenantId")), cb.asc(product.get("code")));

        return entityManager.createQuery(query).getResultList();
    }
}
