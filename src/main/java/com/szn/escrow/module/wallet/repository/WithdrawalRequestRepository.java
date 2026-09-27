package com.szn.escrow.module.wallet.repository;

import com.szn.escrow.module.wallet.entity.WithdrawalRequest;
import com.szn.escrow.module.wallet.entity.WithdrawalRequest.WithdrawalStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface WithdrawalRequestRepository extends JpaRepository<WithdrawalRequest, Long> {

    Page<WithdrawalRequest> findByUserId(Long userId, Pageable pageable);

    Page<WithdrawalRequest> findByStatus(WithdrawalStatus status, Pageable pageable);
}