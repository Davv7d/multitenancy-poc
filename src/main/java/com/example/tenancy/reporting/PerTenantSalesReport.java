package com.example.tenancy.reporting;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.example.tenancy.common.Product;
import com.example.tenancy.multitenancy.Tenant;
import com.example.tenancy.multitenancy.TenantRegistry;
import com.example.tenancy.tenant.Order;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.springframework.stereotype.Component;

/**
 * Raport ze wszystkich tenantów - wariant 2: osobna sesja dla każdego tenanta + Criteria API, bez widoku w bazie.
 *
 * <p>Dla każdego tenanta otwierana jest osobna sesja Hibernate z jawnie podanym tenantem. To ten sam mechanizm
 * co w requeście (Hibernate ustawia schemat na połączeniu), tylko bez TenantContext. Zapytanie Criteria idzie
 * na zwykłą encję {@link Order}, a wyniki są sklejane w Javie.
 * <ul>
 *   <li>+ nic dodatkowego w bazie, te same encje co reszta aplikacji,</li>
 *   <li>- tyle zapytań, ilu tenantów; każdy tenant czytany w innym momencie,</li>
 *   <li>- sortowanie i stronicowanie po wszystkich tenantach trzeba robić w pamięci.</li>
 * </ul>
 */
@Component
class PerTenantSalesReport {

    private final SessionFactory sessionFactory;
    private final TenantRegistry registry;

    PerTenantSalesReport(EntityManagerFactory entityManagerFactory, TenantRegistry registry) {
        this.sessionFactory = entityManagerFactory.unwrap(SessionFactory.class);
        this.registry = registry;
    }

    record ProductTotals(String productCode, Long orders, Long items, BigDecimal revenue) {
    }

    List<SalesReportRow> generate() {
        List<SalesReportRow> rows = new ArrayList<>();
        for (Tenant tenant : registry.all()) {
            // Osobna sesja = połączenie ustawione na schemat tego tenanta. Jedna sesja dla wszystkich nie zadziała:
            // Hibernate ustala tenanta przy otwarciu sesji i nie zmienia go później.
            try (Session session = sessionFactory.withOptions().tenantIdentifier((Object) tenant.id()).openSession()) {
                for (ProductTotals totals : totalsByProduct(session)) {
                    rows.add(new SalesReportRow(tenant.id(), totals.productCode(), totals.orders(), totals.items(),
                            totals.revenue()));
                }
            }
        }
        return rows;
    }

    private List<ProductTotals> totalsByProduct(Session session) {
        CriteriaBuilder cb = session.getCriteriaBuilder();
        CriteriaQuery<ProductTotals> query = cb.createQuery(ProductTotals.class);
        Root<Order> order = query.from(Order.class);
        Join<Order, Product> product = order.join("product");

        query.select(cb.construct(ProductTotals.class,
                        product.get("code"),
                        cb.count(order),
                        cb.sumAsLong(order.get("quantity")),
                        cb.sum(cb.prod(order.get("quantity"), product.get("price")))))
                .groupBy(product.get("code"))
                .orderBy(cb.asc(product.get("code")));

        return session.createQuery(query).getResultList();
    }
}
