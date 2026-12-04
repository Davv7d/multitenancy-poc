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
 * Encja tylko do odczytu na widoku {@code common.visible_orders} (db/changelog/common-views.sql, widok 5).
 *
 * <p>Widok sam filtruje wiersze według uprawnień konta, które pyta. Dla JPA to zwykła tabela: ta sama encja
 * i to samo zapytanie zwracają tenantowi A jego zamówienia, a tenantowi ogólnemu zamówienia wszystkich.
 * W Javie nie ma na to ani jednego warunku.
 *
 * <p>Te same zastrzeżenia co przy {@link CrossTenantOrder}: {@code @Id} musi być unikalne między tenantami
 * (tu UUID), a zapis idzie zwykłą encją Order w schemacie tenanta, nie przez widok.
 */
@Entity
@Immutable
@Table(name = "visible_orders", schema = "common")
public class VisibleOrder {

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

    protected VisibleOrder() {
    }
}
