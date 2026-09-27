package com.szn.escrow.module.negotiation.repository;

import com.szn.escrow.module.negotiation.entity.NegotiationRoom;
import com.szn.escrow.module.negotiation.entity.NegotiationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public interface NegotiationRoomRepository extends JpaRepository<NegotiationRoom, Long> {

    List<NegotiationRoom> findByBuyerIdOrSellerId(Long buyerId, Long sellerId);

    Optional<NegotiationRoom> findByListingIdAndBuyerIdAndStatus(Long listingId, Long buyerId, NegotiationStatus status);

    long countByStatus(NegotiationStatus status);

    @Query("SELECT SUM(r.agreedPrice) FROM NegotiationRoom r WHERE r.status = 'COMPLETED'")
    Optional<BigDecimal> sumTotalCompletedVolume();
}