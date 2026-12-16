package com.techzone.computer.modules.outbox.repository;

import com.techzone.computer.modules.outbox.entity.OutboxEventRecoveryAudit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OutboxEventRecoveryAuditRepository
        extends JpaRepository<OutboxEventRecoveryAudit, Long> {
}
