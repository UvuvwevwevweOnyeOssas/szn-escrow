package com.szn.escrow.module.negotiation.repository;

import com.szn.escrow.module.negotiation.entity.NegotiationOffer;
import com.szn.escrow.module.negotiation.entity.OfferStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface NegotiationOfferRepository extends JpaRepository<NegotiationOffer, Long> {

    List<NegotiationOffer> findByRoomIdAndStatus(Long roomId, OfferStatus status);

    Optional<NegotiationOffer> findTopByRoomIdOrderByCreatedAtDesc(Long roomId);
}