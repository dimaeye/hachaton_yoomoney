package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import java.util.UUID

@Entity
@Table(
    name = "payments",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_payments_aggregator_external_id",
            columnNames = ["payment_aggregator_id", "external_id"]
        ),
        UniqueConstraint(
            name = "uk_payments_owner_aggregator_idempotency",
            columnNames = ["user_id", "payment_aggregator_id", "idempotency_key"]
        )
    ]
)
class PaymentJpaEntity(
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID = UUID.randomUUID(),

    @Column(name = "user_id", nullable = false)
    var userId: String = "",

    @Column(name = "idempotency_key", nullable = false, length = 255)
    var idempotencyKey: String = "",

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_aggregator_id", nullable = false)
    var paymentAggregator: PaymentAggregatorJpaEntity = PaymentAggregatorJpaEntity(),

    @Column(name = "payment_method")
    var paymentMethod: String? = null,

    @Column(name = "confirmation_url")
    var confirmationUrl: String? = null,

    @Column(name = "return_url")
    var returnUrl: String? = null,

    @Column(name = "external_id")
    var externalId: String? = null,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    var status: PaymentStatus = PaymentStatus.INIT,

    var description: String? = null,

    @Column(nullable = false)
    var amount: Long = 0,

    @Column(name = "currency_id", nullable = false)
    var currencyId: Int = 0,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = 0,

    @Column(name = "updated_at")
    var updatedAt: Long? = null,

    @Column(name = "error_details", length = 512)
    var errorDetails: String? = null
)
