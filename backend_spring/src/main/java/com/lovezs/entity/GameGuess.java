package com.lovezs.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "lovezs_gameguess")
@Getter
@Setter
@NoArgsConstructor
public class GameGuess {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "room_id", nullable = false)
    private Long roomId;

    @Column(name = "side", nullable = false)
    private Integer side;

    @Column(name = "player_id")
    private Integer playerId;

    @Column(name = "guess", length = 4, nullable = false)
    private String guess;

    @Column(name = "hits", nullable = false)
    private Integer hits;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
