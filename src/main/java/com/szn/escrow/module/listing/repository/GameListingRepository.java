package com.szn.escrow.module.listing.repository;

import com.szn.escrow.module.listing.entity.GameListing;
import com.szn.escrow.module.listing.entity.GameListing.ListingStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface GameListingRepository extends JpaRepository<GameListing, Long> {

    Page<GameListing> findByStatus(ListingStatus status, Pageable pageable);

    Page<GameListing> findBySellerId(Long sellerId, Pageable pageable);

    Page<GameListing> findByStatusAndGameNameContainingIgnoreCase(ListingStatus status, String gameName, Pageable pageable);
}