package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import java.util.UUID

@Entity
@Table(
    name = "refunds",
    indexes = [
        Index(name = "idx_refunds_payment_id", columnList = "payment_id")
    ],
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_refunds_owner_aggregator_idempotency",
            columnNames = ["user_id", "payment_aggregator_id", "idempotency_key"]
        )
    ]
)
class RefundJpaEntity(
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

    @Column(name = "payment_id", nullable = false)
    var paymentId: UUID = UUID.randomUUID(),

    @Column(name = "external_id")
    var externalId: String? = null,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    var status: RefundStatus = RefundStatus.INIT,

    @Column(nullable = false)
    var amount: Long = 0,

    var reason: String? = null,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = 0,

    @Column(name = "updated_at")
    var updatedAt: Long? = null,

    @Column(name = "error_details", length = 512)
    var errorDetails: String? = null
)
