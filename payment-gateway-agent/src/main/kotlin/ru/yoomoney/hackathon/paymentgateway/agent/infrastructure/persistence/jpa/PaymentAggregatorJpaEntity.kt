package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table

@Entity
@Table(name = "payment_aggregators")
class PaymentAggregatorJpaEntity(
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    var id: String = "",

    @Column(name = "description", nullable = false)
    var description: String = ""
)
