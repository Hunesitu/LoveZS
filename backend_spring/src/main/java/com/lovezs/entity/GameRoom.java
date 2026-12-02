package com.lovezs.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "lovezs_gameroom")
@Getter
@Setter
@NoArgsConstructor
public class GameRoom {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "mode", length = 8, nullable = false)
    private String mode;

    @Column(name = "difficulty", length = 8, nullable = false)
    private String difficulty = "normal";

    @Column(name = "status", length = 10, nullable = false)
    private String status = "waiting";

    @Column(name = "player1_id", nullable = false)
    private Integer player1Id;

    @Column(name = "player2_id")
    private Integer player2Id;

    @Column(name = "p1_secret", length = 4, nullable = false)
    private String p1Secret = "";

    @Column(name = "p2_secret", length = 4, nullable = false)
    private String p2Secret = "";

    @Column(name = "turn", nullable = false)
    private Integer turn = 1;

    @Column(name = "winner_side")
    private Integer winnerSide;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public boolean isPve() {
        return "pve".equals(mode);
    }

    public Integer sideOf(Integer userId) {
        if (userId == null) {
            return null;
        }
        if (userId.equals(player1Id)) {
            return 1;
        }
        if (player2Id != null && userId.equals(player2Id)) {
            return 2;
        }
        return null;
    }

    public String opponentSecret(int side) {
        return side == 1 ? p2Secret : p1Secret;
    }

    public String mySecret(int side) {
        return side == 1 ? p1Secret : p2Secret;
    }
}
