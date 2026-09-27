package com.szn.escrow.module.wallet.repository;

import com.szn.escrow.module.wallet.entity.TopUpRequest;
import com.szn.escrow.module.wallet.entity.TopUpRequest.TopUpStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TopUpRequestRepository extends JpaRepository<TopUpRequest, Long> {

    Page<TopUpRequest> findByUserId(Long userId, Pageable pageable);

    Page<TopUpRequest> findByStatus(TopUpStatus status, Pageable pageable);

    boolean existsByRefCode(String refCode);
}