package com.fecos.pricing;

import com.fecos.common.TenantAwareEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

/** A client-by-chemical price-per-gallon rate. Only combinations that actually exist are stored. */
@Getter
@Setter
@Entity
@Table(name = "client_product_rates")
public class ClientProductRateEntity extends TenantAwareEntity {

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "rate_per_gallon", nullable = false, precision = 12, scale = 3)
    private BigDecimal ratePerGallon;
}
