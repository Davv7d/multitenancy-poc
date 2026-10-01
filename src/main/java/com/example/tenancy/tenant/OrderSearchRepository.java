package com.example.tenancy.tenant;

import java.util.ArrayList;
import java.util.List;

import com.example.tenancy.common.Product;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.stereotype.Repository;

/**
 * GET wartości tenanta przez Criteria API ({@code CriteriaBuilder}) z opcjonalnymi filtrami.
 *
 * <p>Nie ma tu żadnego kodu związanego z tenantami. Zapytanie łączy tabelę tenanta z tabelą wspólną w jednym SQL:
 * <pre>
 *   select ... from orders o                      -- schemat tenanta (z połączenia)
 *   join common.product p on p.id = o.product_id  -- schemat z mapowania encji Product
 *   where o.status = ? and p.code = ?
 * </pre>
 */
@Repository
class OrderSearchRepository {

    private final EntityManager entityManager;

    OrderSearchRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    List<Order> search(OrderSearchCriteria criteria) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Order> query = cb.createQuery(Order.class);
        Root<Order> order = query.from(Order.class);
        // fetch() zamiast join(): to samo złączenie służy do filtrowania i do załadowania produktu (bez N+1).
        Join<Order, Product> product = (Join<Order, Product>) order.<Order, Product>fetch("product");

        List<Predicate> predicates = new ArrayList<>();
        if (criteria.status() != null) {
            predicates.add(cb.equal(order.get("status"), criteria.status()));
        }
        if (criteria.productCode() != null) {
            predicates.add(cb.equal(product.get("code"), criteria.productCode()));
        }
        if (criteria.minQuantity() != null) {
            predicates.add(cb.greaterThanOrEqualTo(order.get("quantity"), criteria.minQuantity()));
        }

        query.select(order).where(predicates.toArray(Predicate[]::new)).orderBy(cb.asc(order.get("name")));
        return entityManager.createQuery(query).getResultList();
    }
}
