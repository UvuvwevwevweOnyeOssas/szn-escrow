package com.szn.escrow.module.kyc.repository;

import com.szn.escrow.module.kyc.entity.SellerKyc;
import com.szn.escrow.module.kyc.entity.SellerKyc.KycStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SellerKycRepository extends JpaRepository<SellerKyc, Long> {

    Optional<SellerKyc> findByUserId(Long userId);

    Page<SellerKyc> findByStatus(KycStatus status, Pageable pageable);

    boolean existsByUserIdAndStatus(Long userId, KycStatus status);
}