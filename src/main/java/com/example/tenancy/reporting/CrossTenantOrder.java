package com.example.tenancy.reporting;

import java.util.UUID;

import com.example.tenancy.common.Product;
import com.example.tenancy.tenant.OrderStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * Encja tylko do odczytu, zmapowana na WIDOK {@code reporting.all_orders}, a nie na tabelę.
 *
 * <p>Widok to {@code UNION ALL} tabel orders ze wszystkich schematów tenantów z dodatkową kolumną tenant_id
 * (changelog db/changelog/reporting). Dla Hibernate wygląda jak zwykła tabela, więc działają
 * JPQL, Criteria, Spring Data i relacje - np. {@link #product} do {@code common.product}.
 *
 * <ul>
 *   <li>{@code @Immutable}: Hibernate nie wygeneruje INSERT/UPDATE do widoku.</li>
 *   <li>{@code schema = "reporting"} jest wpisany na stałe: widok jest jeden, niezależnie od tenanta.</li>
 *   <li>{@code @Id} musi być unikalne w całym widoku, czyli między tenantami. Tu działa, bo id to UUID.
 *       Przy sekwencjach (id = 1 u każdego tenanta) Hibernate skleiłby różne wiersze w jeden obiekt,
 *       a kluczem musiałaby być para (tenant_id, id).</li>
 * </ul>
 */
@Entity
@Immutable
@Table(name = "all_orders", schema = "reporting")
public class CrossTenantOrder {

    @Id
    private UUID id;

    private String tenantId;

    private String name;

    private int quantity;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    protected CrossTenantOrder() {
    }

    public UUID getId() {
        return id;
    }

    public String getTenantId() {
        return tenantId;
    }

    public String getName() {
        return name;
    }

    public int getQuantity() {
        return quantity;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public Product getProduct() {
        return product;
    }
}
