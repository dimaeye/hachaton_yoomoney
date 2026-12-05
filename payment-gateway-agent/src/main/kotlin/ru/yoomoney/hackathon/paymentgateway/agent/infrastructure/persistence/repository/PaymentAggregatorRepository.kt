package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.PaymentAggregatorJpaEntity

@Repository
interface PaymentAggregatorRepository : JpaRepository<PaymentAggregatorJpaEntity, String>
