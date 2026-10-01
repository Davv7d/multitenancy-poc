package com.example.tenancy.common;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Encja WSPÓLNA dla wszystkich tenantów.
 *
 * <p>{@code schema = "common"} jest wpisane na stałe, więc Hibernate zawsze generuje {@code common.product},
 * niezależnie od tego, jaki schemat tenanta jest ustawiony na połączeniu. Dzięki temu tenant widzi
 * te same produkty co wszyscy, a jego zamówienia mogą mieć do nich zwykły FOREIGN KEY.
 */
@Entity
@Table(name = "product", schema = "common")
public class Product {

    @Id
    private UUID id;

    private String code;

    private String name;

    private BigDecimal price;

    protected Product() {
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getPrice() {
        return price;
    }
}
