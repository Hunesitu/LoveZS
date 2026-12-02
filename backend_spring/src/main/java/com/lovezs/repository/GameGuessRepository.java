package com.lovezs.repository;

import com.lovezs.entity.GameGuess;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GameGuessRepository extends JpaRepository<GameGuess, Long> {

    List<GameGuess> findByRoomIdOrderByIdAsc(Long roomId);

    long countByRoomIdAndSide(Long roomId, Integer side);
}
