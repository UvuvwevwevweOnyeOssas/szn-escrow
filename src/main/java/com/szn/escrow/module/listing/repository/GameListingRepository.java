package com.szn.escrow.module.listing.repository;

import com.szn.escrow.module.listing.entity.GameListing;
import com.szn.escrow.module.listing.entity.GameListing.ListingStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface GameListingRepository extends JpaRepository<GameListing, Long> {

    Page<GameListing> findByStatus(ListingStatus status, Pageable pageable);

    Page<GameListing> findBySellerId(Long sellerId, Pageable pageable);



    @Query("SELECT DISTINCT l.gameName FROM GameListing l WHERE l.status = :status ORDER BY l.gameName")
    List<String> findDistinctGameNamesByStatus(@Param("status") GameListing.ListingStatus status);

    @Query("SELECT DISTINCT l.platform FROM GameListing l WHERE l.status = :status ORDER BY l.platform")
    List<String> findDistinctPlatformsByStatus(@Param("status") GameListing.ListingStatus status);

    boolean existsByVerificationCode(String verificationCode);

    Page<GameListing> findByStatusIn(Collection<ListingStatus> statuses, Pageable pageable);

    Page<GameListing> findByStatusInAndGameNameContainingIgnoreCase(
            Collection<ListingStatus> statuses,
            String gameName,
            Pageable pageable
    );
}