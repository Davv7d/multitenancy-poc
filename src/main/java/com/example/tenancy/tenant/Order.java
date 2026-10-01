package com.example.tenancy.tenant;

import java.util.UUID;

import com.example.tenancy.common.Product;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Encja TENANTOWA - jedna klasa dla wszystkich tenantów.
 *
 * <p>W {@code @Table} <b>nie ma schematu</b>. Hibernate generuje {@code FROM orders}, a PostgreSQL szuka tabeli
 * w schemacie ustawionym na połączeniu: tenant_a, tenant_b... zależnie od requestu.
 * Gdyby wpisać tu {@code schema = "tenant_a"}, wszyscy tenanci pracowaliby na danych A.
 *
 * <p>{@link #product} wskazuje na {@code common.product} - inny schemat, prawdziwy FOREIGN KEY w bazie.
 */
@Entity
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue
    private UUID id;

    private String name;

    private int quantity;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id")
    private Product product;

    protected Order() {
    }

    public Order(String name, int quantity, Product product) {
        this.name = name;
        this.quantity = quantity;
        this.product = product;
        this.status = OrderStatus.NEW;
    }

    public void update(int quantity, OrderStatus status) {
        this.quantity = quantity;
        this.status = status;
    }

    public UUID getId() {
        return id;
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
