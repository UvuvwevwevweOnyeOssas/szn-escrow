package com.szn.escrow.module.negotiation.repository;

import com.szn.escrow.module.negotiation.entity.NegotiationMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface NegotiationMessageRepository extends JpaRepository<NegotiationMessage, Long> {

    List<NegotiationMessage> findByRoomIdOrderBySentAtAsc(Long roomId);
}