package com.lovezs.repository;

import com.lovezs.entity.GameRoom;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface GameRoomRepository extends JpaRepository<GameRoom, Long> {

    @Query("select r from GameRoom r where r.status in :statuses " +
            "and (r.player1Id = :userId or r.player2Id = :userId) order by r.createdAt desc")
    List<GameRoom> findActiveRooms(@Param("userId") Integer userId,
                                   @Param("statuses") List<String> statuses);

    @Query("select r from GameRoom r where r.status = 'finished' and " +
            "((r.mode = 'pve' and r.player1Id = :userId) or " +
            " (r.mode = 'pvp' and (r.player1Id = :userId or r.player2Id = :userId)))")
    List<GameRoom> findFinishedRooms(@Param("userId") Integer userId);

    /** Pessimistic lock equivalent of Django's select_for_update(). */
    @Query(value = "select * from lovezs_gameroom where id = :id for update", nativeQuery = true)
    Optional<GameRoom> findByIdForUpdate(@Param("id") Long id);

    @Query(value = "select * from lovezs_gameroom where mode = 'pvp' and status = 'waiting' " +
            "and updated_at >= :cutoff and player1_id <> :userId " +
            "order by created_at limit 1 for update", nativeQuery = true)
    Optional<GameRoom> findWaitingRoomForUpdate(@Param("cutoff") Instant cutoff,
                                                @Param("userId") Integer userId);

    @Modifying
    @Query(value = "update lovezs_gameroom set status = 'cancelled', finished_at = :now, " +
            "updated_at = :now where mode = 'pvp' and status = 'waiting' and updated_at < :cutoff",
            nativeQuery = true)
    int cancelExpiredWaiting(@Param("cutoff") Instant cutoff, @Param("now") Instant now);
}
