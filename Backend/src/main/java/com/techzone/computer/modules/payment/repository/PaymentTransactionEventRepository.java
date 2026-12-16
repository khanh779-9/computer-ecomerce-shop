package com.techzone.computer.modules.payment.repository;

import com.techzone.computer.modules.payment.entity.PaymentTransactionEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentTransactionEventRepository extends JpaRepository<PaymentTransactionEvent, Long> {
}
