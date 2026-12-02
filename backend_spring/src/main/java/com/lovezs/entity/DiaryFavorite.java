package com.lovezs.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "lovezs_diaryfavorite")
@Getter
@Setter
@NoArgsConstructor
public class DiaryFavorite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Integer userId;

    @Column(name = "diary_id", nullable = false)
    private Long diaryId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
